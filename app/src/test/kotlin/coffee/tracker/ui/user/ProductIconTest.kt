package coffee.tracker.ui.user

import coffee.tracker.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProductIconTest {
    @Test fun `default products get their pictograms`() {
        assertEquals(R.drawable.ic_coffee_cappuccino, productIconRes("Cappuccino"))
        assertEquals(R.drawable.ic_coffee_espresso, productIconRes("Espresso"))
        assertEquals(R.drawable.ic_coffee_kaffee, productIconRes("Kaffee"))
        assertEquals(R.drawable.ic_coffee_espresso_2x, productIconRes("Espresso 2x"))
        assertEquals(R.drawable.ic_coffee_kaffee_2x, productIconRes("Kaffee 2x"))
    }

    @Test fun `matching ignores case and spacing of 2x`() {
        assertEquals(R.drawable.ic_coffee_kaffee_2x, productIconRes("kaffee 2 X"))
        assertEquals(R.drawable.ic_coffee_espresso_2x, productIconRes("Doppelter Espresso"))
        assertEquals(R.drawable.ic_coffee_espresso, productIconRes("Espresso extra"))
    }

    @Test fun `unknown products have no pictogram`() {
        assertNull(productIconRes("Tee"))
    }
}
