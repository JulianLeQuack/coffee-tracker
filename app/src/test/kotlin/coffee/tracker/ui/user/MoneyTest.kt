package coffee.tracker.ui.user

import kotlin.test.Test
import kotlin.test.assertEquals

class MoneyTest {
    @Test fun zero() = assertEquals("0,00 €", formatEuro(0))
    @Test fun positive() = assertEquals("4,20 €", formatEuro(420))
    @Test fun negative() = assertEquals("-3,50 €", formatEuro(-350))
    @Test fun limit() = assertEquals("-10,00 €", formatEuro(-1000))
    @Test fun smallCents() = assertEquals("0,05 €", formatEuro(5))
    @Test fun smallNegativeCents() = assertEquals("-0,05 €", formatEuro(-5))
    @Test fun wholeEuros() = assertEquals("12,00 €", formatEuro(1200))
    @Test fun thousands() = assertEquals("1.234,56 €", formatEuro(123456))
}
