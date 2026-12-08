package coffee.tracker.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coffee.tracker.AppContainer
import coffee.tracker.core.admin.AdminResult
import coffee.tracker.core.admin.UserBalance
import coffee.tracker.core.model.User
import kotlinx.coroutines.launch

private sealed interface UserDialog {
    data object Create : UserDialog
    data class Rename(val user: User) : UserDialog
    data class ResetPin(val user: User) : UserDialog
    data class Limit(val user: User) : UserDialog
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UsersTab(container: AppContainer) {
    val admin = container.adminService
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<UserBalance>>(emptyList()) }
    var dialog by remember { mutableStateOf<UserDialog?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reload) { rows = admin.balances() }

    val compact = LocalAdminCompact.current
    AdminPage(scroll = false) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Nutzer", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            BigButton("Neuen Nutzer anlegen", { dialog = UserDialog.Create })
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows, key = { it.user.id }) { row ->
                val user = row.user
                AdminCard {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (compact) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    user.name, style = MaterialTheme.typography.titleLarge,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(if (user.active) "aktiv" else "inaktiv", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("Guthaben: ${formatEuroAdmin(row.balanceCents)}")
                            Text("Minusgrenze: ${formatEuroAdmin(user.minBalanceCents)}")
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    user.name, style = MaterialTheme.typography.titleLarge,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(2f),
                                )
                                Text("Guthaben: ${formatEuroAdmin(row.balanceCents)}", modifier = Modifier.weight(2f))
                                Text("Minusgrenze: ${formatEuroAdmin(user.minBalanceCents)}", modifier = Modifier.weight(2f))
                                Text(if (user.active) "aktiv" else "inaktiv", modifier = Modifier.weight(1f))
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TonalButton("Umbenennen", { dialog = UserDialog.Rename(user) })
                            TonalButton("PIN zurücksetzen", { dialog = UserDialog.ResetPin(user) })
                            TonalButton("Minusgrenze", { dialog = UserDialog.Limit(user) })
                            TonalButton(if (user.active) "Deaktivieren" else "Aktivieren", {
                                scope.launch {
                                    when (val r = admin.setActive(user.id, !user.active)) {
                                        is AdminResult.Ok -> { message = null; reload++ }
                                        is AdminResult.Error -> message = r.error.message()
                                    }
                                }
                            })
                        }
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        null -> Unit
        UserDialog.Create -> {
            var name by remember { mutableStateOf("") }
            var pin by remember { mutableStateOf("") }
            var error by remember { mutableStateOf<String?>(null) }
            AdminDialog(
                title = "Neuen Nutzer anlegen", onDismiss = { dialog = null }, confirmText = "Anlegen",
                confirmEnabled = name.isNotBlank() && pin.length == 4, error = error,
                onConfirm = {
                    scope.launch {
                        when (val r = admin.createUser(name, pin)) {
                            is AdminResult.Ok -> { dialog = null; reload++ }
                            is AdminResult.Error -> error = r.error.message()
                        }
                    }
                },
            ) {
                AdminTextField(name, { name = it }, "Name")
                PinField(pin, { pin = it }, "4-stellige PIN", 4, onGenerate = {
                    scope.launch {
                        when (val r = admin.generateFreeUserPin()) {
                            is AdminResult.Ok -> { pin = r.value; error = null }
                            is AdminResult.Error -> error = r.error.message()
                        }
                    }
                })
            }
        }
        is UserDialog.Rename -> {
            var name by remember { mutableStateOf(d.user.name) }
            var error by remember { mutableStateOf<String?>(null) }
            AdminDialog(
                title = "Nutzer umbenennen", onDismiss = { dialog = null }, confirmText = "Speichern",
                confirmEnabled = name.isNotBlank(), error = error,
                onConfirm = {
                    scope.launch {
                        when (val r = admin.renameUser(d.user.id, name)) {
                            is AdminResult.Ok -> { dialog = null; reload++ }
                            is AdminResult.Error -> error = r.error.message()
                        }
                    }
                },
            ) { AdminTextField(name, { name = it }, "Name") }
        }
        is UserDialog.ResetPin -> {
            var pin by remember { mutableStateOf("") }
            var error by remember { mutableStateOf<String?>(null) }
            AdminDialog(
                title = "PIN zurücksetzen: ${d.user.name}", onDismiss = { dialog = null }, confirmText = "Speichern",
                confirmEnabled = pin.length == 4, error = error,
                onConfirm = {
                    scope.launch {
                        when (val r = admin.resetPin(d.user.id, pin)) {
                            is AdminResult.Ok -> { dialog = null; reload++ }
                            is AdminResult.Error -> error = r.error.message()
                        }
                    }
                },
            ) {
                PinField(pin, { pin = it }, "Neue 4-stellige PIN", 4, onGenerate = {
                    scope.launch {
                        when (val r = admin.generateFreeUserPin()) {
                            is AdminResult.Ok -> { pin = r.value; error = null }
                            is AdminResult.Error -> error = r.error.message()
                        }
                    }
                })
            }
        }
        is UserDialog.Limit -> {
            var text by remember { mutableStateOf(centsToInput(d.user.minBalanceCents)) }
            var error by remember { mutableStateOf<String?>(null) }
            val cents = parseEuroToCents(text)
            AdminDialog(
                title = "Minusgrenze: ${d.user.name}", onDismiss = { dialog = null }, confirmText = "Speichern",
                confirmEnabled = cents != null && cents <= 0, error = error,
                onConfirm = {
                    if (cents != null) scope.launch {
                        when (val r = admin.setMinBalance(d.user.id, cents)) {
                            is AdminResult.Ok -> { dialog = null; reload++ }
                            is AdminResult.Error -> error = r.error.message()
                        }
                    }
                },
            ) {
                AdminTextField(text, { text = it }, "Minusgrenze in € (0 oder negativ, z. B. -10)", keyboardType = KeyboardType.Text)
            }
        }
    }
}
