package coffee.tracker.core.export

import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Settings and products as parsed from `einstellungen-YYYY-MM-DD.json`; device-specific fields are null. */
data class ParsedSettings(val products: List<Product>, val settings: Settings)

/** `einstellungen-YYYY-MM-DD.json` (schemaVersion 1). Never contains exportFolderUri or lastExportAt. */
object SettingsJsonFormat {
    /** Name of the file before per-day files were introduced; only read by the restore fallback. */
    const val LEGACY_FILE_NAME = "einstellungen.json"
    private val DATED_NAME = Regex("""^einstellungen-(\d{4}-\d{2}-\d{2})\.json$""")

    /** File name for the export of [date]: `einstellungen-YYYY-MM-DD.json`. */
    fun fileName(date: LocalDate): String = "einstellungen-$date.json"

    /** The date encoded in [fileName], or null if it is not a dated settings file. */
    fun dateOf(fileName: String): LocalDate? =
        DATED_NAME.matchEntire(fileName)?.let { runCatching { LocalDate.parse(it.groupValues[1]) }.getOrNull() }

    const val SCHEMA_VERSION = 1

    @Serializable
    private data class ProductDto(
        val id: String, val name: String, val priceCents: Long, val active: Boolean, val sortOrder: Int,
    )

    @Serializable
    private data class Dto(
        val schemaVersion: Int,
        val products: List<ProductDto>,
        val paypalMeUrl: String,
        val currency: String,
        val defaultMinBalanceCents: Long,
        val adminPinHash: String,
        val exportTime: String,
    )

    private val json = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true }
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

    fun encode(products: List<Product>, settings: Settings): ByteArray {
        val dto = Dto(
            schemaVersion = SCHEMA_VERSION,
            products = products.sortedBy { it.sortOrder }
                .map { ProductDto(it.id, it.name, it.priceCents, it.active, it.sortOrder) },
            paypalMeUrl = settings.paypalMeUrl,
            currency = settings.currency,
            defaultMinBalanceCents = settings.defaultMinBalanceCents,
            adminPinHash = settings.adminPinHash,
            exportTime = settings.exportTime.format(timeFormat),
        )
        return json.encodeToString(dto).toByteArray(Charsets.UTF_8)
    }

    /** @throws ExportFormatException on malformed content or an unsupported schema version. */
    fun parse(bytes: ByteArray): ParsedSettings {
        val dto = try {
            json.decodeFromString<Dto>(bytes.toString(Charsets.UTF_8))
        } catch (e: SerializationException) {
            throw ExportFormatException("einstellungen.json: invalid content", e)
        } catch (e: IllegalArgumentException) {
            throw ExportFormatException("einstellungen.json: invalid content", e)
        }
        if (dto.schemaVersion != SCHEMA_VERSION) {
            throw ExportFormatException("einstellungen.json: unsupported schemaVersion ${dto.schemaVersion}")
        }
        val time = try {
            LocalTime.parse(dto.exportTime)
        } catch (e: DateTimeParseException) {
            throw ExportFormatException("einstellungen.json: invalid exportTime", e)
        }
        return ParsedSettings(
            products = dto.products.map { Product(it.id, it.name, it.priceCents, it.active, it.sortOrder) },
            settings = Settings(
                paypalMeUrl = dto.paypalMeUrl,
                currency = dto.currency,
                defaultMinBalanceCents = dto.defaultMinBalanceCents,
                adminPinHash = dto.adminPinHash,
                exportTime = time,
            ),
        )
    }
}
