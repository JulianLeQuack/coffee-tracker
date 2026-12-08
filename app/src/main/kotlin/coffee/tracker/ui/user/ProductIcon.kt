package coffee.tracker.ui.user

import androidx.annotation.DrawableRes
import coffee.tracker.R

/**
 * Pictogram for a product, chosen by its name (products are admin-editable, there is no icon field):
 * "cappuccino", "espresso" or "kaffee"/"coffee", with the 2x variant when the name contains "2x".
 * Returns null for names that match none of them; the tile then shows text only.
 */
@DrawableRes
fun productIconRes(name: String): Int? {
    val n = name.lowercase()
    val double = Regex("""\b2\s*x\b""").containsMatchIn(n) || n.contains("doppel")
    return when {
        "cappuccino" in n -> R.drawable.ic_coffee_cappuccino // no 2x pictogram for cappuccino
        "espresso" in n -> if (double) R.drawable.ic_coffee_espresso_2x else R.drawable.ic_coffee_espresso
        "kaffee" in n || "coffee" in n -> if (double) R.drawable.ic_coffee_kaffee_2x else R.drawable.ic_coffee_kaffee
        else -> null
    }
}
