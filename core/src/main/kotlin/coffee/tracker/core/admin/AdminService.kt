package coffee.tracker.core.admin

import coffee.tracker.core.auth.PinAuthenticator
import coffee.tracker.core.model.Cents
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.User
import coffee.tracker.core.repo.LedgerRepository
import coffee.tracker.core.security.PinHasher
import java.time.Clock
import java.security.SecureRandom
import java.time.LocalTime
import java.util.Random
import kotlin.random.asKotlinRandom

/** A user with the current ledger balance. */
data class UserBalance(val user: User, val balanceCents: Cents)

enum class AdminError {
    BLANK_NAME, INVALID_PIN_FORMAT, PIN_TAKEN, USER_NOT_FOUND, PRODUCT_NOT_FOUND, INVALID_PRICE, INVALID_MIN_BALANCE,
    NO_FREE_PIN,
}

sealed interface AdminResult<out T> {
    data class Ok<T>(val value: T) : AdminResult<T>
    data class Error(val error: AdminError) : AdminResult<Nothing>
}

/** Administrative operations on users, products and settings. */
class AdminService(
    private val repo: LedgerRepository,
    private val hasher: PinHasher,
    private val authenticator: PinAuthenticator,
    private val clock: Clock,
    private val idGenerator: () -> String,
    private val random: Random = SecureRandom(),
) {
    /** Creates an active user with the default minimum balance from the settings. */
    suspend fun createUser(name: String, pin: String): AdminResult<User> = repo.atomically {
        when {
            name.isBlank() -> fail(AdminError.BLANK_NAME)
            !PinAuthenticator.isUserPinFormat(pin) -> fail(AdminError.INVALID_PIN_FORMAT)
            authenticator.isUserPinTaken(pin) -> fail(AdminError.PIN_TAKEN)
            else -> {
                val user = User(
                    id = idGenerator(), name = name.trim(), pinHash = hasher.hash(pin),
                    minBalanceCents = repo.settings().defaultMinBalanceCents,
                    active = true, createdAt = clock.instant(),
                )
                repo.upsertUser(user)
                AdminResult.Ok(user)
            }
        }
    }

    /**
     * Returns a random 4-digit user PIN that no user (active or inactive) uses. Trivial PINs
     * (all digits equal, straight ascending or descending sequences) are never returned.
     * Tries random candidates first, then scans all remaining ones in shuffled order.
     */
    suspend fun generateFreeUserPin(): AdminResult<String> {
        suspend fun free(pin: String) = !authenticator.isUserPinTaken(pin)
        repeat(RANDOM_PIN_TRIES) {
            val pin = "%04d".format(random.nextInt(10_000))
            if (!isTrivialPin(pin) && free(pin)) return AdminResult.Ok(pin)
        }
        val all = (0 until 10_000).map { "%04d".format(it) }.filterNot(::isTrivialPin).shuffled(random.asKotlinRandom())
        for (pin in all) if (free(pin)) return AdminResult.Ok(pin)
        return fail(AdminError.NO_FREE_PIN)
    }

    suspend fun renameUser(userId: String, name: String): AdminResult<User> =
        if (name.isBlank()) fail(AdminError.BLANK_NAME) else updateUser(userId) { it.copy(name = name.trim()) }

    suspend fun setActive(userId: String, active: Boolean): AdminResult<User> =
        updateUser(userId) { it.copy(active = active) }

    /** Sets a new user PIN; it must be 4 digits and unused by every other user. */
    suspend fun resetPin(userId: String, pin: String): AdminResult<User> = repo.atomically {
        when {
            !PinAuthenticator.isUserPinFormat(pin) -> fail(AdminError.INVALID_PIN_FORMAT)
            authenticator.isUserPinTaken(pin, exceptUserId = userId) -> fail(AdminError.PIN_TAKEN)
            else -> updateUser(userId) { it.copy(pinHash = hasher.hash(pin)) }
        }
    }

    /** Sets the per-user credit limit; must be zero or negative. */
    suspend fun setMinBalance(userId: String, cents: Cents): AdminResult<User> =
        if (cents > 0) fail(AdminError.INVALID_MIN_BALANCE) else updateUser(userId) { it.copy(minBalanceCents = cents) }

    suspend fun setDefaultMinBalance(cents: Cents): AdminResult<Unit> =
        if (cents > 0) fail(AdminError.INVALID_MIN_BALANCE) else updateSettings { it.copy(defaultMinBalanceCents = cents) }

    /**
     * Sets the credit limit of every user (active and inactive) and the default for new users to
     * [cents] (zero or negative). Returns the number of users updated.
     */
    suspend fun setMinBalanceForAll(cents: Cents): AdminResult<Int> =
        if (cents > 0) fail(AdminError.INVALID_MIN_BALANCE) else repo.atomically {
            repo.saveSettings(repo.settings().copy(defaultMinBalanceCents = cents))
            val users = repo.users()
            users.forEach { repo.upsertUser(it.copy(minBalanceCents = cents)) }
            AdminResult.Ok(users.size)
        }

    /**
     * Creates ([id] == null) or updates a product. New products are appended after the last
     * sort order unless [sortOrder] is given; on update a null [sortOrder] keeps the old one.
     */
    suspend fun upsertProduct(
        id: String?, name: String, priceCents: Cents, active: Boolean = true, sortOrder: Int? = null,
    ): AdminResult<Product> = repo.atomically {
        val existing = id?.let { pid -> repo.products().firstOrNull { it.id == pid } }
        when {
            name.isBlank() -> fail(AdminError.BLANK_NAME)
            priceCents <= 0 -> fail(AdminError.INVALID_PRICE)
            id != null && existing == null -> fail(AdminError.PRODUCT_NOT_FOUND)
            else -> {
                val order = sortOrder ?: existing?.sortOrder ?: ((repo.products().maxOfOrNull { it.sortOrder } ?: -1) + 1)
                val product = Product(id ?: idGenerator(), name.trim(), priceCents, active, order)
                repo.upsertProduct(product)
                AdminResult.Ok(product)
            }
        }
    }

    suspend fun setPaypalMeUrl(url: String): AdminResult<Unit> = updateSettings { it.copy(paypalMeUrl = url.trim()) }

    /** Sets the admin PIN (exactly 6 digits). */
    suspend fun setAdminPin(pin: String): AdminResult<Unit> =
        if (!PinAuthenticator.isAdminPinFormat(pin)) fail(AdminError.INVALID_PIN_FORMAT)
        else updateSettings { it.copy(adminPinHash = hasher.hash(pin)) }

    suspend fun setExportTime(time: LocalTime): AdminResult<Unit> = updateSettings { it.copy(exportTime = time) }

    /**
     * All users with balances: first the active ones by name, then the inactive ones by name
     * (both ignoring case). Used by the Nutzer and Guthaben tabs, so both show the same order.
     */
    suspend fun balances(): List<UserBalance> = repo.atomically {
        repo.users().map { UserBalance(it, repo.balance(it.id)) }.sortedWith(USER_ORDER)
    }

    private suspend fun updateUser(userId: String, change: (User) -> User): AdminResult<User> = repo.atomically {
        val user = repo.user(userId)
        if (user == null) {
            fail(AdminError.USER_NOT_FOUND)
        } else {
            val updated = change(user)
            repo.upsertUser(updated)
            AdminResult.Ok(updated)
        }
    }

    private suspend fun updateSettings(change: (Settings) -> Settings): AdminResult<Unit> = repo.atomically {
        repo.saveSettings(change(repo.settings()))
        AdminResult.Ok(Unit)
    }

    private fun isTrivialPin(pin: String): Boolean {
        val d = pin.map { it - '0' }
        val steps = d.zipWithNext { a, b -> b - a }
        return steps.all { it == 0 } || steps.all { it == 1 } || steps.all { it == -1 }
    }

    private fun fail(error: AdminError): AdminResult.Error = AdminResult.Error(error)

    companion object {
        private const val RANDOM_PIN_TRIES = 50

        /** Active users before inactive ones; within each group by name, ignoring case. */
        val USER_ORDER: Comparator<UserBalance> =
            compareBy<UserBalance> { !it.user.active }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.user.name }
                .thenBy { it.user.id }
    }
}
