package coffee.tracker.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.model.User
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class RoomLedgerRepositoryTest {
    private lateinit var db: CoffeeDatabase
    private lateinit var repo: RoomLedgerRepository

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, CoffeeDatabase::class.java).build()
        repo = RoomLedgerRepository(db)
    }

    @After fun tearDown() = db.close()

    private fun user(id: String) = User(id, id, "h", -1000, true, Instant.ofEpochMilli(0))
    private fun tx(id: String, userId: String, ts: Long, amount: Long) =
        Transaction(id, Instant.ofEpochMilli(ts), userId, TransactionType.CREDIT, null, amount, "c", Actor.ADMIN, null)

    @Test fun balanceIsSumAndZeroWhenEmpty() = runTest {
        repo.upsertUser(user("u1"))
        assertEquals(0L, repo.balance("u1"))
        repo.append(tx("t1", "u1", 1, 500))
        repo.append(tx("t2", "u1", 2, -150))
        assertEquals(350L, repo.balance("u1"))
    }

    @Test fun betweenIsHalfOpen() = runTest {
        repo.upsertUser(user("u1"))
        repo.append(tx("t1", "u1", 10, 1))
        repo.append(tx("t2", "u1", 20, 1))
        assertEquals(listOf("t1"), repo.transactionsBetween(Instant.ofEpochMilli(10), Instant.ofEpochMilli(20)).map { it.id })
    }

    @Test fun defaultSettingsWhenNoRow() = runTest {
        assertEquals(Settings(), repo.settings())
    }

    @Test fun replaceAllWipesOldState() = runTest {
        repo.upsertUser(user("old"))
        repo.append(tx("told", "old", 1, 100))
        repo.replaceAll(listOf(user("new")), emptyList(), Settings(paypalMeUrl = "p"), listOf(tx("tnew", "new", 2, 7)))
        assertEquals(listOf("new"), repo.users().map { it.id })
        assertEquals(0L, repo.balance("old"))
        assertEquals(7L, repo.balance("new"))
        assertEquals("p", repo.settings().paypalMeUrl)
    }
}
