package coffee.tracker.ui.user

import coffee.tracker.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import coffee.tracker.AppContainer
import coffee.tracker.core.model.User
import coffee.tracker.ui.common.AdaptiveLayout
import coffee.tracker.ui.common.PinDotRow
import coffee.tracker.ui.common.PinKeypad
import coffee.tracker.ui.common.isCompact
import coffee.tracker.ui.common.kioskOutlinedButtonColors
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.coerceAtLeast

@Composable
fun PinScreen(container: AppContainer, onUser: (User) -> Unit, onAdmin: () -> Unit) {
    val scope = rememberCoroutineScope()
    val vm = remember(container) {
        PinViewModel(container.authenticator, container.repository, container.clock, scope)
    }
    val state by vm.state.collectAsState()
    val currentOnUser by rememberUpdatedState(onUser)
    val currentOnAdmin by rememberUpdatedState(onAdmin)

    LaunchedEffect(vm) {
        vm.events.collect { event ->
            when (event) {
                is PinEvent.UserLoggedIn -> currentOnUser(event.user)
                PinEvent.AdminLoggedIn -> currentOnAdmin()
            }
        }
    }

    PinContent(
        state = state,
        onDigit = vm::onDigit,
        onDelete = vm::onDelete,
        onAdminMode = vm::switchToAdmin,
        onUserMode = vm::switchToUser,
    )
}

