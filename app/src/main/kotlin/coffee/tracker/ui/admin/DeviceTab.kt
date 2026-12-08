package coffee.tracker.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coffee.tracker.kiosk.LocalKiosk

/** Kiosk status and removal of the device-owner rights (needed before the app can be uninstalled). */
@Composable
internal fun DeviceTab() {
    val kiosk = LocalKiosk.current
    var confirm by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val isOwner = kiosk?.isDeviceOwner == true

    Column(Modifier.widthIn(max = 700.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Kiosk-Modus", style = MaterialTheme.typography.titleLarge)
        Text(
            if (isOwner) "Die App ist als Device Owner eingerichtet und sperrt das Tablet."
            else "Die App ist nicht als Device Owner eingerichtet. Der Kiosk-Modus ist aus (siehe docs/SETUP.md).",
        )
        Text("Kiosk verlassen: Lauter und Leiser 3 Sekunden gleichzeitig halten, dann Admin-PIN eingeben.")
        if (isOwner) {
            BigButton("Device Owner entfernen", { confirm = true })
        }
        message?.let { Text(it) }
    }

    if (confirm) {
        AdminDialog(
            title = "Device Owner entfernen?",
            onDismiss = { confirm = false },
            confirmText = "Entfernen",
            onConfirm = {
                kiosk?.releaseDeviceOwner()
                confirm = false
                message = "Device Owner entfernt. Die App lässt sich jetzt normal deinstallieren."
            },
        ) {
            Text("Der Kiosk-Modus wird beendet und das Tablet ist nicht mehr gesperrt. Zum erneuten Einrichten muss das Tablet zurückgesetzt werden.")
        }
    }
}
