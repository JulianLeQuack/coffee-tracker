package coffee.tracker.ui.user

/** Formats whole cents as German euro text: 420 -> "4,20 €", -1000 -> "-10,00 €". */
fun formatEuro(cents: Long): String {
    val negative = cents < 0
    // Work on the unsigned magnitude so Long.MIN_VALUE does not overflow.
    val magnitude = if (negative) -(cents + 1) + 1 else cents
    val euros = magnitude / 100
    val rest = (magnitude % 100).toString().padStart(2, '0')
    val grouped = euros.toString().reversed().chunked(3).joinToString(".").reversed()
    return (if (negative) "-" else "") + grouped + "," + rest + " €"
}
