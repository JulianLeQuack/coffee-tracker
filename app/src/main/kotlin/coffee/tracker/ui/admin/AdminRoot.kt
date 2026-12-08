package coffee.tracker.ui.admin

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coffee.tracker.AppContainer
import kotlinx.coroutines.delay

private const val IDLE_TIMEOUT_MS = 3 * 60 * 1000L

private enum class AdminTab(val title: String) {
    USERS("Nutzer"), CREDIT("Guthaben"), PRODUCTS("Produkte"), SETTINGS("Einstellungen"), EXPORT("Export"), DEVICE("Gerät")
}

/** Admin mode: side navigation + content. Leaves via [onExit] or after 3 minutes without touch input. */
@Composable
fun AdminRoot(container: AppContainer, onExit: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(AdminTab.USERS) }
    var lastActivity by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    val ping = remember { { lastActivity = SystemClock.elapsedRealtime() } }
    val currentOnExit by rememberUpdatedState(onExit)

    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            if (SystemClock.elapsedRealtime() - lastActivity >= IDLE_TIMEOUT_MS) {
                currentOnExit()
                break
            }
        }
    }

    CompositionLocalProvider(LocalActivityPing provides ping) {
        Surface(Modifier.fillMaxSize().trackTouch()) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.width(200.dp).fillMaxHeight().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Admin", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(8.dp))
                    AdminTab.entries.forEach { t ->
                        val modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                        if (t == tab) {
                            Button(onClick = { tab = t }, modifier = modifier) { Text(t.title) }
                        } else {
                            FilledTonalButton(onClick = { tab = t }, modifier = modifier) { Text(t.title) }
                        }
                    }
                    Box(Modifier.weight(1f))
                    Button(
                        onClick = onExit,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    ) { Text("Admin beenden", style = MaterialTheme.typography.titleMedium) }
                }
                Box(Modifier.weight(1f).fillMaxHeight().padding(16.dp)) {
                    when (tab) {
                        AdminTab.USERS -> UsersTab(container)
                        AdminTab.CREDIT -> CreditTab(container)
                        AdminTab.PRODUCTS -> ProductsTab(container)
                        AdminTab.SETTINGS -> SettingsTab(container)
                        AdminTab.EXPORT -> ExportTab(container)
                        AdminTab.DEVICE -> DeviceTab()
                    }
                }
            }
        }
    }
}
