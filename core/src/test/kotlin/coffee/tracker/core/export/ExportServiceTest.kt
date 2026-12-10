package coffee.tracker.core.export

import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.model.User
import coffee.tracker.core.testing.InMemoryLedgerRepository
import coffee.tracker.core.testing.MapExportTarget
import coffee.tracker.core.testing.MutableClock
import coffee.tracker.core.testing.assertEquals
import coffee.tracker.core.testing.assertFalse
import coffee.tracker.core.testing.assertIs
import coffee.tracker.core.testing.assertNull
import coffee.tracker.core.testing.assertTrue
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class ExportServiceTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val repo = InMemoryLedgerRepository()
    private val target = MapExportTarget()
    private val clock = MutableClock(Instant.parse("2026-12-08T10:00:00Z"))
    private val service = ExportService(repo, target, clock, zone)
    private var n = 0

    @BeforeEach fun setUp() = runTest {
        repo.upsertUser(User("u1", "Anna", "h", -1000, true, Instant.parse("2026-01-01T00:00:00Z")))
        repo.upsertProduct(Product("p1", "Kaffee", 50, true, 0))
        repo.saveSettings(Settings(exportFolderUri = "content://usb"))
    }

    private suspend fun coffeeAt(iso: String) {
        repo.append(
            Transaction("t${++n}", Instant.parse(iso), "u1", TransactionType.COFFEE, "p1", -50, null, Actor.USER, null),
        )
    }

    private fun success(r: ExportReport) = assertIs<ExportReport.Success>(r)
    private fun logs() = target.files.keys.filter { it.endsWith(".jsonl") }.sorted()

    @Test fun `first export writes every day with transactions plus today`() = runTest {
        coffeeAt("2026-12-05T08:00:00Z")
        coffeeAt("2026-12-07T08:00:00Z")
        val report = success(service.export())
        assertEquals(listOf("kaffee-2026-12-05.jsonl", "kaffee-2026-12-07.jsonl", "kaffee-2026-12-08.jsonl"), logs())
        assertEquals(
            listOf("kaffee-2026-12-05.jsonl", "kaffee-2026-12-07.jsonl", "kaffee-2026-12-08.jsonl", "nutzer-2026-12-08_11-00.csv", "einstellungen-2026-12-08_11-00.json"),
            report.writtenFiles,
        )
        assertEquals(clock.instant(), repo.settings().lastExportAt)
        assertEquals(0, target.files.getValue("kaffee-2026-12-08.jsonl").size.toLong())
        assertTrue(target.text("kaffee-2026-12-05.jsonl").contains("\"userName\":\"Anna\""))
    }

    @Test fun `first export without transactions writes only today and device files`() = runTest {
        success(service.export())
        assertEquals(listOf("kaffee-2026-12-08.jsonl"), logs())
        assertTrue(target.exists("nutzer-2026-12-08_11-00.csv"))
        assertTrue(target.exists("einstellungen-2026-12-08_11-00.json"))
        assertFalse(target.text("einstellungen-2026-12-08_11-00.json").contains("content://usb"))
        assertTrue(target.text("nutzer-2026-12-08_11-00.csv").contains("Anna"))
    }

    @Test fun `bookings after the late export land in yesterdays file on next export`() = runTest {
        clock.set(Instant.parse("2026-12-07T22:30:00Z")) // 23:30 Berlin
        coffeeAt("2026-12-07T22:00:00Z")
        success(service.export())
        assertEquals(1, target.text("kaffee-2026-12-07.jsonl").lines().count { it.isNotBlank() })
        coffeeAt("2026-12-07T22:45:00Z") // 23:45 Berlin
        clock.set(Instant.parse("2026-12-08T22:30:00Z"))
        success(service.export())
        assertEquals(2, target.text("kaffee-2026-12-07.jsonl").lines().count { it.isNotBlank() })
        assertTrue(target.files.containsKey("kaffee-2026-12-08.jsonl"))
    }

    @Test fun `days before the last export are never touched or recreated`() = runTest {
        coffeeAt("2026-12-01T08:00:00Z")
        coffeeAt("2026-12-02T08:00:00Z")
        repo.saveSettings(repo.settings().copy(lastExportAt = Instant.parse("2026-12-05T10:00:00Z")))
        target.files["kaffee-2026-12-01.jsonl"] = "OLD".toByteArray()
        coffeeAt("2026-12-05T09:00:00Z")
        coffeeAt("2026-12-06T09:00:00Z")
        coffeeAt("2026-12-07T09:00:00Z")
        success(service.export())
        assertEquals("OLD", target.text("kaffee-2026-12-01.jsonl"))
        assertFalse(target.files.containsKey("kaffee-2026-12-02.jsonl"))
        assertEquals(
            listOf("kaffee-2026-12-01.jsonl", "kaffee-2026-12-05.jsonl", "kaffee-2026-12-06.jsonl", "kaffee-2026-12-07.jsonl", "kaffee-2026-12-08.jsonl"),
            logs(),
        )
    }

    @Test fun `missed days are written, days without transactions are skipped`() = runTest {
        repo.saveSettings(repo.settings().copy(lastExportAt = Instant.parse("2026-12-03T22:30:00Z")))
        coffeeAt("2026-12-06T09:00:00Z")
        success(service.export())
        assertEquals(listOf("kaffee-2026-12-06.jsonl", "kaffee-2026-12-08.jsonl"), logs())
    }

    @Test fun `day boundaries follow the configured zone`() = runTest {
        coffeeAt("2026-12-07T23:30:00Z") // 00:30 on the 8th in Berlin
        success(service.export())
        assertEquals(listOf("kaffee-2026-12-08.jsonl"), logs())
        assertEquals(1, target.text("kaffee-2026-12-08.jsonl").lines().count { it.isNotBlank() })
    }

    @Test fun `csv contains current balances`() = runTest {
        coffeeAt("2026-12-08T08:00:00Z")
        success(service.export())
        val rows = UsersCsvFormat(zone).parse(target.files.getValue("nutzer-2026-12-08_11-00.csv"))
        assertEquals(-50L, rows.single().balanceCents)
    }

    @Test fun `failure is reported and lastExportAt is kept`() = runTest {
        val before = Instant.parse("2026-12-01T10:00:00Z")
        repo.saveSettings(repo.settings().copy(lastExportAt = before))
        target.failOnWrite = true
        val r = assertIs<ExportReport.Failure>(service.export())
        assertTrue(r.message.contains("USB"))
        assertEquals(before, repo.settings().lastExportAt)
    }

    @Test fun `failure on first export leaves lastExportAt null and retry succeeds`() = runTest {
        target.failOnWrite = true
        assertIs<ExportReport.Failure>(service.export())
        assertNull(repo.settings().lastExportAt)
        target.failOnWrite = false
        success(service.export())
        assertEquals(clock.instant(), repo.settings().lastExportAt)
    }

    @Test fun `export keeps folder uri in settings`() = runTest {
        success(service.export())
        assertEquals("content://usb", repo.settings().exportFolderUri)
    }

    @Test fun `users and settings files are per day and older days are never touched`() = runTest {
        success(service.export())
        val day1Csv = target.files.getValue("nutzer-2026-12-08_11-00.csv").copyOf()
        target.files["nutzer-2026-12-07.csv"] = "OLD".toByteArray()
        target.files["einstellungen-2026-12-07.json"] = "OLD".toByteArray()
        clock.set(Instant.parse("2026-12-09T10:00:00Z"))
        repo.upsertUser(User("u2", "Ben", "h2", -1000, true, Instant.parse("2026-02-01T00:00:00Z")))
        success(service.export())
        assertEquals(day1Csv.toList(), target.files.getValue("nutzer-2026-12-08_11-00.csv").toList())
        assertEquals("OLD", target.text("nutzer-2026-12-07.csv"))
        assertEquals("OLD", target.text("einstellungen-2026-12-07.json"))
        assertTrue(target.text("nutzer-2026-12-09_11-00.csv").contains("Ben"))
        assertTrue(target.exists("einstellungen-2026-12-09_11-00.json"))
    }

    /** Target whose writes take virtual time and record start/end events. */
    private class SlowTarget : coffee.tracker.core.export.ExportTarget {
        val events = mutableListOf<String>()
        override suspend fun exists(fileName: String) = false
        override suspend fun write(fileName: String, bytes: ByteArray) {
            events += "start:$fileName"
            delay(100)
            events += "end:$fileName"
        }
        override suspend fun read(fileName: String): ByteArray? = null
        override suspend fun list(): List<String> = emptyList()
    }

    @Test fun `concurrent exports are serialized and both succeed`() = runTest {
        val slow = SlowTarget()
        val a = ExportService(repo, slow, clock, zone)
        val b = ExportService(repo, slow, clock, zone)
        val reports = listOf(async { a.export() }, async { b.export() }).awaitAll()
        reports.forEach { success(it) }
        val names = listOf("kaffee-2026-12-08.jsonl", "nutzer-2026-12-08_11-00.csv", "einstellungen-2026-12-08_11-00.json")
        val run = names.flatMap { listOf("start:$it", "end:$it") }
        assertEquals(run + run, slow.events)
    }

    @Test fun `every export adds a users and settings pair with its time`() = runTest {
        success(service.export())
        clock.set(Instant.parse("2026-12-08T22:30:00Z")) // 23:30 Berlin
        success(service.export())
        assertTrue(target.exists("nutzer-2026-12-08_11-00.csv"))
        assertTrue(target.exists("nutzer-2026-12-08_23-30.csv"))
        assertTrue(target.exists("einstellungen-2026-12-08_11-00.json"))
        assertTrue(target.exists("einstellungen-2026-12-08_23-30.json"))
    }

    @Test fun `re-export after a same-day restore keeps the bookings already on the stick`() = runTest {
        coffeeAt("2026-12-08T08:00:00Z")
        coffeeAt("2026-12-08T09:00:00Z")
        success(service.export())
        // Restore wipes the ledger and books one carry-over; lastExportAt is reset.
        repo.replaceAll(
            users = repo.users(), products = repo.products(),
            settings = repo.settings().copy(lastExportAt = null),
            transactions = listOf(
                Transaction("co1", Instant.parse("2026-12-08T10:30:00Z"), "u1", TransactionType.CARRY_OVER, null, -100, "Übertrag", Actor.SYSTEM, null),
            ),
        )
        clock.set(Instant.parse("2026-12-08T11:00:00Z"))
        success(service.export())
        val ids = target.text("kaffee-2026-12-08.jsonl").lines().filter { it.isNotBlank() }
            .map { Regex("\"id\":\"([^\"]+)\"").find(it)!!.groupValues[1] }
        assertEquals(listOf("t1", "t2", "co1"), ids)
    }

    @Test fun `merge keeps one line per id, the fresh one wins, ordered by time`() {
        val log = TransactionLogFormat(zone)
        val old = "{\"id\":\"b\",\"timestamp\":\"2026-12-08T10:00:00+01:00\",\"v\":\"old\"}\n" +
            "{\"id\":\"a\",\"timestamp\":\"2026-12-08T09:00:00+01:00\"}\n"
        val fresh = "{\"id\":\"b\",\"timestamp\":\"2026-12-08T10:00:00+01:00\",\"v\":\"new\"}\n" +
            "{\"id\":\"c\",\"timestamp\":\"2026-12-08T11:00:00+01:00\"}\n"
        val merged = log.merge(old.toByteArray(), fresh.toByteArray()).toString(Charsets.UTF_8).lines().filter { it.isNotBlank() }
        assertEquals(3, merged.size)
        assertTrue(merged[0].contains("\"a\""))
        assertTrue(merged[1].contains("\"new\""))
        assertTrue(merged[2].contains("\"c\""))
    }

    @Test fun `re-export repairs a damaged day log and keeps unreadable lines first`() = runTest {
        coffeeAt("2026-12-08T08:00:00Z")
        coffeeAt("2026-12-08T09:00:00Z")
        success(service.export())
        val lines = target.text("kaffee-2026-12-08.jsonl").lines().filter { it.isNotBlank() }
        // edited on a PC: garbage line in front, first booking deleted
        target.files["kaffee-2026-12-08.jsonl"] = ("kaputt\n" + lines[1] + "\n").toByteArray()
        success(service.export())
        val after = target.text("kaffee-2026-12-08.jsonl").lines().filter { it.isNotBlank() }
        assertEquals(listOf("kaputt") + lines, after)
    }
}
