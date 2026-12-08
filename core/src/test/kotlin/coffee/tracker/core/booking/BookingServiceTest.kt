package coffee.tracker.core.booking

import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.model.User
import coffee.tracker.core.testing.InMemoryLedgerRepository
import coffee.tracker.core.testing.MutableClock
import coffee.tracker.core.testing.SequenceIds
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import coffee.tracker.core.testing.assertEquals
import coffee.tracker.core.testing.assertIs
import coffee.tracker.core.testing.assertNull

class BookingServiceTest {
    private val repo = InMemoryLedgerRepository()
    private val clock = MutableClock(Instant.parse("2026-12-08T10:00:00Z"))
    private val service = BookingService(repo, clock, SequenceIds())

    @BeforeEach fun setUp() = runTest {
        repo.upsertUser(User("u1", "Anna", "h", -1000, true, clock.instant()))
        repo.upsertUser(User("off", "Off", "h", -1000, false, clock.instant()))
        repo.upsertProduct(Product("p1", "Kaffee", 50, true, 0))
        repo.upsertProduct(Product("p2", "Alt", 50, false, 1))
    }

    private suspend fun balance() = repo.balance("u1")

    @Test fun `books a coffee`() = runTest {
        val r = assertIs<BookingResult.Booked>(service.bookCoffee("u1", "p1"))
        assertEquals(-50, r.newBalance)
        assertEquals(-50, r.transaction.amountCents)
        assertEquals(TransactionType.COFFEE, r.transaction.type)
        assertEquals(Actor.USER, r.transaction.createdBy)
        assertEquals("p1", r.transaction.productId)
        assertEquals(clock.instant(), r.transaction.timestamp)
        assertEquals(r.transaction, repo.transaction(r.transaction.id))
    }

    @Test fun `exactly at the limit is allowed`() = runTest {
        service.credit("u1", 100, "x")
        repeat(22) { assertIs<BookingResult.Booked>(service.bookCoffee("u1", "p1")) } // 100 - 1100 = -1000
        assertEquals(-1000, balance())
    }

    @Test fun `one cent below the limit is refused`() = runTest {
        repo.upsertUser(User("u1", "Anna", "h", -1000, true, clock.instant()))
        repo.upsertProduct(Product("p3", "Teuer", 1001, true, 2))
        val r = assertIs<BookingResult.BelowLimit>(service.bookCoffee("u1", "p3"))
        assertEquals(BookingResult.BelowLimit(0, -1000, 1001), r)
        assertEquals(0, balance())
        assertIs<BookingResult.Booked>(service.bookCoffee("u1", "p1"))
    }

    @Test fun `refused when next coffee would cross the limit`() = runTest {
        repo.append(tx("t0", TransactionType.CORRECTION, -960))
        val r = assertIs<BookingResult.BelowLimit>(service.bookCoffee("u1", "p1"))
        assertEquals(-960, r.balance)
        assertEquals(-1000, r.limit)
        assertEquals(50, r.price)
    }

    @Test fun `inactive user or product and unknown ids`() = runTest {
        assertEquals(BookingResult.UserInactive, service.bookCoffee("off", "p1"))
        assertEquals(BookingResult.ProductInactive, service.bookCoffee("u1", "p2"))
        assertEquals(BookingResult.NotFound, service.bookCoffee("zzz", "p1"))
        assertEquals(BookingResult.NotFound, service.bookCoffee("u1", "zzz"))
        assertEquals(0, balance())
    }

    private fun tx(id: String, type: TransactionType, amount: Long) =
        Transaction(id, clock.instant(), "u1", type, null, amount, null, Actor.ADMIN, null)

    private suspend fun book() = assertIs<BookingResult.Booked>(service.bookCoffee("u1", "p1")).transaction

    @Test fun `undo within window`() = runTest {
        val coffee = book()
        clock.advance(Duration.ofMillis(4900))
        val r = assertIs<UndoResult.Undone>(service.undo(coffee.id))
        assertEquals(TransactionType.STORNO, r.storno.type)
        assertEquals(50, r.storno.amountCents)
        assertEquals(coffee.id, r.storno.referenceId)
        assertEquals(Actor.USER, r.storno.createdBy)
        assertEquals(0, r.newBalance)
    }

    @Test fun `undo exactly at five seconds is still ok`() = runTest {
        val coffee = book()
        clock.advance(Duration.ofSeconds(5))
        assertIs<UndoResult.Undone>(service.undo(coffee.id))
    }

    @Test fun `undo after window refused`() = runTest {
        val coffee = book()
        clock.advance(Duration.ofMillis(5100))
        assertEquals(UndoResult.WindowExpired, service.undo(coffee.id))
        assertEquals(-50, balance())
    }

    @Test fun `double undo refused`() = runTest {
        val coffee = book()
        assertIs<UndoResult.Undone>(service.undo(coffee.id))
        assertEquals(UndoResult.AlreadyUndone, service.undo(coffee.id))
        assertEquals(0, balance())
    }

    @Test fun `undo of non coffee or unknown refused`() = runTest {
        val credit = assertIs<AdjustmentResult.Booked>(service.credit("u1", 500, "bar")).transaction
        assertEquals(UndoResult.NotACoffee, service.undo(credit.id))
        val coffee = book()
        val storno = assertIs<UndoResult.Undone>(service.undo(coffee.id)).storno
        assertEquals(UndoResult.NotACoffee, service.undo(storno.id))
        assertEquals(UndoResult.NotFound, service.undo("nope"))
    }

    @Test fun `credit validates and books`() = runTest {
        assertEquals(AdjustmentResult.InvalidAmount, service.credit("u1", 0, "x"))
        assertEquals(AdjustmentResult.InvalidAmount, service.credit("u1", -5, "x"))
        assertEquals(AdjustmentResult.CommentRequired, service.credit("u1", 5, "  "))
        assertEquals(AdjustmentResult.UserNotFound, service.credit("zzz", 5, "x"))
        val ok = assertIs<AdjustmentResult.Booked>(service.credit("u1", 1000, " PayPal "))
        assertEquals(TransactionType.CREDIT, ok.transaction.type)
        assertEquals(Actor.ADMIN, ok.transaction.createdBy)
        assertEquals("PayPal", ok.transaction.comment)
        assertEquals(1000, ok.newBalance)
        assertNull(ok.transaction.productId)
    }

    @Test fun `correction accepts both signs but not zero`() = runTest {
        assertEquals(AdjustmentResult.InvalidAmount, service.correction("u1", 0, "x"))
        assertEquals(AdjustmentResult.CommentRequired, service.correction("u1", -5, ""))
        assertEquals(AdjustmentResult.UserNotFound, service.correction("zzz", -5, "x"))
        assertEquals(-300, assertIs<AdjustmentResult.Booked>(service.correction("u1", -300, "Fehler")).newBalance)
        val plus = assertIs<AdjustmentResult.Booked>(service.correction("u1", 100, "Fehler")).transaction
        assertEquals(TransactionType.CORRECTION, plus.type)
        assertEquals(-200, balance())
    }
}
