package coffee.tracker.data

import androidx.room.withTransaction
import coffee.tracker.core.model.Cents
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.User
import coffee.tracker.core.repo.LedgerRepository
import java.time.Instant

class RoomLedgerRepository(private val db: CoffeeDatabase) : LedgerRepository {
    private val users = db.userDao()
    private val products = db.productDao()
    private val transactions = db.transactionDao()
    private val settings = db.settingsDao()

    override suspend fun users(): List<User> = users.all().map { it.toModel() }
    override suspend fun user(id: String): User? = users.byId(id)?.toModel()
    override suspend fun upsertUser(user: User) = users.upsert(user.toEntity())

    override suspend fun products(): List<Product> = products.all().map { it.toModel() }
    override suspend fun upsertProduct(product: Product) = products.upsert(product.toEntity())

    override suspend fun settings(): Settings = settings.get()?.toModel() ?: Settings()
    override suspend fun saveSettings(settings: Settings) = this.settings.save(settings.toEntity())

    override suspend fun append(transaction: Transaction) = transactions.insert(transaction.toEntity())
    override suspend fun transaction(id: String): Transaction? = transactions.byId(id)?.toModel()
    override suspend fun transactionsForUser(userId: String): List<Transaction> =
        transactions.forUser(userId).map { it.toModel() }

    override suspend fun transactionsBetween(from: Instant, to: Instant): List<Transaction> =
        transactions.between(from.toEpochMilli(), to.toEpochMilli()).map { it.toModel() }

    override suspend fun balance(userId: String): Cents = transactions.balance(userId)

    override suspend fun <T> atomically(block: suspend () -> T): T = db.withTransaction { block() }

    override suspend fun replaceAll(
        users: List<User>,
        products: List<Product>,
        settings: Settings,
        transactions: List<Transaction>,
    ) {
        db.withTransaction {
            this.transactions.deleteAll()
            this.users.deleteAll()
            this.products.deleteAll()
            this.settings.deleteAll()
            this.users.insertAll(users.map { it.toEntity() })
            this.products.insertAll(products.map { it.toEntity() })
            this.settings.save(settings.toEntity())
            this.transactions.insertAll(transactions.map { it.toEntity() })
        }
    }
}
