package coffee.tracker.core.export

import coffee.tracker.core.admin.UserBalance
import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.model.User
import coffee.tracker.core.testing.assertEquals
import coffee.tracker.core.testing.assertFalse
import coffee.tracker.core.testing.assertTrue
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private val berlin = ZoneId.of("Europe/Berlin")

class TransactionLogFormatTest {
    private val format = TransactionLogFormat(berlin)
    private val users = listOf(User("u1", "Jürgen \"JJ\" Müller", "h", -1000, true, Instant.EPOCH))
    private val products = listOf(Product("p1", "Kaffee", 50, true, 0))

    private fun tx(id: String, type: TransactionType = TransactionType.COFFEE, comment: String? = null) = Transaction(
        id, Instant.parse("2026-12-08T12:05:00Z"), "u1", type, if (type == TransactionType.COFFEE) "p1" else null,
        -50, comment, Actor.USER, if (type == TransactionType.STORNO) "t0" else null,
    )

    @Test fun `file name uses date`() {
        assertEquals("kaffee-2026-12-08.jsonl", format.fileName(LocalDate.of(2026, 12, 8)))
    }

    @Test fun `one json object per line with all fields`() {
        val text = format.encode(listOf(tx("t1"), tx("t2", TransactionType.STORNO, "Grund; \"x\"\nzwei")), users, products)
            .toString(Charsets.UTF_8)
        assertTrue(text.endsWith("\n"))
        val lines = text.trimEnd('\n').split('\n')
        assertEquals(2, lines.size)
        val o = Json.parseToJsonElement(lines[0]).jsonObject
        assertEquals(
            setOf(
                "id", "timestamp", "userId", "userName", "type", "productId", "productName", "amountCents",
                "comment", "createdBy", "referenceId",
            ),
            o.keys,
        )
        assertEquals("2026-12-08T13:05:00+01:00", o.getValue("timestamp").jsonPrimitive.content)
        assertEquals("Jürgen \"JJ\" Müller", o.getValue("userName").jsonPrimitive.content)
        assertEquals("Kaffee", o.getValue("productName").jsonPrimitive.content)
        assertEquals("-50", o.getValue("amountCents").jsonPrimitive.content)
        assertEquals(JsonNull, o.getValue("comment"))
        val second: JsonObject = Json.parseToJsonElement(lines[1]).jsonObject
        assertEquals("Grund; \"x\"\nzwei", second.getValue("comment").jsonPrimitive.content)
        assertEquals("t0", second.getValue("referenceId").jsonPrimitive.content)
        assertEquals(JsonNull, second.getValue("productId"))
    }

    @Test fun `summer time offset and empty input`() {
        val t = tx("t1").copy(timestamp = Instant.parse("2026-07-01T10:00:00Z"))
        val o = Json.parseToJsonElement(format.encode(listOf(t), users, products).toString(Charsets.UTF_8).trim()).jsonObject
        assertEquals("2026-07-01T12:00:00+02:00", o.getValue("timestamp").jsonPrimitive.content)
        assertEquals(0, format.encode(emptyList(), users, products).size)
    }
}

class UsersCsvFormatTest {
    private val format = UsersCsvFormat(berlin)
    private val rows = listOf(
        UserBalance(User("u1", "Anna", "pbkdf2\$10000\$abc==\$def==", -1000, true, Instant.parse("2026-01-02T03:04:05Z")), -250),
        UserBalance(User("u2", "Jürgen; \"JJ\"\nMüller", "h", 0, false, Instant.parse("2026-06-02T03:04:05Z")), 1234),
    )

    @Test fun `starts with bom and header`() {
        val bytes = format.encode(rows, Instant.parse("2026-12-08T10:00:00Z"))
        assertEquals(listOf(0xEF, 0xBB, 0xBF), bytes.take(3).map { it.toInt() and 0xFF })
        val text = bytes.toString(Charsets.UTF_8).removePrefix("﻿")
        assertTrue(text.startsWith("id;name;pinHash;minBalanceCents;balanceCents;active;createdAt;exportedAt\r\n"))
        assertTrue(text.contains("2026-01-02T04:04:05+01:00"))
        assertTrue(text.contains("\"Jürgen; \"\"JJ\"\"\nMüller\""))
    }

    @Test fun `round trip`() {
        val parsed = format.parse(format.encode(rows, Instant.parse("2026-12-08T10:00:00Z")))
        assertEquals(rows, parsed)
    }

