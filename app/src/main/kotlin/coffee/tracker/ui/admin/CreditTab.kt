package coffee.tracker.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coffee.tracker.AppContainer
import coffee.tracker.core.admin.UserBalance
import coffee.tracker.core.booking.AdjustmentResult
import coffee.tracker.core.model.Transaction
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private sealed interface CreditDialog {
    data class Credit(val user: UserBalance) : CreditDialog
    data class Correction(val user: UserBalance) : CreditDialog
    data class Statement(val user: UserBalance) : CreditDialog
}

private const val COMMENT_PLACEHOLDER = "z. B. 10 € per PayPal oder Milch gekauft"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreditTab(container: AppContainer) {
    var reload by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<UserBalance>>(emptyList()) }
    var dialog by remember { mutableStateOf<CreditDialog?>(null) }

    LaunchedEffect(reload) { rows = container.adminService.balances() }

    AdminPage(scroll = false) {
        Text("Guthaben", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Summe aller Guthaben: ${formatEuroAdmin(rows.sumOf { it.balanceCents })}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows, key = { it.user.id }) { row ->
                AdminCard {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                row.user.name + if (row.user.active) "" else " (inaktiv)",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                            )
                            Text(formatEuroAdmin(row.balanceCents), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TonalButton("Gutschrift", { dialog = CreditDialog.Credit(row) })
                            TonalButton("Korrektur", { dialog = CreditDialog.Correction(row) })
                            TonalButton("Kontoauszug", { dialog = CreditDialog.Statement(row) })
                        }
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        null -> Unit
        is CreditDialog.Credit -> AdjustDialog(
            title = "Gutschrift: ${d.user.user.name}", signed = false, onDismiss = { dialog = null },
            submit = { cents, comment -> container.bookingService.credit(d.user.user.id, cents, comment) },
            onBooked = { dialog = null; reload++ },
        )
        is CreditDialog.Correction -> AdjustDialog(
            title = "Korrektur: ${d.user.user.name}", signed = true, onDismiss = { dialog = null },
            submit = { cents, comment -> container.bookingService.correction(d.user.user.id, cents, comment) },
            onBooked = { dialog = null; reload++ },
        )
        is CreditDialog.Statement -> StatementDialog(container, d.user) { dialog = null }
    }
}

@Composable
private fun AdjustDialog(
    title: String,
    signed: Boolean,
    onDismiss: () -> Unit,
    submit: suspend (Long, String) -> AdjustmentResult,
    onBooked: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var amountText by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val cents = parseEuroToCents(amountText)
    val amountOk = cents != null && if (signed) cents != 0L else cents > 0
    AdminDialog(
        title = title, onDismiss = onDismiss, confirmText = "Buchen",
        confirmEnabled = amountOk && comment.isNotBlank() && !busy, error = error,
        onConfirm = {
            if (cents != null) {
                busy = true
                scope.launch {
                    when (submit(cents, comment)) {
                        is AdjustmentResult.Booked -> onBooked()
                        AdjustmentResult.UserNotFound -> error = "Nutzer nicht gefunden"
                        AdjustmentResult.InvalidAmount -> error = "Ungültiger Betrag"
                        AdjustmentResult.CommentRequired -> error = "Ein Kommentar ist Pflicht"
                    }
                    busy = false
                }
            }
        },
    ) {
        AdminTextField(
            amountText, { amountText = it },
            if (signed) "Betrag in € (+ oder -)" else "Betrag in € (größer als 0)",
            keyboardType = if (signed) KeyboardType.Text else KeyboardType.Decimal,
        )
        AdminTextField(
            comment, { comment = it }, "Kommentar (Pflicht)", placeholder = COMMENT_PLACEHOLDER,
            singleLine = false, minLines = 2,
        )
    }
}

@Composable
private fun StatementDialog(container: AppContainer, user: UserBalance, onDismiss: () -> Unit) {
    var txs by remember { mutableStateOf<List<Transaction>?>(null) }
    var productNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val format = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(container.zone) }

    LaunchedEffect(user.user.id) {
        productNames = container.repository.products().associate { it.id to it.name }
        txs = container.repository.transactionsForUser(user.user.id).sortedByDescending { it.timestamp }
    }

    AdminDialog(
        title = "Kontoauszug: ${user.user.name}", onDismiss = onDismiss, confirmText = "Schließen", onConfirm = onDismiss,
    ) {
        val list = txs
        when {
            list == null -> Text("Lade ...")
            list.isEmpty() -> Text("Keine Buchungen")
            else -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                list.forEach { t ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(format.format(t.timestamp), modifier = Modifier.weight(1f))
                            Text(formatEuroAdmin(t.amountCents), fontWeight = FontWeight.Bold)
                        }
                        val what = listOfNotNull(t.type.label(), t.productId?.let { productNames[it] }).joinToString(" · ")
                        Text(what, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        t.comment?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
