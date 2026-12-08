package coffee.tracker.core.restore

import coffee.tracker.core.admin.UserBalance
import coffee.tracker.core.export.ExportFormatException
import coffee.tracker.core.export.ExportTarget
import coffee.tracker.core.export.ParsedSettings
import coffee.tracker.core.export.SettingsJsonFormat
import coffee.tracker.core.export.UsersCsvFormat
import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.repo.LedgerRepository
import java.time.Clock
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException

sealed interface RestoreResult {
    data class Success(val userCount: Int, val productCount: Int, val carryOverCount: Int) : RestoreResult
    data class Invalid(val message: String) : RestoreResult
}

/**
 * Rebuilds the database from the newest date for which both `nutzer-YYYY-MM-DD.csv` and
 * `einstellungen-YYYY-MM-DD.json` exist; falls back to the legacy undated `nutzer.csv` +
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

    suspend fun restore(): RestoreResult {
        val rows: List<UserBalance>
        val parsed: ParsedSettings
        try {
            val files = target.list()
            val usersDates = files.mapNotNull(UsersCsvFormat::dateOf).toSet()
            val newest = files.mapNotNull(SettingsJsonFormat::dateOf).filter { it in usersDates }.maxOrNull()
            val csvName = newest?.let(UsersCsvFormat::fileName) ?: UsersCsvFormat.LEGACY_FILE_NAME
            val jsonName = newest?.let(SettingsJsonFormat::fileName) ?: SettingsJsonFormat.LEGACY_FILE_NAME
            val csv = target.read(csvName) ?: return RestoreResult.Invalid("$csvName not found")
            val json = target.read(jsonName) ?: return RestoreResult.Invalid("$jsonName not found")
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
