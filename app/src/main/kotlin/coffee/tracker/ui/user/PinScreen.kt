package coffee.tracker.ui.user

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import coffee.tracker.AppContainer
import coffee.tracker.core.model.User
import coffee.tracker.ui.common.AdaptiveLayout
import coffee.tracker.ui.common.LayoutClass
import coffee.tracker.ui.common.PinDotRow
import coffee.tracker.ui.common.PinKeypad
import coffee.tracker.ui.common.isCompact
import coffee.tracker.ui.common.kioskOutlinedButtonColors
import coffee.tracker.ui.common.kioskTextButtonColors
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost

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
    var showQr by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AdaptiveLayout(Modifier.fillMaxSize()) { layout ->
            val compact = layout.isCompact
            val pad = if (compact) 20.dp else 32.dp
            val landscape = maxWidth > maxHeight
            val title = if (admin) "Admin-PIN" else "PIN eingeben"
            val titleStyle = when (layout) {
                LayoutClass.COMPACT -> MaterialTheme.typography.headlineSmall
                LayoutClass.MEDIUM -> MaterialTheme.typography.headlineMedium
                LayoutClass.EXPANDED -> MaterialTheme.typography.headlineLarge
            }
            val dotSize = if (compact) 18.dp else 28.dp

            @Composable
            fun Header(modifier: Modifier = Modifier) {
                Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, style = titleStyle)
                    Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
                    PinDotRow(
                        total = state.mode.length,
                        filled = state.entered,
                        error = state.message != null,
                        dotSize = dotSize,
                        modifier = Modifier.graphicsLayer { translationX = shakeOffset.value },
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth().height(if (compact) 36.dp else 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        state.message?.let { msg ->
                            val text = if (state.locked) "$msg (${state.lockedSeconds} s)" else msg
                            Text(
                                text,
                                color = MaterialTheme.colorScheme.error,
                                style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }

            @Composable
            fun LockButton(modifier: Modifier = Modifier) {
                val size = if (compact) 48.dp else 64.dp
                TextButton(
                    onClick = onAdminMode,
                    modifier = modifier.size(size),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                ) { Text("🔒", fontSize = if (compact) 22.sp else 28.sp) }
            }

            @Composable
            fun CancelButton(modifier: Modifier = Modifier) {
                OutlinedButton(
                    onClick = onUserMode,
                    colors = kioskOutlinedButtonColors(),
                    modifier = modifier.height(if (compact) 44.dp else 56.dp),
                ) { Text("Abbrechen") }
            }

            if (landscape) {
                // Keypad left, QR right (phones in landscape get the compact variants).
                Row(
                    modifier = Modifier.fillMaxSize().padding(pad),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 32.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Header()
                        PinKeypad(
                            enabled = !state.locked,
                            onDigit = onDigit,
                            onDelete = onDelete,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        val captionReserve = if (compact) 56.dp else 100.dp
                        val qrSize = min(maxWidth * 0.8f, maxHeight - captionReserve).coerceAtLeast(0.dp)
                        QrPane(
                            paypalUrl = state.paypalUrl,
                            qrSize = qrSize,
                            compact = compact,
                            modifier = Modifier.align(Alignment.Center),
                        )
                        if (admin) {
                            CancelButton(Modifier.align(Alignment.TopEnd))
                        } else {
                            LockButton(Modifier.align(Alignment.TopEnd))
                        }
                    }
                }
            } else {
                // Portrait: title + dots, keypad, small QR below (or a toggle when it is too short).
                val qrSize = (maxHeight - 540.dp).coerceAtMost(if (compact) 160.dp else 300.dp)
                val qrFits = qrSize >= 96.dp
                Column(
                    modifier = Modifier.fillMaxSize().padding(pad),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(modifier = Modifier.fillMaxWidth().height(if (compact) 48.dp else 64.dp)) {
                        if (admin) CancelButton(Modifier.align(Alignment.CenterStart))
                        else LockButton(Modifier.align(Alignment.CenterEnd))
                    }
                    Header()
                    if (showQr && !qrFits) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            BoxWithConstraints {
                                QrPane(
                                    paypalUrl = state.paypalUrl,
                                    qrSize = min(maxWidth, 260.dp).coerceAtMost(maxHeight - 56.dp).coerceAtLeast(0.dp),
                                    compact = true,
                                )
                            }
                        }
                        TextButton(onClick = { showQr = false }, colors = kioskTextButtonColors()) { Text("Zurück zur PIN") }
                    } else {
                        PinKeypad(
                            enabled = !state.locked,
                            onDigit = onDigit,
                            onDelete = onDelete,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                        if (qrFits) {
                            Spacer(Modifier.height(8.dp))
                            QrPane(paypalUrl = state.paypalUrl, qrSize = qrSize, compact = true)
                        } else {
                            TextButton(onClick = { showQr = true }, colors = kioskTextButtonColors()) { Text("QR-Code anzeigen") }
                        }
                    }
                }
            }
        }
    }
}

/** PayPal top-up QR with caption (or the hint that no link is configured). */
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
            QrCodeImage(content = paypalUrl, modifier = Modifier.size(qrSize))
            Text(
                "Guthaben aufladen: QR-Code scannen, Verwendungszweck: dein Name",
                style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}
