package coffee.tracker.core.admin

import coffee.tracker.core.auth.PinAuthenticator
import coffee.tracker.core.model.Settings
import coffee.tracker.core.security.PinHasher
import coffee.tracker.core.testing.InMemoryLedgerRepository
import coffee.tracker.core.testing.MutableClock
import coffee.tracker.core.testing.SequenceIds
import coffee.tracker.core.testing.assertEquals
import coffee.tracker.core.testing.assertFalse
import coffee.tracker.core.testing.assertIs
import coffee.tracker.core.testing.assertTrue
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class AdminServiceTest {
    private val repo = InMemoryLedgerRepository()
    private val hasher = PinHasher()
    private val clock = MutableClock(Instant.parse("2026-12-08T10:00:00Z"))
    private val auth = PinAuthenticator(repo, hasher, clock)
    private val admin = AdminService(repo, hasher, auth, clock, SequenceIds())

    private fun <T> AdminResult<T>.ok(): T = assertIs<AdminResult.Ok<T>>(this).value
    private fun AdminResult<*>.err(): AdminError = assertIs<AdminResult.Error>(this).error

    @Test fun `createUser uses default min balance`() = runTest {
        admin.setDefaultMinBalance(-2500).ok()
        val u = admin.createUser("  Anna ", "1234").ok()
        assertEquals("Anna", u.name)
        assertEquals(-2500, u.minBalanceCents)
        assertTrue(u.active)
        assertTrue(hasher.verify("1234", u.pinHash))
        assertEquals(u, repo.user(u.id))
    }

    @Test fun `createUser validation`() = runTest {
        assertEquals(AdminError.BLANK_NAME, admin.createUser("  ", "1234").err())
        assertEquals(AdminError.INVALID_PIN_FORMAT, admin.createUser("A", "123").err())
        assertEquals(AdminError.INVALID_PIN_FORMAT, admin.createUser("A", "12345").err())
        assertEquals(AdminError.INVALID_PIN_FORMAT, admin.createUser("A", "12a4").err())
        admin.createUser("A", "1234").ok()
        assertEquals(AdminError.PIN_TAKEN, admin.createUser("B", "1234").err())
        assertEquals(1, repo.users().size)
    }

    @Test fun `pin of inactive user stays taken`() = runTest {
        val a = admin.createUser("A", "1234").ok()
        admin.setActive(a.id, false).ok()
        assertEquals(AdminError.PIN_TAKEN, admin.createUser("B", "1234").err())
    }

    @Test fun `rename and activate`() = runTest {
        val a = admin.createUser("A", "1234").ok()
        assertEquals("Berta", admin.renameUser(a.id, " Berta ").ok().name)
        assertEquals(AdminError.BLANK_NAME, admin.renameUser(a.id, "").err())
        assertFalse(admin.setActive(a.id, false).ok().active)
        assertEquals(AdminError.USER_NOT_FOUND, admin.setActive("zzz", true).err())
        assertEquals(AdminError.USER_NOT_FOUND, admin.renameUser("zzz", "x").err())
    }

    @Test fun `resetPin must be unique but may keep own pin`() = runTest {
        val a = admin.createUser("A", "1111").ok()
        val b = admin.createUser("B", "2222").ok()
        assertEquals(AdminError.PIN_TAKEN, admin.resetPin(b.id, "1111").err())
        assertEquals(AdminError.INVALID_PIN_FORMAT, admin.resetPin(b.id, "22").err())
        assertEquals(AdminError.USER_NOT_FOUND, admin.resetPin("zzz", "3333").err())
        admin.resetPin(a.id, "1111").ok()
        val updated = admin.resetPin(b.id, "3333").ok()
        assertTrue(hasher.verify("3333", updated.pinHash))
        assertFalse(hasher.verify("2222", repo.user(b.id)!!.pinHash))
    }

    @Test fun `min balance must not be positive`() = runTest {
        val a = admin.createUser("A", "1111").ok()
        assertEquals(AdminError.INVALID_MIN_BALANCE, admin.setMinBalance(a.id, 1).err())
        assertEquals(0, admin.setMinBalance(a.id, 0).ok().minBalanceCents)
        assertEquals(-5000, admin.setMinBalance(a.id, -5000).ok().minBalanceCents)
        assertEquals(AdminError.INVALID_MIN_BALANCE, admin.setDefaultMinBalance(100).err())
        assertEquals(AdminError.USER_NOT_FOUND, admin.setMinBalance("zzz", -1).err())
    }

    @Test fun `setMinBalanceForAll updates all users and the default`() = runTest {
        val a = admin.createUser("A", "1111").ok()
        val b = admin.createUser("B", "2222").ok()
        admin.setActive(b.id, false).ok()
        assertEquals(2, admin.setMinBalanceForAll(-2500).ok())
        assertEquals(-2500, repo.user(a.id)!!.minBalanceCents)
        assertEquals(-2500, repo.user(b.id)!!.minBalanceCents)
        assertEquals(-2500, repo.settings().defaultMinBalanceCents)
        assertEquals(-2500, admin.createUser("C", "3333").ok().minBalanceCents)
    }

    @Test fun `setMinBalanceForAll rejects positive values`() = runTest {
        val a = admin.createUser("A", "1111").ok()
        assertEquals(AdminError.INVALID_MIN_BALANCE, admin.setMinBalanceForAll(1).err())
        assertEquals(-1000, repo.user(a.id)!!.minBalanceCents)
        assertEquals(0, admin.setMinBalanceForAll(0).ok().let { repo.user(a.id)!!.minBalanceCents })
    }

    @Test fun `products create update and validate`() = runTest {
        val p1 = admin.upsertProduct(null, " Kaffee ", 50).ok()
        val p2 = admin.upsertProduct(null, "Tee", 40).ok()
        assertEquals(0, p1.sortOrder.toLong())
        assertEquals(1, p2.sortOrder.toLong())
        assertEquals("Kaffee", p1.name)
        val changed = admin.upsertProduct(p1.id, "Kaffee", 60).ok()
        assertEquals(60, changed.priceCents)
        assertEquals(0, changed.sortOrder.toLong())
        assertEquals(2, repo.products().size)
        assertFalse(admin.upsertProduct(p2.id, "Tee", 40, active = false).ok().active)
        assertEquals(AdminError.INVALID_PRICE, admin.upsertProduct(null, "X", 0).err())
        assertEquals(AdminError.INVALID_PRICE, admin.upsertProduct(null, "X", -5).err())
        assertEquals(AdminError.BLANK_NAME, admin.upsertProduct(null, " ", 5).err())
        assertEquals(AdminError.PRODUCT_NOT_FOUND, admin.upsertProduct("zzz", "X", 5).err())
    }

    @Test fun `settings updates keep other fields`() = runTest {
        repo.saveSettings(Settings(exportFolderUri = "content://usb", lastExportAt = clock.instant()))
        admin.setPaypalMeUrl(" https://paypal.me/office ").ok()
        admin.setExportTime(LocalTime.of(18, 0)).ok()
        admin.setAdminPin("123456").ok()
        val s = repo.settings()
        assertEquals("https://paypal.me/office", s.paypalMeUrl)
        assertEquals(LocalTime.of(18, 0), s.exportTime)
        assertTrue(hasher.verify("123456", s.adminPinHash))
        assertEquals("content://usb", s.exportFolderUri)
        assertEquals(clock.instant(), s.lastExportAt)
    }

    @Test fun `admin pin must be six digits`() = runTest {
        assertEquals(AdminError.INVALID_PIN_FORMAT, admin.setAdminPin("1234").err())
        assertEquals(AdminError.INVALID_PIN_FORMAT, admin.setAdminPin("12345a").err())
        assertEquals("", repo.settings().adminPinHash)
    }

    @Test fun `balances sorted by name`() = runTest {
        val z = admin.createUser("zoe", "1111").ok()
        val a = admin.createUser("Anna", "2222").ok()
        val m = admin.createUser("Max", "3333").ok()
        repo.append(
            coffee.tracker.core.model.Transaction(
                "t", clock.instant(), m.id, coffee.tracker.core.model.TransactionType.CREDIT, null, 700, "x",
                coffee.tracker.core.model.Actor.ADMIN, null,
            ),
        )
        val list = admin.balances()
        assertEquals(listOf("Anna", "Max", "zoe"), list.map { it.user.name })
        assertEquals(listOf(0L, 700L, 0L), list.map { it.balanceCents })
        assertEquals(setOf(z.id, a.id, m.id), list.map { it.user.id }.toSet())
    }

    @Test fun `balances list active users first, then inactive, each alphabetically`() = runTest {
        // AN12: aaron, Anna, Ben, Dora active; Carla, Zoe inactive.
        val names = listOf("Dora", "Carla", "Zoe", "Ben", "aaron", "Anna")
        val users = names.mapIndexed { i, n -> admin.createUser(n, "5${i}8$i").ok() }.associateBy { it.name }
        admin.setActive(users.getValue("Carla").id, false).ok()
        admin.setActive(users.getValue("Zoe").id, false).ok()
        assertEquals(listOf("aaron", "Anna", "Ben", "Dora", "Carla", "Zoe"), admin.balances().map { it.user.name })

        // AN13: deactivating moves Ben to the inactive group at once, reactivating moves him back.
        admin.setActive(users.getValue("Ben").id, false).ok()
        assertEquals(listOf("aaron", "Anna", "Dora", "Ben", "Carla", "Zoe"), admin.balances().map { it.user.name })
        admin.setActive(users.getValue("Ben").id, true).ok()
        assertEquals(listOf("aaron", "Anna", "Ben", "Dora", "Carla", "Zoe"), admin.balances().map { it.user.name })
    }

    private val trivial =(0..9).map { it.toString().repeat(4) } +
        (0..6).map { s -> (s..s + 3).joinToString("") } + (0..6).map { s -> (s + 3 downTo s).joinToString("") }

    @Test fun `generated pin is four digits, not trivial and not taken`() = runTest {
        listOf("4821", "1357", "2468").forEachIndexed { i, pin ->
            val u = admin.createUser("U$i", pin).ok()
            if (i == 2) admin.setActive(u.id, false).ok()
        }
        repeat(30) {
            val pin = admin.generateFreeUserPin().ok()
            assertTrue(PinAuthenticator.isUserPinFormat(pin), pin)
            assertFalse(pin in trivial, "trivial: $pin")
            assertFalse(auth.isUserPinTaken(pin), "taken: $pin")
        }
    }

    @Test fun `trivial pins are never generated`() = runTest {
        repeat(500) { assertFalse(admin.generateFreeUserPin().ok() in trivial) }
        assertEquals(24, trivial.size.toLong())
    }

    @Test fun `generator falls back to scanning when random candidates are all taken`() = runTest {
        admin.createUser("A", "4821").ok()
        val stuck = object : java.util.Random() {
            override fun nextInt(bound: Int): Int = 4821
        }
        val gen = AdminService(repo, hasher, auth, clock, SequenceIds("g"), stuck)
        val pin = gen.generateFreeUserPin().ok()
        assertFalse(pin == "4821")
        assertTrue(PinAuthenticator.isUserPinFormat(pin))
        assertFalse(pin in trivial)
    }

    @Test fun `manual pin of an inactive user is rejected on create and reset`() = runTest {
        val a = admin.createUser("A", "4821").ok()
        admin.setActive(a.id, false).ok()
        assertEquals(AdminError.PIN_TAKEN, admin.createUser("B", "4821").err())
        val b = admin.createUser("B", "5932").ok()
        assertEquals(AdminError.PIN_TAKEN, admin.resetPin(b.id, "4821").err())
    }
}
