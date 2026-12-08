package coffee.tracker.core.auth

import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.User
import coffee.tracker.core.security.PinHasher
import coffee.tracker.core.testing.InMemoryLedgerRepository
import coffee.tracker.core.testing.MutableClock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import coffee.tracker.core.testing.assertEquals
import coffee.tracker.core.testing.assertFalse
import coffee.tracker.core.testing.assertIs
import coffee.tracker.core.testing.assertTrue

class PinAuthenticatorTest {
    private val repo = InMemoryLedgerRepository()
    private val hasher = PinHasher()
    private val clock = MutableClock(Instant.parse("2026-12-08T10:00:00Z"))
    private val auth = PinAuthenticator(repo, hasher, clock)

    private suspend fun addUser(id: String, pin: String, active: Boolean = true) =
        repo.upsertUser(User(id, "User $id", hasher.hash(pin), -1000, active, clock.instant()))

    @BeforeEach fun setUp() = kotlinx.coroutines.test.runTest {
        addUser("a", "1111"); addUser("b", "2222"); addUser("c", "3333", active = false)
        repo.saveSettings(Settings(adminPinHash = hasher.hash("123456")))
    }

    @Test fun `login finds the right user`() = runTest {
        val r = auth.loginUser("2222")
        assertEquals("b", assertIs<LoginResult.Success>(r).user.id)
    }

    @Test fun `wrong pin and inactive user are rejected`() = runTest {
        assertEquals(LoginResult.WrongPin, auth.loginUser("9999"))
        assertEquals(LoginResult.WrongPin, auth.loginUser("3333"))
    }

    @Test fun `invalid format does not count as failure`() = runTest {
        for (bad in listOf("", "123", "12345", "12a4", "١٢٣٤")) assertEquals(LoginResult.InvalidFormat, auth.loginUser(bad))
        repeat(10) { auth.loginUser("123") }
        assertIs<LoginResult.Success>(auth.loginUser("1111"))
    }

    @Test fun `locks after five failures and unlocks after 30 seconds`() = runTest {
        repeat(4) { assertEquals(LoginResult.WrongPin, auth.loginUser("9999")) }
        val fifth = assertIs<LoginResult.Locked>(auth.loginUser("9999"))
        assertEquals(clock.instant().plusSeconds(30), fifth.until)
        val locked = assertIs<LoginResult.Locked>(auth.loginUser("1111"))
        assertEquals(fifth.until, locked.until)
        clock.advance(Duration.ofSeconds(31))
        assertIs<LoginResult.Success>(auth.loginUser("1111"))
    }

    @Test fun `attempts during lock do not extend it`() = runTest {
        repeat(5) { auth.loginUser("9999") }
        val first = assertIs<LoginResult.Locked>(auth.loginUser("9999"))
        clock.advance(Duration.ofSeconds(20))
        val again = assertIs<LoginResult.Locked>(auth.loginUser("9999"))
        assertEquals(first.until, again.until)
    }

    @Test fun `lock end is readable for the countdown and cleared after expiry`() = runTest {
        repeat(4) { auth.loginUser("9999") }
        val fifth = assertIs<LoginResult.Locked>(auth.loginUser("9999"))
        assertEquals(fifth.until, auth.userLockedUntil())
        assertEquals(null, auth.adminLockedUntil())
        clock.advance(Duration.ofSeconds(31))
        assertEquals(null, auth.userLockedUntil())
    }

    @Test fun `success resets the failure counter`() = runTest {
        repeat(4) { auth.loginUser("9999") }
        auth.loginUser("1111")
        repeat(4) { auth.loginUser("9999") }
        assertIs<LoginResult.Success>(auth.loginUser("1111"))
    }

    @Test fun `admin login needs six digits`() = runTest {
        assertEquals(AdminLoginResult.InvalidFormat, auth.loginAdmin("1234"))
        assertEquals(AdminLoginResult.WrongPin, auth.loginAdmin("654321"))
        assertEquals(AdminLoginResult.Success, auth.loginAdmin("123456"))
    }

    @Test fun `admin locks for 30 seconds independent of user limiter`() = runTest {
        repeat(4) { assertEquals(AdminLoginResult.WrongPin, auth.loginAdmin("000000")) }
        val fifth = assertIs<AdminLoginResult.Locked>(auth.loginAdmin("000000"))
        assertEquals(clock.instant().plusSeconds(30), fifth.until)
        assertIs<AdminLoginResult.Locked>(auth.loginAdmin("123456"))
        assertIs<LoginResult.Success>(auth.loginUser("1111"))
        clock.advance(Duration.ofSeconds(29))
        assertIs<AdminLoginResult.Locked>(auth.loginAdmin("123456"))
        clock.advance(Duration.ofSeconds(1))
        assertEquals(AdminLoginResult.Success, auth.loginAdmin("123456"))
    }

    @Test fun `admin login fails when no admin pin is set`() = runTest {
        repo.saveSettings(Settings())
        assertEquals(AdminLoginResult.WrongPin, auth.loginAdmin("123456"))
    }

    @Test fun `pin uniqueness covers inactive users and honours exception`() = runTest {
        assertTrue(auth.isUserPinTaken("1111"))
        assertTrue(auth.isUserPinTaken("3333"))
        assertFalse(auth.isUserPinTaken("4444"))
        assertFalse(auth.isUserPinTaken("1111", exceptUserId = "a"))
        assertTrue(auth.isUserPinTaken("1111", exceptUserId = "b"))
    }
}
