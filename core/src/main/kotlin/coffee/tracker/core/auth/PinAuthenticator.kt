package coffee.tracker.core.auth

import coffee.tracker.core.model.User
import coffee.tracker.core.repo.LedgerRepository
import coffee.tracker.core.security.AttemptLimiter
import coffee.tracker.core.security.PinHasher
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Outcome of a PIN login attempt. */
sealed interface LoginResult {
    data class Success(val user: User) : LoginResult
    data object WrongPin : LoginResult
    data class Locked(val until: Instant) : LoginResult
    data object InvalidFormat : LoginResult
}

/** Outcome of an admin PIN login attempt. */
sealed interface AdminLoginResult {
    data object Success : AdminLoginResult
    data object WrongPin : AdminLoginResult
    data class Locked(val until: Instant) : AdminLoginResult
    data object InvalidFormat : AdminLoginResult
}

/** Checks user (4 digits) and admin (6 digits) PINs, with separate lockouts (5 failures lock for a fixed 30 s; the failing attempt that starts the lock already returns Locked). */
class PinAuthenticator(
    private val repo: LedgerRepository,
    private val hasher: PinHasher,
    clock: Clock,
    /** PBKDF2 is CPU-bound (one check per user), so it never runs on the caller's (UI) thread. */
    private val hashDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val userLimiter = AttemptLimiter.forUser(clock)
    private val adminLimiter = AttemptLimiter.forAdmin(clock)

    /** Logs in the active user whose PIN equals [pin]. */
    suspend fun loginUser(pin: String): LoginResult {
        if (!isUserPinFormat(pin)) return LoginResult.InvalidFormat
        userLimiter.lockedUntil()?.let { return LoginResult.Locked(it) }
        val candidates = repo.users().filter { it.active }
        val user = withContext(hashDispatcher) { candidates.firstOrNull { hasher.verify(pin, it.pinHash) } }
        return if (user != null) {
            userLimiter.recordSuccess()
            LoginResult.Success(user)
        } else {
            userLimiter.recordFailure()?.let { LoginResult.Locked(it) } ?: LoginResult.WrongPin
        }
    }

    /** Checks [pin] against the admin PIN hash from the settings. */
    suspend fun loginAdmin(pin: String): AdminLoginResult {
        if (!isAdminPinFormat(pin)) return AdminLoginResult.InvalidFormat
        adminLimiter.lockedUntil()?.let { return AdminLoginResult.Locked(it) }
        val hash = repo.settings().adminPinHash
        val ok = hash.isNotEmpty() && withContext(hashDispatcher) { hasher.verify(pin, hash) }
        return if (ok) {
            adminLimiter.recordSuccess()
            AdminLoginResult.Success
        } else {
            adminLimiter.recordFailure()?.let { AdminLoginResult.Locked(it) } ?: AdminLoginResult.WrongPin
        }
    }

    /** End of the active user-PIN lock, or null. Lets the UI show the countdown again after a mode switch. */
    fun userLockedUntil(): Instant? = userLimiter.lockedUntil()

    /** End of the active admin-PIN lock, or null. */
    fun adminLockedUntil(): Instant? = adminLimiter.lockedUntil()

    /** True if any user (active or not) other than [exceptUserId] already uses [pin]. */
    suspend fun isUserPinTaken(pin: String, exceptUserId: String? = null): Boolean {
        val others = repo.users().filter { it.id != exceptUserId }
        return withContext(hashDispatcher) { others.any { hasher.verify(pin, it.pinHash) } }
    }

    companion object {
        fun isUserPinFormat(pin: String) = pin.length == 4 && pin.all { it in '0'..'9' }
        fun isAdminPinFormat(pin: String) = pin.length == 6 && pin.all { it in '0'..'9' }
    }
}