    @Test fun `parse tolerates missing bom and lf line ends`() {
        val text = "id;name;pinHash;minBalanceCents;balanceCents;active;createdAt;exportedAt\n" +
            "u1;Anna;h;-1000;5;true;2026-01-02T03:04:05+00:00;2026-12-08T10:00:00+00:00\n\n"
        val parsed = format.parse(text.toByteArray())
        assertEquals(1, parsed.size)
        assertEquals(5L, parsed[0].balanceCents)
    }

    @Test fun `parse tolerates bom and crlf in excel resaved files`() {
        val text = "﻿id;name;pinHash;minBalanceCents;balanceCents;active;createdAt;exportedAt\r\n" +
            "u1;\"Ä;B\";h;-1000;5;false;2026-01-02T03:04:05+00:00;2026-12-08T10:00:00+00:00"
        val parsed = format.parse(text.toByteArray())
        assertEquals("Ä;B", parsed[0].user.name)
        assertFalse(parsed[0].user.active)
    }

    @Test fun `empty user list round trips`() {
        assertEquals(emptyList<UserBalance>(), format.parse(format.encode(emptyList(), Instant.EPOCH)))
    }

    @Test fun `malformed input is rejected`() {
        val header = "id;name;pinHash;minBalanceCents;balanceCents;active;createdAt;exportedAt\n"
        assertThrows<ExportFormatException> { format.parse("a;b\n".toByteArray()) }
        assertThrows<ExportFormatException> { format.parse((header + "u1;A;h\n").toByteArray()) }
        assertThrows<ExportFormatException> {
            format.parse((header + "u1;A;h;x;5;true;2026-01-02T03:04:05+00:00;e\n").toByteArray())
        }
        assertThrows<ExportFormatException> {
            format.parse((header + "u1;A;h;1;5;maybe;2026-01-02T03:04:05+00:00;e\n").toByteArray())
        }
        assertThrows<ExportFormatException> { format.parse((header + "u1;A;h;1;5;true;yesterday;e\n").toByteArray()) }
        assertThrows<ExportFormatException> { format.parse((header + "u1;\"A;h\n").toByteArray()) }
    }
}

class SettingsJsonFormatTest {
    private val products = listOf(Product("p2", "Tee", 40, false, 1), Product("p1", "Kaffee", 50, true, 0))
    private val settings = Settings(
        paypalMeUrl = "https://paypal.me/büro", currency = "EUR", defaultMinBalanceCents = -2000,
        adminPinHash = "pbkdf2\$1\$a\$b", exportTime = LocalTime.of(7, 5),
        exportFolderUri = "content://secret/usb", lastExportAt = Instant.parse("2026-12-08T10:00:00Z"),
    )

    @Test fun `excludes device fields and writes expected keys`() {
        val text = SettingsJsonFormat.encode(products, settings).toString(Charsets.UTF_8)
        assertFalse(text.contains("exportFolderUri"))
        assertFalse(text.contains("lastExportAt"))
        assertFalse(text.contains("content://secret"))
        val o = Json.parseToJsonElement(text).jsonObject
        assertEquals(
            setOf("schemaVersion", "products", "paypalMeUrl", "currency", "defaultMinBalanceCents", "adminPinHash", "exportTime"),
            o.keys,
        )
        assertEquals("07:05", o.getValue("exportTime").jsonPrimitive.content)
        assertEquals("1", o.getValue("schemaVersion").jsonPrimitive.content)
    }

    @Test fun `round trip resets device fields and sorts products`() {
        val parsed = SettingsJsonFormat.parse(SettingsJsonFormat.encode(products, settings))
        assertEquals(products.sortedBy { it.sortOrder }, parsed.products)
        assertEquals(settings.copy(exportFolderUri = null, lastExportAt = null), parsed.settings)
    }

    @Test fun `rejects bad schema version and garbage`() {
        val good = SettingsJsonFormat.encode(products, settings).toString(Charsets.UTF_8)
        assertThrows<ExportFormatException> { SettingsJsonFormat.parse(good.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2").toByteArray()) }
        assertThrows<ExportFormatException> { SettingsJsonFormat.parse("not json".toByteArray()) }
        assertThrows<ExportFormatException> { SettingsJsonFormat.parse(good.replace("07:05", "7pm").toByteArray()) }
        assertThrows<ExportFormatException> { SettingsJsonFormat.parse("{}".toByteArray()) }
    }
}
