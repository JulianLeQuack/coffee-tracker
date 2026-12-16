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
    /** All day logs on the stick, as paths (`folder/kaffee-....jsonl` or loose `kaffee-....jsonl`). */
    private fun logs() = target.files.keys.filter { it.endsWith(".jsonl") }.sorted()
    private val f1 = "2026-12-08_11-00" // export folder at 10:00Z = 11:00 Berlin
    private fun lines(path: String) = target.text(path).lines().count { it.isNotBlank() }

    @Test fun `first export writes every day with transactions plus today`() = runTest {
        coffeeAt("2026-12-05T08:00:00Z")
        coffeeAt("2026-12-07T08:00:00Z")
        val report = success(service.export())
        assertEquals(listOf("$f1/kaffee-2026-12-05.jsonl", "$f1/kaffee-2026-12-07.jsonl", "$f1/kaffee-2026-12-08.jsonl"), logs())
        assertEquals(f1, report.folder)
        assertEquals(
            listOf("kaffee-2026-12-05.jsonl", "kaffee-2026-12-07.jsonl", "kaffee-2026-12-08.jsonl", "nutzer-2026-12-08_11-00.csv", "einstellungen-2026-12-08_11-00.json"),
            report.writtenFiles,
        )
        assertEquals(clock.instant(), repo.settings().lastExportAt)
        assertEquals(0, target.files.getValue("$f1/kaffee-2026-12-08.jsonl").size.toLong())
        assertTrue(target.text("$f1/kaffee-2026-12-05.jsonl").contains("\"userName\":\"Anna\""))
        assertEquals(emptyList<String>(), target.list()) // nothing loose in the USB folder
    }

    @Test fun `first export without transactions writes only today and device files`() = runTest {
        success(service.export())
        assertEquals(listOf("$f1/kaffee-2026-12-08.jsonl"), logs())
        assertEquals(listOf(f1), target.folders())
        assertEquals(
            listOf("kaffee-2026-12-08.jsonl", "nutzer-2026-12-08_11-00.csv", "einstellungen-2026-12-08_11-00.json"),
            target.folder(f1).list(),
        )
        assertFalse(target.text("$f1/einstellungen-2026-12-08_11-00.json").contains("content://usb"))
        assertTrue(target.text("$f1/nutzer-2026-12-08_11-00.csv").contains("Anna"))
    }

    @Test fun `bookings after the late export land in yesterdays file on next export`() = runTest {
        clock.set(Instant.parse("2026-12-07T22:30:00Z")) // 23:30 Berlin
        coffeeAt("2026-12-07T22:00:00Z")
        success(service.export())
        assertEquals(1, lines("2026-12-07_23-30/kaffee-2026-12-07.jsonl"))
        val firstFolder = target.files.filterKeys { it.startsWith("2026-12-07_23-30/") }.mapValues { it.value.toList() }
        coffeeAt("2026-12-07T22:45:00Z") // 23:45 Berlin
        clock.set(Instant.parse("2026-12-08T22:30:00Z"))
        success(service.export())
        // X6: the new folder has yesterday (with the late booking) and today; yesterday's folder is unchanged.
        assertEquals(2, lines("2026-12-08_23-30/kaffee-2026-12-07.jsonl"))
        assertTrue(target.files.containsKey("2026-12-08_23-30/kaffee-2026-12-08.jsonl"))
        assertEquals(firstFolder, target.files.filterKeys { it.startsWith("2026-12-07_23-30/") }.mapValues { it.value.toList() })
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
        assertEquals(
            listOf("$f1/kaffee-2026-12-05.jsonl", "$f1/kaffee-2026-12-06.jsonl", "$f1/kaffee-2026-12-07.jsonl", "$f1/kaffee-2026-12-08.jsonl", "kaffee-2026-12-01.jsonl"),
            logs(),
        )
    }

    @Test fun `missed days are written, days without transactions are skipped`() = runTest {
        repo.saveSettings(repo.settings().copy(lastExportAt = Instant.parse("2026-12-03T22:30:00Z")))
        coffeeAt("2026-12-06T09:00:00Z")
        success(service.export())
        assertEquals(listOf("$f1/kaffee-2026-12-06.jsonl", "$f1/kaffee-2026-12-08.jsonl"), logs())
    }

    @Test fun `day boundaries follow the configured zone`() = runTest {
        coffeeAt("2026-12-07T23:30:00Z") // 00:30 on the 8th in Berlin
        success(service.export())
        assertEquals(listOf("$f1/kaffee-2026-12-08.jsonl"), logs())
        assertEquals(1, lines("$f1/kaffee-2026-12-08.jsonl"))
    }

    @Test fun `csv contains current balances`() = runTest {
        coffeeAt("2026-12-08T08:00:00Z")
        success(service.export())
        val rows = UsersCsvFormat(zone).parse(target.files.getValue("$f1/nutzer-2026-12-08_11-00.csv"))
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

    @Test fun `earlier export folders and loose files of older versions are never touched`() = runTest {
        target.files["nutzer-2026-12-07_23-30.csv"] = "OLD".toByteArray()
        target.files["einstellungen-2026-12-07_23-30.json"] = "OLD".toByteArray()
        target.files["kaffee-2026-12-07.jsonl"] = "OLD".toByteArray()
        success(service.export())
        val day1 = target.files.filterKeys { it.startsWith("$f1/") }.mapValues { it.value.toList() }
        clock.set(Instant.parse("2026-12-09T10:00:00Z"))
        repo.upsertUser(User("u2", "Ben", "h2", -1000, true, Instant.parse("2026-02-01T00:00:00Z")))
        success(service.export())
        assertEquals(day1, target.files.filterKeys { it.startsWith("$f1/") }.mapValues { it.value.toList() })
        assertEquals("OLD", target.text("nutzer-2026-12-07_23-30.csv"))
        assertEquals("OLD", target.text("einstellungen-2026-12-07_23-30.json"))
        assertEquals("OLD", target.text("kaffee-2026-12-07.jsonl"))
        assertEquals(listOf("einstellungen-2026-12-07_23-30.json", "kaffee-2026-12-07.jsonl", "nutzer-2026-12-07_23-30.csv"), target.list().sorted())
        assertTrue(target.text("2026-12-09_11-00/nutzer-2026-12-09_11-00.csv").contains("Ben"))
        assertTrue(target.exists("2026-12-09_11-00/einstellungen-2026-12-09_11-00.json"))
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
        override suspend fun folders(): List<String> = emptyList()
        override fun folder(name: String): coffee.tracker.core.export.ExportTarget = this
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

    @Test fun `every export gets its own folder with its time`() = runTest {
        coffeeAt("2026-12-08T08:00:00Z")
        success(service.export())
        val first = target.files.filterKeys { it.startsWith("$f1/") }.mapValues { it.value.toList() }
        // X5: book again the same day and export again
        coffeeAt("2026-12-08T21:00:00Z")
        clock.set(Instant.parse("2026-12-08T22:30:00Z")) // 23:30 Berlin
        assertEquals("2026-12-08_23-30", success(service.export()).folder)
        assertEquals(listOf(f1, "2026-12-08_23-30"), target.folders().sorted())
        assertEquals(first, target.files.filterKeys { it.startsWith("$f1/") }.mapValues { it.value.toList() })
        assertEquals(
            listOf("kaffee-2026-12-08.jsonl", "nutzer-2026-12-08_23-30.csv", "einstellungen-2026-12-08_23-30.json"),
            target.folder("2026-12-08_23-30").list(),
        )
        assertEquals(2, lines("2026-12-08_23-30/kaffee-2026-12-08.jsonl"))
    }

    @Test fun `two exports in the same minute share one folder`() = runTest {
        coffeeAt("2026-12-08T08:00:00Z")
        success(service.export())
        coffeeAt("2026-12-08T09:59:30Z")
        clock.set(Instant.parse("2026-12-08T10:00:40Z"))
        success(service.export())
        assertEquals(listOf(f1), target.folders())
        assertEquals(3, target.folder(f1).list().size)
        assertEquals(2, lines("$f1/kaffee-2026-12-08.jsonl"))
        assertFalse(target.files.keys.any { it.endsWith(".tmp") })
    }

    @Test fun `log of a day merges with the newest earlier folder, not an older one`() = runTest {
        coffeeAt("2026-12-08T08:00:00Z")
        target.files["2026-12-08_09-00/kaffee-2026-12-08.jsonl"] = "old\n".toByteArray()
        target.files["2026-12-08_10-00/kaffee-2026-12-08.jsonl"] = "newer\n".toByteArray()
        target.files["kaffee-2026-12-08.jsonl"] = "loose\n".toByteArray()
        success(service.export())
        val text = target.text("$f1/kaffee-2026-12-08.jsonl")
        assertTrue(text.startsWith("newer\n"), text)
        assertFalse(text.contains("old") || text.contains("loose"), text)
    }

    @Test fun `log of a day falls back to the loose file of an older version`() = runTest {
        coffeeAt("2026-12-08T08:00:00Z")
        target.files["kaffee-2026-12-08.jsonl"] = "loose\n".toByteArray()
        success(service.export())
        assertTrue(target.text("$f1/kaffee-2026-12-08.jsonl").startsWith("loose\n"))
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
        val ids = target.text("2026-12-08_12-00/kaffee-2026-12-08.jsonl").lines().filter { it.isNotBlank() }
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
        val lines = target.text("$f1/kaffee-2026-12-08.jsonl").lines().filter { it.isNotBlank() }
        // edited on a PC: garbage line in front, first booking deleted
        target.files["$f1/kaffee-2026-12-08.jsonl"] = ("kaputt\n" + lines[1] + "\n").toByteArray()
        clock.set(Instant.parse("2026-12-08T10:05:00Z"))
        success(service.export())
        val after = target.text("2026-12-08_11-05/kaffee-2026-12-08.jsonl").lines().filter { it.isNotBlank() }
        assertEquals(listOf("kaputt") + lines, after)
    }
}
