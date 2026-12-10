package coffee.tracker.core.export

import coffee.tracker.core.admin.UserBalance
import coffee.tracker.core.model.Cents
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.User
import coffee.tracker.core.repo.LedgerRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

sealed interface ExportReport {
    /** [writtenFiles] lists every file written, in write order. */
    data class Success(val writtenFiles: List<String>, val exportedAt: Instant) : ExportReport
    data class Failure(val message: String, val cause: Throwable) : ExportReport
}

/**
 * Writes daily logs (`kaffee-YYYY-MM-DD.jsonl`), `nutzer-YYYY-MM-DD_HH-MM.csv` and
 * `einstellungen-YYYY-MM-DD_HH-MM.json` to an [ExportTarget].
 *
 * A day's log is final once an export ran after that day ended, so only days on or after
 * the date of the last export are (re)written; a rewrite merges with the file already there and
 * never drops a line. The users and settings files carry the export time (local [zone], to the
 * minute), so every export adds a new pair and earlier ones stay untouched.
 *
 * All instances share one process-wide lock ([lock]): a manual and a scheduled export never
 * run at the same time, the second one waits and then runs normally.
 */
class ExportService(
    private val repo: LedgerRepository,
    private val target: ExportTarget,
    private val clock: Clock,
    private val zone: ZoneId,
) {
    private val logFormat = TransactionLogFormat(zone)
    private val csvFormat = UsersCsvFormat(zone)

    suspend fun export(): ExportReport = lock.withLock {
        val now = clock.instant()
        try {
            val written = doExport(now)
            // Read-modify-write in one transaction so a settings change made meanwhile is kept.
            repo.atomically { repo.saveSettings(repo.settings().copy(lastExportAt = now)) }
            ExportReport.Success(written, now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ExportReport.Failure(e.message ?: e::class.java.simpleName, e)
        }
    }

    /** A consistent view of the data, read in one transaction (a booking cannot land in between). */
    private class Snapshot(
        val settings: Settings,
        val users: List<User>,
        val products: List<Product>,
        val transactions: List<Transaction>,
        val balances: Map<String, Cents>,
    )

    private suspend fun doExport(now: Instant): List<String> {
        val today = now.atZone(zone).toLocalDate()
        val endExclusive = startOfDay(today.plusDays(1))
        // Only the reads are inside the transaction; the slow USB writes below are not.
        val snap = repo.atomically {
            val settings = repo.settings()
            val users = repo.users()
            Snapshot(
                settings = settings,
                users = users,
                products = repo.products(),
                transactions = repo.transactionsBetween(
                    from = settings.lastExportAt?.let { startOfDay(it.atZone(zone).toLocalDate()) } ?: Instant.EPOCH,
                    to = endExclusive,
                ),
                balances = users.associate { it.id to repo.balance(it.id) },
            )
        }
        val settings = snap.settings
        val users = snap.users
        val products = snap.products
        val last = settings.lastExportAt
        val transactions = snap.transactions
        val byDay = transactions.groupBy { it.timestamp.atZone(zone).toLocalDate() }
        val firstDay = last?.atZone(zone)?.toLocalDate() ?: byDay.keys.minOrNull() ?: today

        val written = mutableListOf<String>()
        var day: LocalDate = firstDay
        while (!day.isAfter(today)) {
            val dayTx = byDay[day].orEmpty()
            if (dayTx.isNotEmpty() || day == today) {
                val name = logFormat.fileName(day)
                val fresh = logFormat.encode(dayTx, users, products)
                // Never lose lines already on the stick (e.g. bookings exported before a same-day restore).
                val bytes = target.read(name)?.let { logFormat.merge(it, fresh) } ?: fresh
                target.write(name, bytes)
                written += name
            }
            day = day.plusDays(1)
        }

        val rows = users.map { UserBalance(it, snap.balances.getValue(it.id)) }
        // Users and settings carry the export time, so no export overwrites an earlier one.
        val stamp = ExportStamp.of(now, zone)
        val usersName = UsersCsvFormat.fileName(stamp)
        target.write(usersName, csvFormat.encode(rows, now))
        written += usersName
        val settingsName = SettingsJsonFormat.fileName(stamp)
        target.write(settingsName, SettingsJsonFormat.encode(products, settings))
        written += settingsName
        return written
    }

    companion object {
        /** Shared by every [ExportService] in the process (worker and UI run in the same process). */
        private val lock = Mutex()
    }

    private fun startOfDay(date: LocalDate): Instant = date.atStartOfDay(zone).toInstant()
}
