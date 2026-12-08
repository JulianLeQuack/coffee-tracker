package coffee.tracker.core.model

import java.time.Instant
import java.time.LocalTime

/** All money is stored as whole cents (EUR). Negative balances are allowed down to [User.minBalanceCents]. */
typealias Cents = Long

const val DEFAULT_MIN_BALANCE_CENTS: Cents = -1_000 // -10,00 EUR

data class User(
    val id: String,              // UUID
    val name: String,
    val pinHash: String,         // see PinHasher: "pbkdf2$<iterations>$<saltB64>$<hashB64>"
    val minBalanceCents: Cents,  // e.g. -1000; a coffee is refused if balance after booking < this
    val active: Boolean,
    val createdAt: Instant,
)

data class Product(
    val id: String,
    val name: String,
    val priceCents: Cents,
    val active: Boolean,
    val sortOrder: Int,
)

enum class TransactionType {
    /** A coffee purchase. amount < 0, productId set. */
    COFFEE,
    /** Admin credit, e.g. PayPal payment. amount > 0, comment required. */
    CREDIT,
    /** Admin correction, any sign except 0, comment required. */
    CORRECTION,
    /** Reverses [Transaction.referenceId]; amount = -original amount. */
    STORNO,
    /** Opening balance created when restoring from a USB export. */
    CARRY_OVER,
}

enum class Actor { USER, ADMIN, SYSTEM }

/** Append-only ledger entry. A user's balance is the sum of amountCents of all their transactions. */
data class Transaction(
    val id: String,              // UUID
    val timestamp: Instant,
    val userId: String,
    val type: TransactionType,
    val productId: String?,
    val amountCents: Cents,      // signed
    val comment: String?,
    val createdBy: Actor,
    val referenceId: String?,    // for STORNO: the reversed transaction
)

data class Settings(
    val paypalMeUrl: String = "",
    val currency: String = "EUR",
    val defaultMinBalanceCents: Cents = DEFAULT_MIN_BALANCE_CENTS,
    val adminPinHash: String = "",
    val exportTime: LocalTime = LocalTime.of(23, 30),
    /** Device-specific SAF tree URI of the USB folder. Never written to the export. */
    val exportFolderUri: String? = null,
    /** Time of the last successful export. Device-specific, never written to the export. */
    val lastExportAt: Instant? = null,
)
