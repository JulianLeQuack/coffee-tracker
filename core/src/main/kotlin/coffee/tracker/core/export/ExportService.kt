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
    /**
     * [folder] is the export folder created for this export (`YYYY-MM-DD_HH-MM`); [writtenFiles]
     * lists every file written into it, in write order.
     */
    data class Success(val folder: String, val writtenFiles: List<String>, val exportedAt: Instant) : ExportReport
    data class Failure(val message: String, val cause: Throwable) : ExportReport
}

/**
 * Every export creates its own folder `YYYY-MM-DD_HH-MM` (local [zone], to the minute) in the
 * [ExportTarget] and writes into it the daily logs (`kaffee-YYYY-MM-DD.jsonl`),
 * `nutzer-YYYY-MM-DD_HH-MM.csv` and `einstellungen-YYYY-MM-DD_HH-MM.json` with the same stamp.
 * Earlier export folders and loose files of older versions in the target are never changed;
 * two exports in the same minute share the folder and the second one replaces its files.
 *
 * A day's log is final once an export ran after that day ended, so only days on or after
 * the date of the last export are written; each one merges with the newest log of that day from
 * an earlier export folder (or loose in the target) and never drops a line.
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
            val folderName = ExportStamp.of(now, zone).toString()
            val written = doExport(now, folderName)
            // Read-modify-write in one transaction so a settings change made meanwhile is kept.
            repo.atomically { repo.saveSettings(repo.settings().copy(lastExportAt = now)) }
            ExportReport.Success(folderName, written, now)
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

    private suspend fun doExport(now: Instant, folderName: String): List<String> {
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

        val out = target.folder(folderName)
        // Export folders already on the stick, newest first (this minute's own folder included).
        val earlier = target.folders()
            .mapNotNull { name -> ExportStamp.ofFolderName(name)?.let { it to name } }
            .sortedByDescending { it.first }

        val written = mutableListOf<String>()
        var day: LocalDate = firstDay
        while (!day.isAfter(today)) {
            val dayTx = byDay[day].orEmpty()
            if (dayTx.isNotEmpty() || day == today) {
                val name = logFormat.fileName(day)
                val fresh = logFormat.encode(dayTx, users, products)
                // Never lose lines already on the stick (e.g. bookings exported before a same-day restore).
                val bytes = previousLog(name, day, earlier)?.let { logFormat.merge(it, fresh) } ?: fresh
                out.write(name, bytes)
                written += name
            }
            day = day.plusDays(1)
        }

        val rows = users.map { UserBalance(it, snap.balances.getValue(it.id)) }
        // Users and settings carry the export time, so no export overwrites an earlier one.
        val stamp = ExportStamp.of(now, zone)
        val usersName = UsersCsvFormat.fileName(stamp)
        out.write(usersName, csvFormat.encode(rows, now))
        written += usersName
        val settingsName = SettingsJsonFormat.fileName(stamp)
        out.write(settingsName, SettingsJsonFormat.encode(products, settings))
        written += settingsName
        return written
    }

    /**
     * The newest earlier log [name] of [day]: from the newest export folder that has it (only
     * folders from that day on can), otherwise the loose file of an older version.
     */
    private suspend fun previousLog(name: String, day: LocalDate, folders: List<Pair<ExportStamp, String>>): ByteArray? {
        for ((stamp, folder) in folders) {
            if (stamp.date.isBefore(day)) break
            target.folder(folder).read(name)?.let { return it }
        }
        return target.read(name)
    }

    companion object {
        /** Shared by every [ExportService] in the process (worker and UI run in the same process). */
        private val lock = Mutex()
    }

    private fun startOfDay(date: LocalDate): Instant = date.atStartOfDay(zone).toInstant()
}
