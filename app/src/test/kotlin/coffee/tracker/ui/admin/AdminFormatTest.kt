package coffee.tracker.ui.admin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdminFormatTest {
    @Test
    fun parsesValidAmounts() {
        assertEquals(1000L, parseEuroToCents("10"))
        assertEquals(1050L, parseEuroToCents("10,5"))
        assertEquals(1050L, parseEuroToCents("10,50"))
        assertEquals(1050L, parseEuroToCents("10.50"))
        assertEquals(-320L, parseEuroToCents("-3,20"))
        assertEquals(5L, parseEuroToCents("0,05"))
        assertEquals(1000L, parseEuroToCents(" 10 € "))
        assertEquals(0L, parseEuroToCents("0"))
    }

    @Test
    fun rejectsInvalidAmounts() {
        assertNull(parseEuroToCents(""))
        assertNull(parseEuroToCents("abc"))
        assertNull(parseEuroToCents("1,234"))
        assertNull(parseEuroToCents("10,"))
        assertNull(parseEuroToCents(",5"))
        assertNull(parseEuroToCents("1,2,3"))
        assertNull(parseEuroToCents("--3"))
    }

    @Test
    fun formatsEuro() {
        assertEquals("1,50 €", formatEuroAdmin(150))
        assertEquals("-3,20 €", formatEuroAdmin(-320))
        assertEquals("0,05 €", formatEuroAdmin(5))
        assertEquals("-3,20", centsToInput(-320))
        assertEquals("1.234,56 €", formatEuroAdmin(123456))
        assertEquals("-1.000.000,00 €", formatEuroAdmin(-100000000))
        assertEquals("1234,56", centsToInput(123456))
        assertEquals(123456L, parseEuroToCents(centsToInput(123456)))
    }

    @Test
    fun validatesPaypalUrl() {
        assertTrue(isValidPaypalUrl("https://paypal.me/kaffee"))
        assertTrue(isValidPaypalUrl("https://www.paypal.me/kaffee"))
        assertTrue(isValidPaypalUrl(""))
        assertFalse(isValidPaypalUrl("http://paypal.me/kaffee"))
        assertFalse(isValidPaypalUrl("https://evil.com/paypal.me/"))
        assertFalse(isValidPaypalUrl("https://paypal.me/"))
    }
}
