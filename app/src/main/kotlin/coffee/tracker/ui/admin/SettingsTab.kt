package coffee.tracker.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coffee.tracker.AppContainer
import coffee.tracker.core.admin.AdminResult
import coffee.tracker.ui.user.formatEuro
import coffee.tracker.work.ExportScheduler
import coffee.tracker.work.ScheduleReason
import java.time.LocalTime
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsTab(container: AppContainer) {
    val admin = container.adminService
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf(false) }
    var paypal by remember { mutableStateOf("") }
    var minText by remember { mutableStateOf("") }
    var exportTime by remember { mutableStateOf(LocalTime.of(23, 30)) }
    var paypalMsg by remember { mutableStateOf<String?>(null) }
    var minMsg by remember { mutableStateOf<String?>(null) }
    var pinMsg by remember { mutableStateOf<String?>(null) }
    var timeMsg by remember { mutableStateOf<String?>(null) }
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var showTimePicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val s = container.repository.settings()
        paypal = s.paypalMeUrl
        minText = centsToInput(s.defaultMinBalanceCents)
        exportTime = s.exportTime
        loaded = true
    }
    if (!loaded) return

    AdminPage {
        Text("Einstellungen", style = MaterialTheme.typography.headlineMedium)

        Section("PayPal.me-Link")
        AdminTextField(paypal, { paypal = it; paypalMsg = null }, "Link", placeholder = "https://paypal.me/name")
        val paypalValid = isValidPaypalUrl(paypal)
        if (!paypalValid) Text("Der Link muss mit https://paypal.me/ oder https://www.paypal.me/ beginnen", color = MaterialTheme.colorScheme.error)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("Speichern", {
                scope.launch {
                    paypalMsg = when (val r = admin.setPaypalMeUrl(paypal)) {
                        is AdminResult.Ok -> "Gespeichert"
                        is AdminResult.Error -> r.error.message()
                    }
                }
            }, enabled = paypalValid)
            paypalMsg?.let { Text(it, modifier = Modifier.weight(1f)) }
        }
        HorizontalDivider()

        Section("Minusgrenze (Standard für neue Nutzer)")
        AdminTextField(minText, { minText = it; minMsg = null }, "Minusgrenze in € (0 oder negativ, z. B. -10)")
        val minCents = parseEuroToCents(minText)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("Speichern", {
                if (minCents != null) scope.launch {
                    minMsg = when (val r = admin.setDefaultMinBalance(minCents)) {
                        is AdminResult.Ok -> "Gespeichert"
                        is AdminResult.Error -> r.error.message()
                    }
                }
            }, enabled = minCents != null && minCents <= 0)
        }
        // Own line: the label is long and must not be clipped on phones.
        Row {
            TonalButton("Für alle Nutzer übernehmen", {
                if (minCents != null) scope.launch {
                    minMsg = when (val r = admin.setMinBalanceForAll(minCents)) {
                        is AdminResult.Ok -> "Minusgrenze für ${r.value} Nutzer auf ${formatEuro(minCents)} gesetzt"
                        is AdminResult.Error -> r.error.message()
                    }
                }
            }, enabled = minCents != null && minCents <= 0)
        }
        minMsg?.let { Text(it) }
        HorizontalDivider()

        Section("Admin-PIN ändern")
        PinField(pin1, { pin1 = it; pinMsg = null }, "Neue 6-stellige PIN", 6)
        PinField(pin2, { pin2 = it; pinMsg = null }, "PIN wiederholen", 6)
        if (pin2.isNotEmpty() && pin1 != pin2) Text("Die PINs stimmen nicht überein", color = MaterialTheme.colorScheme.error)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("PIN ändern", {
                scope.launch {
                    when (val r = admin.setAdminPin(pin1)) {
                        is AdminResult.Ok -> { pin1 = ""; pin2 = ""; pinMsg = "Admin-PIN geändert" }
                        is AdminResult.Error -> pinMsg = r.error.message()
                    }
                }
            }, enabled = pin1.length == 6 && pin1 == pin2)
            pinMsg?.let { Text(it, modifier = Modifier.weight(1f)) }
        }
        HorizontalDivider()

        Section("Uhrzeit des täglichen Exports")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("%02d:%02d Uhr".format(exportTime.hour, exportTime.minute), style = MaterialTheme.typography.titleLarge)
            TonalButton("Ändern", { showTimePicker = true })
            timeMsg?.let { Text(it, modifier = Modifier.weight(1f)) }
        }
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(exportTime.hour, exportTime.minute, is24Hour = true)
        AdminDialog(
            title = "Export-Uhrzeit", onDismiss = { showTimePicker = false }, confirmText = "Speichern",
            onConfirm = {
                val time = LocalTime.of(state.hour, state.minute)
                scope.launch {
                    when (val r = admin.setExportTime(time)) {
                        is AdminResult.Ok -> {
                            exportTime = time
                            ExportScheduler.schedule(context, time, ScheduleReason.CHANGED)
                            timeMsg = "Gespeichert"
                        }
                        is AdminResult.Error -> timeMsg = r.error.message()
                    }
                    showTimePicker = false
                }
            },
        ) { TimePicker(state = state) }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth())
}
