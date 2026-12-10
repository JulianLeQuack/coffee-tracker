package coffee.tracker.core.export

import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.User
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Daily transaction log: JSON Lines, UTF-8, one object per line terminated by '\n'. */
class TransactionLogFormat(private val zone: ZoneId) {
    @Serializable
    private data class Line(
        val id: String,
        val timestamp: String,
        val userId: String,
        val userName: String,
        val type: String,
        val productId: String?,
        val productName: String?,
        val amountCents: Long,
        val comment: String?,
        val createdBy: String,
        val referenceId: String?,
    )

    /** File name for the log of [date]: `kaffee-YYYY-MM-DD.jsonl`. */
    fun fileName(date: LocalDate): String = "kaffee-$date.jsonl"

    /** Encodes [transactions] (in the given order); names are looked up in [users] and [products]. */
    fun encode(transactions: List<Transaction>, users: List<User>, products: List<Product>): ByteArray {
        val userNames = users.associate { it.id to it.name }
        val productNames = products.associate { it.id to it.name }
        val text = buildString {
            for (tx in transactions) {
                val line = Line(
                    id = tx.id,
                    timestamp = TIMESTAMP.format(tx.timestamp.atZone(zone)),
                    userId = tx.userId,
                    userName = userNames[tx.userId].orEmpty(),
                    type = tx.type.name,
                    productId = tx.productId,
                    productName = tx.productId?.let(productNames::get),
                    amountCents = tx.amountCents,
                    comment = tx.comment,
                    createdBy = tx.createdBy.name,
                    referenceId = tx.referenceId,
                )
                append(json.encodeToString(line)).append('\n')
            }
        }
        return text.toByteArray(Charsets.UTF_8)
    }

    /**
     * Combines a log already on the stick with a freshly encoded one for the same day: every
     * transaction of either is kept once (the fresh line wins), ordered by time. So a re-export
     * never drops bookings that only the older file has, e.g. after a restore on the same day.
     * Lines that cannot be read are kept unchanged at the start.
     */
    fun merge(existing: ByteArray, fresh: ByteArray): ByteArray {
        data class Entry(val id: String?, val at: Instant?, val text: String)
        fun entries(bytes: ByteArray) = bytes.toString(Charsets.UTF_8).lineSequence().filter { it.isNotBlank() }.map { line ->
            val obj = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull()
            val id = obj?.get("id")?.jsonPrimitive?.contentOrNull
            val at = obj?.get("timestamp")?.jsonPrimitive?.contentOrNull
                ?.let { runCatching { OffsetDateTime.parse(it, TIMESTAMP).toInstant() }.getOrNull() }
            Entry(id, at, line)
        }.toList()
        val new = entries(fresh)
        val newIds = new.mapNotNull { it.id }.toSet()
        val old = entries(existing).filter { it.id == null || it.id !in newIds }
        val (unreadable, readable) = (old + new).partition { it.id == null || it.at == null }
        val ordered = unreadable + readable.sortedWith(compareBy<Entry>({ it.at }, { it.id }))
        return ordered.joinToString("") { it.text + "\n" }.toByteArray(Charsets.UTF_8)
    }

    private companion object {
        val TIMESTAMP: DateTimeFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        val json = Json { encodeDefaults = true; explicitNulls = true }
    }
}
