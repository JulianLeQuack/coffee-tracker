package coffee.tracker.ui.user

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import coffee.tracker.AppContainer
import coffee.tracker.core.model.User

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
        Row(modifier = Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            // Left: PIN entry
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (admin) {
                        OutlinedButton(onClick = onUserMode, modifier = Modifier.height(56.dp)) { Text("Abbrechen") }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                }
                Text(
                    text = if (admin) "Admin-PIN" else "PIN eingeben",
                    style = MaterialTheme.typography.headlineLarge,
                )
                Spacer(Modifier.height(16.dp))
                PinDots(
                    total = state.mode.length,
                    filled = state.entered,
                    error = state.message != null,
                    modifier = Modifier.graphicsLayer { translationX = shakeOffset.value },
                )
                Box(modifier = Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                    state.message?.let { msg ->
                        val text = if (state.locked) "$msg (${state.lockedSeconds} s)" else msg
                        Text(
                            text,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Keypad(enabled = !state.locked, onDigit = onDigit, onDelete = onDelete)
            }

            // Right: top-up QR
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                if (!admin) {
                    TextButton(
                        onClick = onAdminMode,
                        modifier = Modifier.align(Alignment.TopEnd).size(64.dp),
                    ) { Text("🔒", fontSize = 28.sp) }
                }
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (state.paypalUrl.isBlank()) {
                        Text(
                            "PayPal-Link im Admin-Modus hinterlegen",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        QrCodeImage(
                            content = state.paypalUrl,
                            modifier = Modifier.fillMaxWidth(0.8f).aspectRatio(1f),
                        )
                        Text(
                            "Guthaben aufladen: QR-Code scannen, Verwendungszweck: dein Name",
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PinDots(total: Int, filled: Int, error: Boolean, modifier: Modifier = Modifier) {
    val on = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.outlineVariant
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        repeat(total) { i ->
            Box(Modifier.size(28.dp).clip(CircleShape).background(if (i < filled) on else off))
        }
    }
}

@Composable
internal fun Keypad(enabled: Boolean, onDigit: (Char) -> Unit, onDelete: () -> Unit) {
    val rows = listOf("123", "456", "789")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { c -> KeyButton(c.toString(), enabled) { onDigit(c) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Spacer(Modifier.size(88.dp))
            KeyButton("0", enabled) { onDigit('0') }
            KeyButton("⌫", enabled, onClick = onDelete)
        }
    }
}

@Composable
private fun KeyButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.size(88.dp)) {
        Text(label, fontSize = 32.sp)
    }
}
