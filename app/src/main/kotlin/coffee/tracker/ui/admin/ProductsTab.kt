package coffee.tracker.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import coffee.tracker.core.model.Product
import kotlinx.coroutines.launch

/** Edit dialog state; [product] null means a new product. */
private data class ProductEdit(val product: Product?)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProductsTab(container: AppContainer) {
    val admin = container.adminService
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var products by remember { mutableStateOf<List<Product>>(emptyList()) }
    var edit by remember { mutableStateOf<ProductEdit?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reload) { products = container.repository.products().sortedBy { it.sortOrder } }

    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target !in products.indices) return
        val reordered = products.toMutableList().apply { add(target, removeAt(index)) }
        scope.launch {
            // renumber everything so equal sort orders can never block a move
            reordered.forEachIndexed { i, p -> admin.upsertProduct(p.id, p.name, p.priceCents, p.active, i) }
            reload++
        }
    }

    AdminPage(scroll = false) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Produkte", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            BigButton("Neues Produkt", { edit = ProductEdit(null) })
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(products, key = { _, p -> p.id }) { index, p ->
                AdminCard {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                p.name, style = MaterialTheme.typography.titleLarge,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                            )
                            Text(formatEuroAdmin(p.priceCents), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (p.active) "aktiv" else "inaktiv")
                                Switch(
                                    checked = p.active, colors = adminSwitchColors(),
                                    onCheckedChange = { on ->
                                        scope.launch {
                                            when (val r = admin.upsertProduct(p.id, p.name, p.priceCents, on)) {
                                                is AdminResult.Ok -> { message = null; reload++ }
                                                is AdminResult.Error -> message = r.error.message()
                                            }
                                        }
                                    },
                                )
                            }
                            TonalButton("Hoch", { move(index, -1) }, enabled = index > 0)
                            TonalButton("Runter", { move(index, +1) }, enabled = index < products.lastIndex)
                            TonalButton("Bearbeiten", { edit = ProductEdit(p) })
                        }
                    }
                }
            }
        }
    }

    edit?.let { e ->
        var name by remember { mutableStateOf(e.product?.name ?: "") }
        var price by remember { mutableStateOf(e.product?.let { centsToInput(it.priceCents) } ?: "") }
        var error by remember { mutableStateOf<String?>(null) }
        val cents = parseEuroToCents(price)
        AdminDialog(
            title = if (e.product == null) "Neues Produkt" else "Produkt bearbeiten",
            onDismiss = { edit = null }, confirmText = "Speichern",
            confirmEnabled = name.isNotBlank() && cents != null && cents > 0, error = error,
            onConfirm = {
                if (cents != null) scope.launch {
                    val r = admin.upsertProduct(e.product?.id, name, cents, e.product?.active ?: true)
                    when (r) {
                        is AdminResult.Ok -> { edit = null; reload++ }
                        is AdminResult.Error -> error = r.error.message()
                    }
                }
            },
        ) {
            AdminTextField(name, { name = it }, "Name")
            AdminTextField(price, { price = it }, "Preis in € (z. B. 0,50)", keyboardType = KeyboardType.Decimal)
        }
    }
}
