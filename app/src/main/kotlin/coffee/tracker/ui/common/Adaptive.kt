package coffee.tracker.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp

/** Coarse size class of the space a screen gets. */
enum class LayoutClass { COMPACT, MEDIUM, EXPANDED }

/** COMPACT: phones (width < 600dp) and any short window (height < 480dp, i.e. phones in landscape). */
fun layoutClassFor(maxWidth: Dp, maxHeight: Dp): LayoutClass = when {
    maxWidth < 600.dp || maxHeight < 480.dp -> LayoutClass.COMPACT
    maxWidth >= 900.dp && maxHeight >= 600.dp -> LayoutClass.EXPANDED
    else -> LayoutClass.MEDIUM
}

val LayoutClass.isCompact: Boolean get() = this == LayoutClass.COMPACT

/** Fills its parent and hands the content the [LayoutClass] of the available space. */
@Composable
fun AdaptiveLayout(
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxWithConstraintsScope.(LayoutClass) -> Unit,
) {
    BoxWithConstraints(modifier = modifier, contentAlignment = contentAlignment) {
        content(this, layoutClassFor(maxWidth, maxHeight))
    }
}

/** Outlined-button colours that stay readable on the dark background (default would use primary). */
@Composable
fun kioskOutlinedButtonColors(): ButtonColors =
    ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onBackground)

/** Text-button colours: light blue tint (tertiary) instead of primary, which is unreadable on dark. */
@Composable
fun kioskTextButtonColors(): ButtonColors =
    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)

/** Row of PIN dots: filled ones in secondary (error colour on error), empty ones muted. */
@Composable
fun PinDotRow(
    total: Int,
    filled: Int,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    dotSize: Dp = 28.dp,
) {
    val on = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
    val off = MaterialTheme.colorScheme.outlineVariant
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(dotSize * 0.7f)) {
        repeat(total) { i ->
            Box(Modifier.size(dotSize).clip(CircleShape).background(if (i < filled) on else off))
        }
    }
}

/**
 * Digit keypad (1-9, 0, backspace) that sizes its keys to the space it is given:
 * key = min(width / 3, height / 4) minus spacing, clamped to 44..120dp. Give it a bounded
 * size (e.g. `Modifier.weight(1f).fillMaxWidth()` or an explicit height); it centres itself.
 */
@Composable
fun PinKeypad(
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val gap = if (maxWidth < 300.dp || maxHeight < 300.dp) 8.dp else 12.dp
        val byWidth = (maxWidth - gap * 2) / 3
        val byHeight = (maxHeight - gap * 3) / 4 // Infinity stays Infinity when height is unbounded
        val key = min(byWidth, byHeight).coerceIn(44.dp, 120.dp)
        val fontSize = (key.value * 0.38f).sp

        Column(verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally) {
            listOf("123", "456", "789").forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { c -> KeypadKey(c.toString(), key, fontSize, enabled) { onDigit(c) } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                Spacer(Modifier.size(key))
                KeypadKey("0", key, fontSize, enabled) { onDigit('0') }
                KeypadKey("⌫", key, fontSize, enabled, secondary = true, onClick = onDelete)
            }
        }
    }
}

@Composable
private fun KeypadKey(
    label: String,
    size: Dp,
    fontSize: androidx.compose.ui.unit.TextUnit,
    enabled: Boolean,
    secondary: Boolean = false,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(size),
        contentPadding = PaddingValues(0.dp),
        colors = if (secondary) {
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        } else {
            ButtonDefaults.buttonColors()
        },
    ) {
        Text(label, fontSize = fontSize)
    }
}
