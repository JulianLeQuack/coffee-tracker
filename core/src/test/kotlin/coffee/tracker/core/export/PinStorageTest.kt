package coffee.tracker.core.export

import coffee.tracker.core.admin.AdminResult
import coffee.tracker.core.admin.AdminService
import coffee.tracker.core.auth.PinAuthenticator
import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.security.PinHasher
import coffee.tracker.core.testing.InMemoryLedgerRepository
import coffee.tracker.core.testing.MapExportTarget
import coffee.tracker.core.testing.MutableClock
import coffee.tracker.core.testing.SequenceIds
import coffee.tracker.core.testing.assertEquals
import coffee.tracker.core.testing.assertFalse
import coffee.tracker.core.testing.assertIs
import coffee.tracker.core.testing.assertTrue
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/** PINs must only ever leave the app as `pbkdf2$...` hashes. */
class PinStorageTest {
    @Test fun `exports contain only pin hashes`() = runTest {
        val zone = ZoneId.of("Europe/Berlin")
        val repo = InMemoryLedgerRepository()
        val clock = MutableClock(Instant.parse("2026-12-08T10:00:00Z"))
        val hasher = PinHasher(iterations = 10)
        val admin = AdminService(repo, hasher, PinAuthenticator(repo, hasher, clock), clock, SequenceIds())
        val userPins = listOf("4821", "1357", "9046")
        val adminPin = "715283"
        val users = userPins.mapIndexed { i, pin ->
            assertIs<AdminResult.Ok<coffee.tracker.core.model.User>>(admin.createUser("User$i", pin)).value
        }
        admin.setAdminPin(adminPin)
        repo.upsertProduct(Product("p1", "Kaffee", 50, true, 0))
        repo.append(Transaction("t1", clock.instant(), users[0].id, TransactionType.COFFEE, "p1", -50, null, Actor.USER, null))

        val target = MapExportTarget()
        assertIs<ExportReport.Success>(ExportService(repo, target, clock, zone).export())

        // users CSV: the pinHash column is a pbkdf2 hash and never a plain PIN
        val rows = UsersCsvFormat(zone).parse(target.files.getValue("2026-12-08_11-00/nutzer-2026-12-08_11-00.csv"))
        assertEquals(3, rows.size.toLong())
        rows.forEach {
            assertTrue(it.user.pinHash.startsWith("pbkdf2$"), it.user.pinHash)
            assertFalse(it.user.pinHash in userPins)
        }
        val csvFields = target.text("2026-12-08_11-00/nutzer-2026-12-08_11-00.csv").lines().flatMap { it.split(';') }.map { it.trim('"', '﻿') }
        (userPins + adminPin).forEach { assertFalse(it in csvFields, "plain PIN $it as CSV field") }

        // settings JSON: admin PIN hash only
        val json = kotlinx.serialization.json.Json.parseToJsonElement(target.text("2026-12-08_11-00/einstellungen-2026-12-08_11-00.json"))
        val adminHash = (json as kotlinx.serialization.json.JsonObject)["adminPinHash"]!!
            .let { (it as kotlinx.serialization.json.JsonPrimitive).content }
        assertTrue(adminHash.startsWith("pbkdf2$"))
        assertTrue(hasher.verify(adminPin, adminHash))
        assertFalse(json.toString().contains("\"$adminPin\""))

        // transaction logs: JSONL lines never carry a PIN value
        target.files.filterKeys { it.endsWith(".jsonl") }.values.forEach { bytes ->
            val text = bytes.toString(Charsets.UTF_8)
            (userPins + adminPin).forEach { assertFalse(text.contains("\"$it\""), "plain PIN $it in log") }
            assertFalse(text.contains("pin", ignoreCase = true))
        }
    }
}
