package coffee.tracker.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Brand colours. */
object Brand {
    val Primary = Color(0xFF003963)   // dark blue
    val Secondary = Color(0xFFCC1D56) // raspberry
    val Background = Color(0xFF2B2B2B) // dark grey
    val Surface = Color(0xFF353535)
    val SurfaceHigh = Color(0xFF424242)
    val OnDark = Color(0xFFEDEDED)
    val OnDarkMuted = Color(0xFFB8B8B8)
    /** Light tint of [Primary] for text, outlines and focus on the dark background, where #003963 is unreadable. */
    val PrimaryOnDark = Color(0xFF7FB2DE)
}

private val CoffeeColors = darkColorScheme(
    primary = Brand.Primary,
    onPrimary = Color.White,
    primaryContainer = Brand.Primary,
    onPrimaryContainer = Color.White,
    inversePrimary = Brand.PrimaryOnDark,
    secondary = Brand.Secondary,
    onSecondary = Color.White,
    secondaryContainer = Brand.Secondary,
    onSecondaryContainer = Color.White,
    tertiary = Brand.PrimaryOnDark,
    onTertiary = Color(0xFF00213B),
    background = Brand.Background,
    onBackground = Brand.OnDark,
    surface = Brand.Background,
    onSurface = Brand.OnDark,
    surfaceVariant = Brand.SurfaceHigh,
    onSurfaceVariant = Brand.OnDarkMuted,
    surfaceContainerLowest = Color(0xFF242424),
    surfaceContainerLow = Brand.Surface,
    surfaceContainer = Brand.Surface,
    surfaceContainerHigh = Brand.SurfaceHigh,
    surfaceContainerHighest = Color(0xFF4A4A4A),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFF555555),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0A0A),
)

/**
 * App theme: dark grey background, primary #003963 for filled buttons and selected states,
 * secondary #CC1D56 for accents (PIN dots, booking confirmation). Text on the background uses
 * onBackground; text-coloured accents use [Brand.PrimaryOnDark] (tertiary), never primary.
 */
@Composable
fun CoffeeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = CoffeeColors, content = content)
}
