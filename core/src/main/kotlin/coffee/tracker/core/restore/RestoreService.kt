package coffee.tracker.core.restore

import coffee.tracker.core.admin.UserBalance
import coffee.tracker.core.export.ExportFormatException
import coffee.tracker.core.export.ExportStamp
import coffee.tracker.core.export.ExportTarget
import coffee.tracker.core.export.ParsedSettings
import coffee.tracker.core.export.SettingsJsonFormat
import coffee.tracker.core.export.UsersCsvFormat
import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.repo.LedgerRepository
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException

sealed interface RestoreResult {
    data class Success(val userCount: Int, val productCount: Int, val carryOverCount: Int) : RestoreResult
    data class Invalid(val message: String) : RestoreResult
}

/**
 * A restorable backup on the stick: the users/settings pair of one export ([stamp]), or the
 * legacy undated pair ([stamp] = null). [folder] is the export folder holding the pair, or null
 * for a pair lying loose in the USB folder (versions before 1.0.7).
 */
data class RestorePoint(val stamp: ExportStamp?, val folder: String? = null) {
    /** A pair from before export times were added (`nutzer-YYYY-MM-DD.csv`). */
    constructor(date: LocalDate) : this(ExportStamp(date, null))

    val date: LocalDate? get() = stamp?.date
    val csvName: String get() = stamp?.let(UsersCsvFormat::fileName) ?: UsersCsvFormat.LEGACY_FILE_NAME
    val jsonName: String get() = stamp?.let(SettingsJsonFormat::fileName) ?: SettingsJsonFormat.LEGACY_FILE_NAME
    /** Paths relative to the USB folder, for display. */
    val csvPath: String get() = folder?.let { "$it/$csvName" } ?: csvName
    val jsonPath: String get() = folder?.let { "$it/$jsonName" } ?: jsonName

    companion object {
        val LEGACY = RestorePoint(null as ExportStamp?)
    }
}

/**
 * Rebuilds the database from a chosen [RestorePoint]; by default from the newest export for which
 * both `nutzer-YYYY-MM-DD_HH-MM.csv` and `einstellungen-YYYY-MM-DD_HH-MM.json` exist, in an
 * export folder or loose in the USB folder (older files without the time are recognised too); falls back to the legacy undated `nutzer.csv` +
 * `einstellungen.json` if no dated pair exists. Transaction history is not restored; each
 * non-zero balance becomes one CARRY_OVER transaction.
 */
class RestoreService(
    private val repo: LedgerRepository,
    private val target: ExportTarget,
    private val clock: Clock,
    private val idGenerator: () -> String,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    private val csvFormat = UsersCsvFormat(zone)

    /**
     * All complete backups on the stick, newest first: every export (date and time) with both a
     * users CSV and a settings JSON, in an export folder or loose in the USB folder, then the
     * legacy undated pair if both legacy files exist. An incomplete export folder is left out.
     */
    suspend fun restorePoints(): List<RestorePoint> {
        val files = target.list()
        val loose = datedPairs(files).map { RestorePoint(it) }
        val inFolders = target.folders().filter { ExportStamp.ofFolderName(it) != null }.flatMap { folder ->
            datedPairs(target.folder(folder).list()).map { RestorePoint(it, folder) }
        }
        // Newest first; for the same stamp the export folder comes before a loose pair.
        val dated = (inFolders + loose).sortedWith(
            compareByDescending<RestorePoint> { it.stamp }.thenBy { if (it.folder != null) 0 else 1 },
        )
        val legacy = UsersCsvFormat.LEGACY_FILE_NAME in files && SettingsJsonFormat.LEGACY_FILE_NAME in files
        return if (legacy) dated + RestorePoint.LEGACY else dated
    }

    private fun datedPairs(files: List<String>): List<ExportStamp> {
        val usersStamps = files.mapNotNull(UsersCsvFormat::stampOf).toSet()
        return files.mapNotNull(SettingsJsonFormat::stampOf).filter { it in usersStamps }.distinct()
    }

    /** Restores [point], or the newest complete backup when [point] is null. */
    suspend fun restore(point: RestorePoint? = null): RestoreResult {
        val rows: List<UserBalance>
        val parsed: ParsedSettings
        try {
            val chosen = point ?: restorePoints().firstOrNull() ?: RestorePoint.LEGACY
            val dir = chosen.folder?.let(target::folder) ?: target
            val csv = dir.read(chosen.csvName) ?: return RestoreResult.Invalid("${chosen.csvPath} not found")
            val json = dir.read(chosen.jsonName) ?: return RestoreResult.Invalid("${chosen.jsonPath} not found")
            rows = csvFormat.parse(csv)
            parsed = SettingsJsonFormat.parse(json)
        } catch (e: ExportFormatException) {
            return RestoreResult.Invalid(e.message ?: "invalid export")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return RestoreResult.Invalid("read failed: ${e.message}")
        }
        if (rows.isEmpty()) return RestoreResult.Invalid("no users in export")
        if (rows.map { it.user.id }.toSet().size != rows.size) return RestoreResult.Invalid("duplicate user ids")
        if (parsed.products.map { it.id }.toSet().size != parsed.products.size) {
            return RestoreResult.Invalid("duplicate product ids")
        }

        val now = clock.instant()
        val carryOvers = rows.filter { it.balanceCents != 0L }.map {
            Transaction(
                id = idGenerator(), timestamp = now, userId = it.user.id, type = TransactionType.CARRY_OVER,
                productId = null, amountCents = it.balanceCents, comment = CARRY_OVER_COMMENT,
                createdBy = Actor.SYSTEM, referenceId = null,
            )
        }
        repo.atomically {
            val current = repo.settings()
            repo.replaceAll(
                users = rows.map { it.user },
                products = parsed.products,
                settings = parsed.settings.copy(exportFolderUri = current.exportFolderUri, lastExportAt = null),
                transactions = carryOvers,
            )
        }
        return RestoreResult.Success(rows.size, parsed.products.size, carryOvers.size)
    }

    companion object {
        const val CARRY_OVER_COMMENT = "Übertrag aus Wiederherstellung"
    }
}
