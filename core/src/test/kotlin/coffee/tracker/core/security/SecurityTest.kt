package coffee.tracker.core.security

import coffee.tracker.core.testing.MutableClock
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import org.junit.jupiter.api.Test
import coffee.tracker.core.testing.assertEquals
import coffee.tracker.core.testing.assertFalse
import coffee.tracker.core.testing.assertNotEquals
import coffee.tracker.core.testing.assertNull
import coffee.tracker.core.testing.assertTrue

class PinHasherTest {
    private val hasher = PinHasher()

    @Test fun `hash has expected format`() {
        val parts = hasher.hash("1234").split("$")
        assertEquals(4, parts.size)
        assertEquals("pbkdf2", parts[0])
        assertEquals("10000", parts[1])
        assertEquals(16, java.util.Base64.getDecoder().decode(parts[2]).size)
    }

    @Test fun `verify accepts right and rejects wrong pin`() {
        val h = hasher.hash("1234")
        assertTrue(hasher.verify("1234", h))
        assertFalse(hasher.verify("1235", h))
    }

    @Test fun `salt makes hashes differ`() {
        assertNotEquals(hasher.hash("1234"), hasher.hash("1234"))
    }

    @Test fun `seeded random is deterministic`() {
        fun seeded() = SecureRandom.getInstance("SHA1PRNG").apply { setSeed(42) }
        assertEquals(PinHasher(seeded()).hash("1234"), PinHasher(seeded()).hash("1234"))
    }

    @Test fun `malformed hashes never verify`() {
        for (bad in listOf("", "abc", "pbkdf2\$1\$a", "pbkdf2\$x\$AA==\$AA==", "md5\$1\$AA==\$AA==", "pbkdf2\$10\$!!\$!!")) {
            assertFalse(hasher.verify("1234", bad), bad)
        }
    }
}

class AttemptLimiterTest {
    private val clock = MutableClock(Instant.parse("2026-12-08T10:00:00Z"))
    private val limiter = AttemptLimiter.forUser(clock)

    @Test fun `locks after five failures`() {
        repeat(4) { limiter.recordFailure() }
        assertFalse(limiter.isLocked())
        limiter.recordFailure()
        assertTrue(limiter.isLocked())
        assertEquals(clock.instant().plusSeconds(30), limiter.lockedUntil())
    }

    @Test fun `unlocks after duration`() {
        repeat(5) { limiter.recordFailure() }
        clock.advance(Duration.ofSeconds(29))
        assertTrue(limiter.isLocked())
        clock.advance(Duration.ofSeconds(1))
        assertFalse(limiter.isLocked())
        assertNull(limiter.lockedUntil())
    }

    @Test fun `success resets failure count`() {
        repeat(4) { limiter.recordFailure() }
        limiter.recordSuccess()
        repeat(4) { limiter.recordFailure() }
        assertFalse(limiter.isLocked())
    }

    @Test fun `failures after unlock start counting anew`() {
        repeat(5) { limiter.recordFailure() }
        clock.advance(Duration.ofSeconds(31))
        repeat(4) { limiter.recordFailure() }
        assertFalse(limiter.isLocked())
    }

    @Test fun `admin limiter locks for 30 seconds`() {
        val admin = AttemptLimiter.forAdmin(clock)
        repeat(5) { admin.recordFailure() }
        assertEquals(clock.instant().plusSeconds(30), admin.lockedUntil())
    }

    @Test fun `fifth failure returns lock end immediately`() {
        repeat(4) { assertNull(limiter.recordFailure()) }
        assertEquals(clock.instant().plusSeconds(30), limiter.recordFailure())
    }

    @Test fun `failures during lock do not extend it`() {
        repeat(5) { limiter.recordFailure() }
        val until = limiter.lockedUntil()
        clock.advance(Duration.ofSeconds(10))
        repeat(10) { assertNull(limiter.recordFailure()) }
        assertEquals(until, limiter.lockedUntil())
    }

    @Test fun `second lock cycle is again exactly 30 seconds`() {
        repeat(5) { limiter.recordFailure() }
        clock.advance(Duration.ofSeconds(30))
        assertFalse(limiter.isLocked())
        repeat(4) { assertNull(limiter.recordFailure()) }
        assertFalse(limiter.isLocked())
        assertEquals(clock.instant().plusSeconds(30), limiter.recordFailure())
        assertEquals(clock.instant().plusSeconds(30), limiter.lockedUntil())
    }
}
