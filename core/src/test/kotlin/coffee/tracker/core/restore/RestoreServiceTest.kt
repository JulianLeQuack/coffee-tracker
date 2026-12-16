package coffee.tracker.core.restore

import coffee.tracker.core.admin.UserBalance
import coffee.tracker.core.export.ExportService
import coffee.tracker.core.export.SettingsJsonFormat
import coffee.tracker.core.export.UsersCsvFormat
import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.model.User
import coffee.tracker.core.testing.InMemoryLedgerRepository
import coffee.tracker.core.testing.MapExportTarget
import coffee.tracker.core.testing.MutableClock
import coffee.tracker.core.testing.SequenceIds
import coffee.tracker.core.testing.assertEquals
import coffee.tracker.core.testing.assertIs
import coffee.tracker.core.testing.assertNull
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class RestoreServiceTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val clock = MutableClock(Instant.parse("2026-12-08T10:00:00Z"))
    private val target = MapExportTarget()
    private val csv = UsersCsvFormat(zone)
    private val created = Instant.parse("2026-01-01T00:00:00Z")

    private fun user(id: String, name: String = id) = User(id, name, "hash-$id", -1000, true, created)

    private fun seedTarget(
        rows: List<UserBalance>, version: Int = 1, csvName: String = "nutzer-2026-12-08.csv",
        jsonName: String = "einstellungen-2026-12-08.json",
    ) {
        target.files[csvName] = csv.encode(rows, clock.instant())
        val json = SettingsJsonFormat.encode(
            listOf(Product("p1", "Kaffee", 55, true, 0)),
            Settings(paypalMeUrl = "https://paypal.me/x", exportTime = LocalTime.of(20, 15), adminPinHash = "adminhash"),
        ).toString(Charsets.UTF_8).replace("\"schemaVersion\": 1", "\"schemaVersion\": $version")
        target.files[jsonName] = json.toByteArray()
    }

    private fun service(repo: InMemoryLedgerRepository) = RestoreService(repo, target, clock, SequenceIds("co"), zone)

    @Test fun `restores users products settings and carry over balances`() = runTest {
        seedTarget(listOf(UserBalance(user("a"), -250), UserBalance(user("b"), 0), UserBalance(user("c"), 1000)))
        val repo = InMemoryLedgerRepository()
        repo.upsertUser(user("old"))
        repo.saveSettings(Settings(exportFolderUri = "content://usb", lastExportAt = Instant.EPOCH))

        val r = assertIs<RestoreResult.Success>(service(repo).restore())
        assertEquals(3, r.userCount.toLong())
        assertEquals(1, r.productCount.toLong())
        assertEquals(2, r.carryOverCount.toLong())

        assertEquals(listOf("a", "b", "c"), repo.users().map { it.id })
        assertEquals(-250, repo.balance("a"))
        assertEquals(0, repo.balance("b"))
        assertEquals(1000, repo.balance("c"))
        val tx = repo.transactionsForUser("a").single()
        assertEquals(TransactionType.CARRY_OVER, tx.type)
        assertEquals(Actor.SYSTEM, tx.createdBy)
        assertEquals("Übertrag aus Wiederherstellung", tx.comment)
        assertEquals(clock.instant(), tx.timestamp)
        assertEquals(0, repo.transactionsForUser("b").size.toLong())

        val s = repo.settings()
        assertEquals("content://usb", s.exportFolderUri)
        assertNull(s.lastExportAt)
        assertEquals("https://paypal.me/x", s.paypalMeUrl)
        assertEquals(LocalTime.of(20, 15), s.exportTime)
        assertEquals("adminhash", s.adminPinHash)
        assertEquals(55L, repo.products().single().priceCents)
    }

    @Test fun `full export and restore round trip keeps balances`() = runTest {
        val src = InMemoryLedgerRepository()
        src.upsertUser(user("a", "Jürgen; \"J\""))
        src.upsertProduct(Product("p1", "Kaffee", 50, true, 0))
        src.append(Transaction("t", clock.instant(), "a", TransactionType.COFFEE, "p1", -50, null, Actor.USER, null))
        ExportService(src, target, clock, zone).export()
        val dst = InMemoryLedgerRepository()
        assertIs<RestoreResult.Success>(service(dst).restore())
        assertEquals("Jürgen; \"J\"", dst.user("a")?.name)
        assertEquals(-50, dst.balance("a"))
    }

    @Test fun `missing files are invalid`() = runTest {
        val repo = InMemoryLedgerRepository()
        assertIs<RestoreResult.Invalid>(service(repo).restore())
        seedTarget(listOf(UserBalance(user("a"), 0)))
        target.files.remove("einstellungen-2026-12-08.json")
        assertIs<RestoreResult.Invalid>(service(repo).restore())
    }

    @Test fun `validation errors leave the database untouched`() = runTest {
        val repo = InMemoryLedgerRepository()
        repo.upsertUser(user("keep"))

        seedTarget(emptyList())
        assertIs<RestoreResult.Invalid>(service(repo).restore())

        seedTarget(listOf(UserBalance(user("a"), 0), UserBalance(user("a"), 5)))
        assertIs<RestoreResult.Invalid>(service(repo).restore())

        seedTarget(listOf(UserBalance(user("a"), 0)), version = 2)
        assertIs<RestoreResult.Invalid>(service(repo).restore())

        target.files["nutzer-2026-12-08.csv"] = "garbage".toByteArray()
        assertIs<RestoreResult.Invalid>(service(repo).restore())

        assertEquals(listOf("keep"), repo.users().map { it.id })
    }

    @Test fun `restores from the newest date having both files`() = runTest {
        seedTarget(listOf(UserBalance(user("old"), 0)), csvName = "nutzer-2026-12-05.csv", jsonName = "einstellungen-2026-12-05.json")
        seedTarget(listOf(UserBalance(user("mid"), 0)), csvName = "nutzer-2026-12-07.csv", jsonName = "einstellungen-2026-12-07.json")
        // newest csv has no matching settings file and must be ignored
        target.files["nutzer-2026-12-09.csv"] = csv.encode(listOf(UserBalance(user("lonely"), 0)), clock.instant())
        target.files["nutzer-2026-12-08.csv.tmp"] = "garbage".toByteArray()
        val repo = InMemoryLedgerRepository()
        assertIs<RestoreResult.Success>(service(repo).restore())
        assertEquals(listOf("mid"), repo.users().map { it.id })
    }

    @Test fun `falls back to legacy undated files`() = runTest {
        seedTarget(listOf(UserBalance(user("legacy"), 0)), csvName = "nutzer.csv", jsonName = "einstellungen.json")
        val repo = InMemoryLedgerRepository()
        assertIs<RestoreResult.Success>(service(repo).restore())
        assertEquals(listOf("legacy"), repo.users().map { it.id })
    }

    @Test fun `dated pair wins over legacy files`() = runTest {
        seedTarget(listOf(UserBalance(user("legacy"), 0)), csvName = "nutzer.csv", jsonName = "einstellungen.json")
        seedTarget(listOf(UserBalance(user("dated"), 0)))
        val repo = InMemoryLedgerRepository()
        assertIs<RestoreResult.Success>(service(repo).restore())
        assertEquals(listOf("dated"), repo.users().map { it.id })
    }

    @Test fun `lists complete backups newest first with legacy last`() = runTest {
        seedTarget(listOf(UserBalance(user("legacy"), 0)), csvName = "nutzer.csv", jsonName = "einstellungen.json")
        seedTarget(listOf(UserBalance(user("a"), 0)), csvName = "nutzer-2026-12-05.csv", jsonName = "einstellungen-2026-12-05.json")
        seedTarget(listOf(UserBalance(user("b"), 0)), csvName = "nutzer-2026-12-07.csv", jsonName = "einstellungen-2026-12-07.json")
        target.files["nutzer-2026-12-09.csv"] = csv.encode(listOf(UserBalance(user("lonely"), 0)), clock.instant())
        target.files["einstellungen-2026-12-08.json.tmp"] = "garbage".toByteArray()
        val points = service(InMemoryLedgerRepository()).restorePoints()
        assertEquals(
            listOf(RestorePoint(java.time.LocalDate.of(2026, 12, 7)), RestorePoint(java.time.LocalDate.of(2026, 12, 5)), RestorePoint.LEGACY),
            points,
        )
    }

    @Test fun `restores a chosen older date`() = runTest {
        seedTarget(listOf(UserBalance(user("old"), 0)), csvName = "nutzer-2026-12-05.csv", jsonName = "einstellungen-2026-12-05.json")
        seedTarget(listOf(UserBalance(user("new"), 0)), csvName = "nutzer-2026-12-07.csv", jsonName = "einstellungen-2026-12-07.json")
        val repo = InMemoryLedgerRepository()
        assertIs<RestoreResult.Success>(service(repo).restore(RestorePoint(java.time.LocalDate.of(2026, 12, 5))))
        assertEquals(listOf("old"), repo.users().map { it.id })
    }

    @Test fun `no backups gives an empty list`() = runTest {
        assertEquals(emptyList<RestorePoint>(), service(InMemoryLedgerRepository()).restorePoints())
    }

    @Test fun `timed exports are listed newest first and an older one of the same day can be restored`() = runTest {
        seedTarget(listOf(UserBalance(user("morning"), 0)), csvName = "nutzer-2026-12-08_09-15.csv", jsonName = "einstellungen-2026-12-08_09-15.json")
        seedTarget(listOf(UserBalance(user("evening"), 0)), csvName = "nutzer-2026-12-08_23-30.csv", jsonName = "einstellungen-2026-12-08_23-30.json")
        seedTarget(listOf(UserBalance(user("old"), 0)), csvName = "nutzer-2026-12-07.csv", jsonName = "einstellungen-2026-12-07.json")
        // incomplete pair: settings of a different minute
        target.files["nutzer-2026-12-09_08-00.csv"] = csv.encode(listOf(UserBalance(user("lonely"), 0)), clock.instant())
        target.files["einstellungen-2026-12-09_08-01.json"] = target.files.getValue("einstellungen-2026-12-07.json")
        val svc = service(InMemoryLedgerRepository())
        val points = svc.restorePoints()
        assertEquals(
            listOf("2026-12-08_23-30", "2026-12-08_09-15", "2026-12-07"),
            points.map { it.stamp.toString() },
        )
        val repo = InMemoryLedgerRepository()
        assertIs<RestoreResult.Success>(service(repo).restore(points[1]))
        assertEquals(listOf("morning"), repo.users().map { it.id })
        val newestRepo = InMemoryLedgerRepository()
        assertIs<RestoreResult.Success>(service(newestRepo).restore())
        assertEquals(listOf("evening"), newestRepo.users().map { it.id })
    }

    @Test fun `an old pair without time sorts after the timed pairs of the same day`() = runTest {
        seedTarget(listOf(UserBalance(user("old"), 0)), csvName = "nutzer-2026-12-09.csv", jsonName = "einstellungen-2026-12-09.json")
        seedTarget(listOf(UserBalance(user("timed"), 0)), csvName = "nutzer-2026-12-09_23-30.csv", jsonName = "einstellungen-2026-12-09_23-30.json")
        val points = service(InMemoryLedgerRepository()).restorePoints()
        assertEquals(listOf("2026-12-09_23-30", "2026-12-09"), points.map { it.stamp.toString() })
        val repo = InMemoryLedgerRepository()
        assertIs<RestoreResult.Success>(service(repo).restore(points[1]))
        assertEquals(listOf("old"), repo.users().map { it.id })
    }

    @Test fun `export folders and loose pairs are listed together, incomplete folders are left out`() = runTest {
        // W13: loose pair from v1.0.6, export folders from v1.0.7, one folder without settings file
        seedTarget(listOf(UserBalance(user("loose"), 0)), csvName = "nutzer-2026-12-09_23-30.csv", jsonName = "einstellungen-2026-12-09_23-30.json")
        seedTarget(
            listOf(UserBalance(user("folder"), 0)),
            csvName = "2026-12-16_23-30/nutzer-2026-12-16_23-30.csv", jsonName = "2026-12-16_23-30/einstellungen-2026-12-16_23-30.json",
        )
        target.files["2026-12-17_23-30/nutzer-2026-12-17_23-30.csv"] = csv.encode(listOf(UserBalance(user("lonely"), 0)), clock.instant())
        target.files["2026-12-17_23-30/kaffee-2026-12-17.jsonl"] = ByteArray(0)
        val points = service(InMemoryLedgerRepository()).restorePoints()
        assertEquals(listOf("2026-12-16_23-30", "2026-12-09_23-30"), points.map { it.stamp.toString() })
        assertEquals(listOf("2026-12-16_23-30", null), points.map { it.folder })
        assertEquals("2026-12-16_23-30/nutzer-2026-12-16_23-30.csv", points[0].csvPath)

        val fromFolder = InMemoryLedgerRepository()
        assertIs<RestoreResult.Success>(service(fromFolder).restore())
        assertEquals(listOf("folder"), fromFolder.users().map { it.id })
        val fromLoose = InMemoryLedgerRepository()
        assertIs<RestoreResult.Success>(service(fromLoose).restore(points[1]))
        assertEquals(listOf("loose"), fromLoose.users().map { it.id })
    }
}
