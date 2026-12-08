package coffee.tracker.core.export

import coffee.tracker.core.admin.UserBalance
import coffee.tracker.core.repo.LedgerRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException

sealed interface ExportReport {
    /** [writtenFiles] lists every file written, in write order. */
    data class Success(val writtenFiles: List<String>, val exportedAt: Instant) : ExportReport
    data class Failure(val message: String, val cause: Throwable) : ExportReport
}

/**
 * Writes daily logs, `nutzer.csv` and `einstellungen.json` to an [ExportTarget].
 *
 * A day's log is final once an export ran after that day ended, so only days on or after
 * the date of the last export are (re)written; earlier files are never touched.
 */
class ExportService(
    private val repo: LedgerRepository,
    private val target: ExportTarget,
    private val clock: Clock,
    private val zone: ZoneId,
) {
    private val logFormat = TransactionLogFormat(zone)
    private val csvFormat = UsersCsvFormat(zone)

    suspend fun export(): ExportReport {
        val now = clock.instant()
        return try {
            val written = doExport(now)
            val settings = repo.settings()
            repo.saveSettings(settings.copy(lastExportAt = now))
            ExportReport.Success(written, now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ExportReport.Failure(e.message ?: e::class.java.simpleName, e)
        }
    }

    private suspend fun doExport(now: Instant): List<String> {
        val settings = repo.settings()
        val users = repo.users()
        val products = repo.products()
        val today = now.atZone(zone).toLocalDate()
        val endExclusive = startOfDay(today.plusDays(1))
        val last = settings.lastExportAt
        val transactions = repo.transactionsBetween(
            from = last?.let { startOfDay(it.atZone(zone).toLocalDate()) } ?: Instant.EPOCH,
            to = endExclusive,
        )
        val byDay = transactions.groupBy { it.timestamp.atZone(zone).toLocalDate() }
        val firstDay = last?.atZone(zone)?.toLocalDate() ?: byDay.keys.minOrNull() ?: today

        val written = mutableListOf<String>()
        var day: LocalDate = firstDay
        while (!day.isAfter(today)) {
            val dayTx = byDay[day].orEmpty()
            if (dayTx.isNotEmpty() || day == today) {
                val name = logFormat.fileName(day)
                target.write(name, logFormat.encode(dayTx, users, products))
                written += name
            }
            day = day.plusDays(1)
        }

        val rows = users.map { UserBalance(it, repo.balance(it.id)) }
        target.write(UsersCsvFormat.FILE_NAME, csvFormat.encode(rows, now))
        written += UsersCsvFormat.FILE_NAME
        target.write(SettingsJsonFormat.FILE_NAME, SettingsJsonFormat.encode(products, settings))
        written += SettingsJsonFormat.FILE_NAME
        return written
    }

    private fun startOfDay(date: LocalDate): Instant = date.atStartOfDay(zone).toInstant()
}
