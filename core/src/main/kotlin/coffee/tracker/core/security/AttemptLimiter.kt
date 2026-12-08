package coffee.tracker.core.security

import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Locks for a fixed [lockDuration] after [maxFailures] consecutive failures. The lock never grows:
 * attempts during a lock are ignored and do not extend it, and once it expires the failure counter
 * starts from 0 again. A success clears everything.
 */
class AttemptLimiter(
    private val maxFailures: Int,
    private val lockDuration: Duration,
    private val clock: Clock,
) {
    private var failures = 0
    private var lockEnd: Instant? = null

    /**
     * Registers a failed attempt; ignored while already locked.
     * Returns the end of the new lock if this failure started one, otherwise null.
     */
    @Synchronized
    fun recordFailure(): Instant? {
        if (isLocked()) return null
        failures++
        if (failures < maxFailures) return null
        failures = 0
        val end = clock.instant().plus(lockDuration)
        lockEnd = end
        return end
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

        /** 5 failures, 30 s lock. */
        fun forAdmin(clock: Clock) = AttemptLimiter(5, Duration.ofSeconds(30), clock)
    }
}
