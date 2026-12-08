package coffee.tracker.kiosk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coffee.tracker.AppContainer
import coffee.tracker.core.auth.AdminLoginResult
import coffee.tracker.ui.common.PinDotRow
import coffee.tracker.ui.common.PinKeypad
import coffee.tracker.ui.common.kioskTextButtonColors
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/** Asks for the 6-digit admin PIN; calls [onExit] on success. Respects the PIN lockout. */
@Composable
fun ExitKioskDialog(container: AppContainer, onExit: () -> Unit, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun submit(entered: String) {
        busy = true
        scope.launch {
            when (val result = container.authenticator.loginAdmin(entered)) {
                AdminLoginResult.Success -> onExit()
                AdminLoginResult.WrongPin -> error = "Falsche PIN"
                AdminLoginResult.InvalidFormat -> error = "Bitte 6 Ziffern eingeben"
                is AdminLoginResult.Locked -> {
                    val time = DateTimeFormatter.ofPattern("HH:mm:ss")
                        .format(result.until.atZone(ZoneId.systemDefault()))
                    error = "Zu viele Versuche. Gesperrt bis $time Uhr"
                }
            }
            pin = ""
            busy = false
        }
    }

    fun digit(d: Char) {
        if (busy || pin.length >= 6) return
        error = null
        pin += d
        if (pin.length == 6) submit(pin)
    }

    val config = LocalConfiguration.current
    val screenW = config.screenWidthDp.dp
    val screenH = config.screenHeightDp.dp
    // Short windows (phones in landscape): header on the left, keypad on the right.
    val sideBySide = screenH < 480.dp && screenW > screenH
    val dialogW = if (sideBySide) min(screenW * 0.92f, 640.dp) else min(screenW * 0.92f, 420.dp)
    val padding = if (sideBySide) 16.dp else 24.dp
    val maxKeypadH = (screenH - 32.dp - padding * 2)

    val header: @Composable (Modifier) -> Unit = { m ->
        Column(
            modifier = m,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (sideBySide) 6.dp else 10.dp),
        ) {
            Text("Kiosk-Modus verlassen", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text("Admin-PIN (6 Stellen) eingeben", style = MaterialTheme.typography.bodyMedium)
            PinDotRow(total = 6, filled = pin.length, dotSize = 20.dp)
            Text(
                error ?: " ",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.heightIn(min = 40.dp),
            )
        }
    }
    val keypad: @Composable (Modifier) -> Unit = { m ->
        PinKeypad(
            enabled = !busy,
            onDigit = ::digit,
            onDelete = { if (!busy) { pin = pin.dropLast(1); error = null } },
            modifier = m,
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
            modifier = Modifier.width(dialogW),
        ) {
            if (sideBySide) {
                Row(
                    Modifier.padding(padding),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        header(Modifier.fillMaxWidth())
                        TextButton(onClick = onDismiss, colors = kioskTextButtonColors()) { Text("Abbrechen") }
                    }
                    keypad(Modifier.weight(1f).height(maxKeypadH.coerceIn(200.dp, 420.dp)))
                }
            } else {
                // Header ~170dp + cancel ~48dp are reserved; the keypad gets the rest (max 4 rows of 96dp).
                val keypadH = (screenH - 32.dp - padding * 2 - 230.dp).coerceIn(200.dp, 430.dp)
                Column(
                    Modifier.padding(padding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    header(Modifier.fillMaxWidth())
                    keypad(Modifier.fillMaxWidth().height(keypadH))
                    TextButton(onClick = onDismiss, colors = kioskTextButtonColors()) { Text("Abbrechen") }
                }
            }
        }
        }
    }
}
