package coffee.tracker.ui.user

import coffee.tracker.core.model.Cents
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One display row of the user's booking history. */
data class HistoryEntry(
    val id: String,
    /** Formatted `dd.MM.yyyy HH:mm`. */
    val time: String,
    val description: String,
    val amountCents: Cents,
)

/** At most this many of the newest transactions are shown. */
const val HISTORY_LIMIT = 50

private val HISTORY_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

/** Maps transactions to display rows: newest first, at most [limit]. [productNames] maps product id to name. */
fun historyEntries(
    transactions: List<Transaction>,
    productNames: Map<String, String>,
    zone: ZoneId = ZoneId.systemDefault(),
    limit: Int = HISTORY_LIMIT,
): List<HistoryEntry> =
    transactions.sortedByDescending { it.timestamp }.take(limit).map { tx ->
        HistoryEntry(
            id = tx.id,
            time = formatHistoryTime(tx.timestamp, zone),
            description = historyDescription(tx, productNames),
            amountCents = tx.amountCents,
        )
    }

private fun formatHistoryTime(timestamp: Instant, zone: ZoneId): String =
    HISTORY_TIME_FORMAT.format(timestamp.atZone(zone))

private fun historyDescription(tx: Transaction, productNames: Map<String, String>): String {
    val comment = tx.comment?.takeIf { it.isNotBlank() }
    return when (tx.type) {
        TransactionType.COFFEE -> tx.productId?.let { productNames[it] } ?: "Kaffee"
        TransactionType.CREDIT -> listOfNotNull("Gutschrift", comment).joinToString(": ")
        TransactionType.CORRECTION -> listOfNotNull("Korrektur", comment).joinToString(": ")
        TransactionType.STORNO -> "Storno"
        TransactionType.CARRY_OVER -> "Übertrag"
    }
}
