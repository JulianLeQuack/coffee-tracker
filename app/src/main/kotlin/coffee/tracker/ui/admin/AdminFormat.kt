package coffee.tracker.ui.admin

import coffee.tracker.core.admin.AdminError
import coffee.tracker.core.model.Cents
import coffee.tracker.core.model.TransactionType
import coffee.tracker.ui.user.formatEuro
import kotlin.math.abs

/**
 * Parses a euro amount typed by the admin ("10", "10,5", "10.50", "-3,20") into cents.
 * Returns null for anything that is not a plain amount with at most two decimals.
 */
fun parseEuroToCents(input: String): Long? {
    val text = input.trim().removeSuffix("€").trim()
    val match = Regex("""^([+-]?)(\d{1,9})(?:[.,](\d{1,2}))?$""").matchEntire(text) ?: return null
    val (sign, whole, frac) = match.destructured
    val cents = whole.toLong() * 100 + frac.padEnd(2, '0').ifEmpty { "0" }.toLong()
    return if (sign == "-") -cents else cents
}

/** "1,50 €", "-3,20 €". */
internal fun formatEuroAdmin(cents: Cents): String = formatEuro(cents)

/** Plain number for input fields, without thousands separator (parseEuroToCents reads it back), e.g. "-3,20". */
internal fun centsToInput(cents: Cents): String {
    val abs = abs(cents)
    val sign = if (cents < 0) "-" else ""
    return "$sign${abs / 100},${(abs % 100).toString().padStart(2, '0')}"
}

internal fun AdminError.message(): String = when (this) {
    AdminError.BLANK_NAME -> "Bitte einen Namen eingeben"
    AdminError.INVALID_PIN_FORMAT -> "Die PIN hat das falsche Format"
    AdminError.PIN_TAKEN -> "Diese PIN ist bereits vergeben. Bitte eine andere PIN wählen."
    AdminError.USER_NOT_FOUND -> "Nutzer nicht gefunden"
    AdminError.PRODUCT_NOT_FOUND -> "Produkt nicht gefunden"
    AdminError.INVALID_PRICE -> "Der Preis muss größer als 0 sein"
    AdminError.INVALID_MIN_BALANCE -> "Die Minusgrenze muss 0 oder negativ sein"
    AdminError.NO_FREE_PIN -> "Keine freie PIN mehr verfügbar"
}

internal fun TransactionType.label(): String = when (this) {
    TransactionType.COFFEE -> "Kaffee"
    TransactionType.CREDIT -> "Gutschrift"
    TransactionType.CORRECTION -> "Korrektur"
    TransactionType.STORNO -> "Storno"
    TransactionType.CARRY_OVER -> "Übertrag"
}

internal fun isValidPaypalUrl(url: String): Boolean {
    val u = url.trim()
    return u.isEmpty() || ((u.startsWith("https://paypal.me/") || u.startsWith("https://www.paypal.me/")) &&
        u.substringAfter("paypal.me/").isNotBlank())
}