@Composable
internal fun PinContent(
    state: PinUiState,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onAdminMode: () -> Unit,
    onUserMode: () -> Unit,
) {
    val admin = state.mode == PinMode.ADMIN
    val shakePx = with(LocalDensity.current) { 24.dp.toPx() }
    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(state.shake) {
        if (state.shake > 0) {
            for (target in listOf(-shakePx, shakePx, -shakePx / 2, shakePx / 2, 0f)) {
                shakeOffset.animateTo(target, tween(50))
            }
        }
    }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AdaptiveLayout(Modifier.fillMaxSize()) { layout ->
            val compact = layout.isCompact
            val landscape = maxWidth > maxHeight

            // Exactly half the screen each: PIN left / top, QR right / bottom.
            @Composable
            fun CornerButton(modifier: Modifier) {
                if (admin) {
                    OutlinedButton(
                        onClick = onUserMode,
                        colors = kioskOutlinedButtonColors(),
                        modifier = modifier.padding(4.dp).height(if (compact) 40.dp else 56.dp),
                    ) { Text("Abbrechen") }
                } else {
                    val size = if (compact) 44.dp else 64.dp
                    TextButton(
                        onClick = onAdminMode,
                        modifier = modifier.padding(4.dp).size(size),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        // Admin access: lock pictogram in the secondary brand colour.
                        Icon(
                            painter = painterResource(R.drawable.ic_admin_lock),
                            contentDescription = "Admin-Zugang",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(if (compact) 32.dp else 44.dp),
                        )
                    }
                }
            }

            // PIN half; the admin lock (or "Abbrechen") sits in its top-left corner in both orientations.
            @Composable
            fun PinHalf(modifier: Modifier) {
                Box(modifier = modifier) {
                    PinPane(
                        state = state,
                        compact = compact,
                        shakeOffset = { shakeOffset.value },
                        onDigit = onDigit,
                        onDelete = onDelete,
                        modifier = Modifier.fillMaxSize(),
                    )
                    CornerButton(Modifier.align(Alignment.TopStart))
                }
            }

            @Composable
            fun QrHalf(modifier: Modifier) {
                BoxWithConstraints(modifier = modifier) {
                    val pad = if (compact) 12.dp else 24.dp
                    // Room for the "Guthaben aufladen:" heading above the QR code.
                    val captionReserve = if (compact) 40.dp else 64.dp
                    val qrSize = min(maxWidth - pad * 2, maxHeight - pad * 2 - captionReserve)
                        .coerceAtLeast(0.dp)
                    Box(
                        modifier = Modifier.fillMaxSize().padding(pad),
                        contentAlignment = Alignment.Center,
                    ) {
                        QrPane(paypalUrl = state.paypalUrl, qrSize = qrSize, compact = compact)
                    }
                }
            }

            if (landscape) {
                Row(modifier = Modifier.fillMaxSize()) {
                    PinHalf(Modifier.weight(1f).fillMaxHeight())
                    QrHalf(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    PinHalf(Modifier.weight(1f).fillMaxWidth())
                    QrHalf(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

/** Title, dots and message line in one of a few fixed sizes, picked by [headerFor]. */
private data class HeaderSpec(
    val titleStyle: @Composable () -> TextStyle,
    val titleHeight: Dp,
    val dotSize: Dp,
    val gap: Dp,
    val messageHeight: Dp,
    val messageStyle: @Composable () -> TextStyle,
    val messageLines: Int,
) {
    val total: Dp get() = titleHeight + gap + dotSize + messageHeight
}

private val HEADER_TIERS = listOf(
    HeaderSpec({ MaterialTheme.typography.headlineLarge }, 40.dp, 28.dp, 16.dp, 48.dp, { MaterialTheme.typography.titleMedium }, 2),
    HeaderSpec({ MaterialTheme.typography.headlineMedium }, 36.dp, 22.dp, 12.dp, 40.dp, { MaterialTheme.typography.titleMedium }, 2),
    HeaderSpec({ MaterialTheme.typography.headlineSmall }, 32.dp, 18.dp, 8.dp, 32.dp, { MaterialTheme.typography.bodyMedium }, 2),
    HeaderSpec({ MaterialTheme.typography.titleLarge }, 28.dp, 14.dp, 6.dp, 24.dp, { MaterialTheme.typography.bodyMedium }, 1),
    HeaderSpec({ MaterialTheme.typography.titleMedium }, 24.dp, 10.dp, 4.dp, 20.dp, { MaterialTheme.typography.bodySmall }, 1),
)

/** The largest header that fits into [budget]; the smallest one if none does. */
private fun headerFor(budget: Dp): HeaderSpec = HEADER_TIERS.firstOrNull { it.total <= budget } ?: HEADER_TIERS.last()

/**
 * PIN half of the screen. The keypad is the last thing to shrink: the header gets at most a
 * quarter of the height (and shrinks to fit), the keypad gets everything else.
 */
@Composable
private fun PinPane(
    state: PinUiState,
    compact: Boolean,
    shakeOffset: () -> Float,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pad = if (compact) 12.dp else 24.dp
    BoxWithConstraints(modifier = modifier.padding(pad)) {
        val header = headerFor(maxHeight * 0.25f)
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (state.mode == PinMode.ADMIN) "Admin-PIN" else "PIN eingeben",
                style = header.titleStyle(),
                maxLines = 1,
                modifier = Modifier.height(header.titleHeight),
            )
            Spacer(Modifier.height(header.gap))
            PinDotRow(
                total = state.mode.length,
                filled = state.entered,
                error = state.message != null,
                dotSize = header.dotSize,
                modifier = Modifier.graphicsLayer { translationX = shakeOffset() },
            )
            Box(
                modifier = Modifier.fillMaxWidth().height(header.messageHeight),
                contentAlignment = Alignment.Center,
            ) {
                state.message?.let { msg ->
                    val text = if (state.locked) "$msg (${state.lockedSeconds} s)" else msg
                    Text(
                        text,
                        color = MaterialTheme.colorScheme.error,
                        style = header.messageStyle(),
                        textAlign = TextAlign.Center,
                        maxLines = header.messageLines,
                    )
                }
            }
            PinKeypad(
                enabled = !state.locked,
                onDigit = onDigit,
                onDelete = onDelete,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }
}

/** PayPal top-up QR with its heading above (or the hint that no link is configured). */
@Composable
private fun QrPane(paypalUrl: String, qrSize: Dp, compact: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 16.dp),
    ) {
        if (paypalUrl.isBlank()) {
            Text(
                "PayPal-Link im Admin-Modus hinterlegen",
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
        } else {
            Text(
                "Guthaben aufladen:",
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            QrCodeImage(content = paypalUrl, modifier = Modifier.size(qrSize))
        }
    }
}
