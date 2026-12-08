package coffee.tracker.core.security

import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Locks for [lockDuration] after [maxFailures] consecutive failures. The failure counter restarts
 * when a lock begins, and a success clears everything.
 */
class AttemptLimiter(
    private val maxFailures: Int,
    private val lockDuration: Duration,
    private val clock: Clock,
) {
    private var failures = 0
    private var lockEnd: Instant? = null

    /** Registers a failed attempt; ignored while already locked. */
    @Synchronized
    fun recordFailure() {
        if (isLocked()) return
        failures++
        if (failures >= maxFailures) {
            failures = 0
            lockEnd = clock.instant().plus(lockDuration)
        }
    }

    /** Resets failures and any lock. */
    @Synchronized
    fun recordSuccess() {
        failures = 0
        lockEnd = null
    }

    /** True while the lock is active. */
    @Synchronized
    fun isLocked(): Boolean = lockEnd?.let { clock.instant().isBefore(it) } ?: false

    /** End of the active lock, or null when not locked. */
    @Synchronized
    fun lockedUntil(): Instant? = if (isLocked()) lockEnd else null

    companion object {
        /** 5 failures, 30 s lock. */
        fun forUser(clock: Clock) = AttemptLimiter(5, Duration.ofSeconds(30), clock)

        /** 5 failures, 5 min lock. */
        fun forAdmin(clock: Clock) = AttemptLimiter(5, Duration.ofMinutes(5), clock)
    }
}
