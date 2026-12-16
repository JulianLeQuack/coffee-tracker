package coffee.tracker.core.testing

import coffee.tracker.core.export.ExportTarget
import coffee.tracker.core.model.Cents
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.User
import coffee.tracker.core.repo.LedgerRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** Mutable clock for tests. */
class MutableClock(private var now: Instant, private val zone: ZoneId = ZoneOffset.UTC) : Clock() {
    override fun getZone(): ZoneId = zone
    override fun withZone(zone: ZoneId): Clock = MutableClock(now, zone)
    override fun instant(): Instant = now
    fun set(instant: Instant) { now = instant }
    fun advance(duration: Duration) { now = now.plus(duration) }
}

/** Sequential ids "id-1", "id-2", ... */
class SequenceIds(private val prefix: String = "id") : () -> String {
    private var n = 0
    override fun invoke(): String = "$prefix-${++n}"
}

class InMemoryLedgerRepository : LedgerRepository {
    private val users = linkedMapOf<String, User>()
    private val products = linkedMapOf<String, Product>()
    private val transactions = mutableListOf<Transaction>()
    private var settings = Settings()

    override suspend fun users(): List<User> = users.values.toList()
    override suspend fun user(id: String): User? = users[id]
    override suspend fun upsertUser(user: User) { users[user.id] = user }
    override suspend fun products(): List<Product> = products.values.sortedBy { it.sortOrder }
    override suspend fun upsertProduct(product: Product) { products[product.id] = product }
    override suspend fun settings(): Settings = settings
    override suspend fun saveSettings(settings: Settings) { this.settings = settings }
    override suspend fun append(transaction: Transaction) {
        require(transactions.none { it.id == transaction.id }) { "duplicate transaction id" }
        transactions += transaction
    }
    override suspend fun transaction(id: String): Transaction? = transactions.firstOrNull { it.id == id }
    override suspend fun transactionsForUser(userId: String): List<Transaction> =
        transactions.filter { it.userId == userId }
    override suspend fun transactionsBetween(from: Instant, to: Instant): List<Transaction> =
        transactions.filter { !it.timestamp.isBefore(from) && it.timestamp.isBefore(to) }.sortedBy { it.timestamp }
    override suspend fun balance(userId: String): Cents = transactions.filter { it.userId == userId }.sumOf { it.amountCents }

    /** Rolls back all changes if [block] throws. */
    override suspend fun <T> atomically(block: suspend () -> T): T {
        val u = LinkedHashMap(users); val p = LinkedHashMap(products); val t = transactions.toList(); val s = settings
        try {
            return block()
        } catch (e: Throwable) {
            users.clear(); users.putAll(u); products.clear(); products.putAll(p)
            transactions.clear(); transactions.addAll(t); settings = s
            throw e
        }
    }

    override suspend fun replaceAll(
        users: List<User>, products: List<Product>, settings: Settings, transactions: List<Transaction>,
    ) {
        this.users.clear(); users.forEach { this.users[it.id] = it }
        this.products.clear(); products.forEach { this.products[it.id] = it }
        this.transactions.clear(); this.transactions.addAll(transactions)
        this.settings = settings
    }
}

/**
 * In-memory USB folder. [files] holds every file by its path: `name` loose in the folder,
 * `folder/name` in a subfolder. A subfolder exists as soon as it holds a file.
 */
class MapExportTarget private constructor(
    val files: LinkedHashMap<String, ByteArray>,
    val writes: MutableList<String>,
    private val failure: BooleanArray,
    private val prefix: String,
) : ExportTarget {
    constructor() : this(linkedMapOf(), mutableListOf(), booleanArrayOf(false), "")

    var failOnWrite: Boolean
        get() = failure[0]
        set(value) { failure[0] = value }

    override suspend fun exists(fileName: String): Boolean = prefix + fileName in files
    override suspend fun write(fileName: String, bytes: ByteArray) {
        if (failOnWrite) throw java.io.IOException("USB stick removed")
        files[prefix + fileName] = bytes
        writes += prefix + fileName
    }
    override suspend fun read(fileName: String): ByteArray? = files[prefix + fileName]
    override suspend fun list(): List<String> =
        files.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.filter { '/' !in it }
    override suspend fun folders(): List<String> =
        files.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
            .filter { '/' in it }.map { it.substringBefore('/') }.distinct()
    override fun folder(name: String): MapExportTarget = MapExportTarget(files, writes, failure, "$prefix$name/")
    fun text(fileName: String): String = files.getValue(prefix + fileName).toString(Charsets.UTF_8)
}
