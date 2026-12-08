package coffee.tracker

import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.model.User
import coffee.tracker.data.toEntity
import coffee.tracker.data.toModel
import java.time.Instant
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class MappersTest {
    @Test fun user() {
        val u = User("u1", "Anna", "h", -1000, true, Instant.ofEpochMilli(1_700_000_000_123))
        assertEquals(u, u.toEntity().toModel())
    }

    @Test fun product() {
        val p = Product("p1", "Kaffee", 50, true, 2)
        assertEquals(p, p.toEntity().toModel())
    }

    @Test fun transaction() {
        val t = Transaction("t1", Instant.ofEpochMilli(1_700_000_000_000), "u1", TransactionType.COFFEE, "p1", -50, null, Actor.USER, null)
        assertEquals(t, t.toEntity().toModel())
        assertEquals(1_700_000_000_000, t.toEntity().timestamp)
    }

    @Test fun settings() {
        val s = Settings(paypalMeUrl = "x", exportTime = LocalTime.of(7, 5), exportFolderUri = "content://a", lastExportAt = Instant.ofEpochMilli(5))
        assertEquals(s, s.toEntity().toModel())
        assertEquals("07:05", s.toEntity().exportTime)
        assertEquals(0, s.toEntity().id)
    }
}
