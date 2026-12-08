package coffee.tracker.core.repo

import coffee.tracker.core.model.Cents
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.User
import java.time.Instant

/**
 * Storage contract. Implemented by Room on Android (:app) and in memory for tests (:core).
 * Transactions are append-only: there is no update or delete of a single transaction.
 */
interface LedgerRepository {
    suspend fun users(): List<User>
    suspend fun user(id: String): User?
    suspend fun upsertUser(user: User)

    suspend fun products(): List<Product>
    suspend fun upsertProduct(product: Product)

    suspend fun settings(): Settings
    suspend fun saveSettings(settings: Settings)

    suspend fun append(transaction: Transaction)
    suspend fun transaction(id: String): Transaction?
    suspend fun transactionsForUser(userId: String): List<Transaction>
    /** Transactions with from <= timestamp < to, ordered by timestamp. */
    suspend fun transactionsBetween(from: Instant, to: Instant): List<Transaction>
    suspend fun balance(userId: String): Cents

    /** Runs [block] atomically (one database transaction). */
    suspend fun <T> atomically(block: suspend () -> T): T

    /** Wipes everything and stores the given state. Used by restore from USB. */
    suspend fun replaceAll(
        users: List<User>,
        products: List<Product>,
        settings: Settings,
        transactions: List<Transaction>,
    )
}
