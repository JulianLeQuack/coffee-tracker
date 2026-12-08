package coffee.tracker.core.export

import coffee.tracker.core.admin.UserBalance
import coffee.tracker.core.model.User
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** `nutzer-YYYY-MM-DD.csv`: ';' separated, UTF-8 with BOM (German Excel), RFC-4180 style quoting. */
class UsersCsvFormat(private val zone: ZoneId) {

    /** Encodes users with balances; [exportedAt] is written into every row. */
    fun encode(rows: List<UserBalance>, exportedAt: Instant): ByteArray {
        val text = buildString {
            append(HEADER.joinToString(";")).append("\r\n")
            for ((user, balance) in rows) {
                val fields = listOf(
                    user.id, user.name, user.pinHash, user.minBalanceCents.toString(), balance.toString(),
                    user.active.toString(), stamp(user.createdAt), stamp(exportedAt),
                )
                append(fields.joinToString(";") { quote(it) }).append("\r\n")
            }
        }
        return BOM + text.toByteArray(Charsets.UTF_8)
    }

    /** Parses a file written by [encode]; tolerates a BOM and LF or CRLF line ends. */
    fun parse(bytes: ByteArray): List<UserBalance> {
        val text = bytes.toString(Charsets.UTF_8).removePrefix("﻿")
        val records = parseRecords(text)
        if (records.isEmpty() || records.first() != HEADER) throw ExportFormatException("nutzer.csv: unexpected header")
        return records.drop(1).mapIndexed { index, f ->
            val row = index + 2
            if (f.size != HEADER.size) throw ExportFormatException("nutzer.csv row $row: expected ${HEADER.size} fields")
            try {
                UserBalance(
                    User(
                        id = f[0], name = f[1], pinHash = f[2],
                        minBalanceCents = f[3].toLong(),
                        active = parseBoolean(f[5]),
                        createdAt = OffsetDateTime.parse(f[6]).toInstant(),
                    ),
                    balanceCents = f[4].toLong(),
                )
            } catch (e: NumberFormatException) {
                throw ExportFormatException("nutzer.csv row $row: invalid number", e)
            } catch (e: DateTimeParseException) {
                throw ExportFormatException("nutzer.csv row $row: invalid timestamp", e)
            }
        }
    }

    private fun stamp(instant: Instant): String = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(instant.atZone(zone))

    private fun parseBoolean(s: String): Boolean = when (s) {
        "true" -> true
        "false" -> false
        else -> throw NumberFormatException("not a boolean: $s")
    }

    private fun quote(field: String): String =
        if (field.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + field.replace("\"", "\"\"") + "\"" else field

    private fun parseRecords(text: String): List<List<String>> {
        val records = mutableListOf<List<String>>()
        var fields = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endRecord() {
            fields.add(field.toString())
            field.clear()
            if (!(fields.size == 1 && fields[0].isEmpty())) records.add(fields)
            fields = mutableListOf()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                inQuotes && c == '"' -> inQuotes = false
                inQuotes -> field.append(c)
                c == '"' -> inQuotes = true
                c == ';' -> { fields.add(field.toString()); field.clear() }
                c == '\r' -> if (text.getOrNull(i + 1) != '\n') endRecord()
                c == '\n' -> endRecord()
                else -> field.append(c)
            }
            i++
        }
        if (inQuotes) throw ExportFormatException("nutzer.csv: unterminated quote")
        if (field.isNotEmpty() || fields.isNotEmpty()) endRecord()
        return records
    }

    companion object {
        /** Name of the file before per-day files were introduced; only read by the restore fallback. */
        const val LEGACY_FILE_NAME = "nutzer.csv"
        private val DATED_NAME = Regex("""^nutzer-(\d{4}-\d{2}-\d{2})\.csv$""")

        /** File name for the export of [date]: `nutzer-YYYY-MM-DD.csv`. */
        fun fileName(date: LocalDate): String = "nutzer-$date.csv"

        /** The date encoded in [fileName], or null if it is not a dated users file. */
        fun dateOf(fileName: String): LocalDate? =
            DATED_NAME.matchEntire(fileName)?.let { runCatching { LocalDate.parse(it.groupValues[1]) }.getOrNull() }

        val HEADER = listOf(
            "id", "name", "pinHash", "minBalanceCents", "balanceCents", "active", "createdAt", "exportedAt",
        )
        private val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    }
}
