package coffee.tracker.kiosk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coffee.tracker.AppContainer
import coffee.tracker.core.auth.AdminLoginResult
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

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large, tonalElevation = 6.dp) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Kiosk-Modus verlassen", style = MaterialTheme.typography.titleLarge)
                Text("Admin-PIN (6 Stellen) eingeben")
                Text(
                    "●".repeat(pin.length) + "○".repeat(6 - pin.length),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(error ?: " ", color = MaterialTheme.colorScheme.error)
                listOf("123", "456", "789").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { c -> KeyButton(c.toString()) { digit(c) } }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.size(width = 72.dp, height = 56.dp))
                    KeyButton("0") { digit('0') }
                    OutlinedButton(
                        onClick = { if (!busy) { pin = pin.dropLast(1); error = null } },
                        modifier = Modifier.size(width = 72.dp, height = 56.dp),
                    ) { Text("⌫") }
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        }
    }
}

@Composable
private fun KeyButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.size(width = 72.dp, height = 56.dp)) { Text(label) }
}
