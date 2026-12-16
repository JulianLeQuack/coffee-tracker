package coffee.tracker.core.export

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * When an export ran, as written into the users and settings file names: `2026-12-10_23-30`
 * (local date and time to the minute). Files from before v1.0.6 carry only the date
 * (`2026-12-10`, [time] = null); they sort before any timed export of the same day.
 */
data class ExportStamp(val date: LocalDate, val time: LocalTime?) : Comparable<ExportStamp> {
    override fun toString(): String =
        if (time == null) date.toString() else "${date}_%02d-%02d".format(time.hour, time.minute)

    override fun compareTo(other: ExportStamp): Int =
        compareValuesBy(this, other, { it.date }, { it.time ?: LocalTime.MIN })

    companion object {
        /** Stamp of an export at [instant] in [zone], to the minute. */
        fun of(instant: Instant, zone: ZoneId): ExportStamp {
            val local = instant.atZone(zone)
            return ExportStamp(local.toLocalDate(), LocalTime.of(local.hour, local.minute))
        }

        /** Stamp of an export folder name (`2026-12-16_23-30`); null for any other name. */
        fun ofFolderName(name: String): ExportStamp? =
            FOLDER_NAME.matchEntire(name)?.let { fromMatch(it.groupValues) }?.takeIf { it.time != null }

        private val FOLDER_NAME = Regex(PATTERN)

        /** Regex fragment for a stamp: group 1 = date, groups 2/3 = hour/minute (optional). */
        internal const val PATTERN = """(\d{4}-\d{2}-\d{2})(?:_(\d{2})-(\d{2}))?"""

        internal fun fromMatch(groups: List<String>): ExportStamp? = runCatching {
            val time = if (groups[2].isEmpty()) null else LocalTime.of(groups[2].toInt(), groups[3].toInt())
            ExportStamp(LocalDate.parse(groups[1]), time)
        }.getOrNull()
    }
}
