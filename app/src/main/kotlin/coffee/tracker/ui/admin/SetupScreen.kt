package coffee.tracker.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coffee.tracker.AppContainer
import coffee.tracker.core.admin.AdminResult
import coffee.tracker.ui.common.AdaptiveLayout
import coffee.tracker.ui.common.PinDotRow
import coffee.tracker.ui.common.PinKeypad
import coffee.tracker.ui.common.isCompact
import kotlinx.coroutines.launch

private const val ADMIN_PIN_LENGTH = 6

private val DEFAULT_PRODUCTS = listOf(
    "Cappuccino" to 50L,
    "Espresso" to 40L,
    "Kaffee" to 40L,
    "Cappuccino 2x" to 100L,
    "Espresso 2x" to 80L,
    "Kaffee 2x" to 80L,
)

/** Creates the six default products if the product table is empty. */
internal suspend fun seedDefaultProducts(container: AppContainer) {
    if (container.repository.products().isNotEmpty()) return
    DEFAULT_PRODUCTS.forEachIndexed { index, (name, price) ->
        container.adminService.upsertProduct(null, name, price, active = true, sortOrder = index)
    }
}

/** First start: choose the 6-digit admin PIN (twice), seed default products, then [onDone]. */
@Composable
fun SetupScreen(container: AppContainer, onDone: () -> Unit) {
    var first by remember { mutableStateOf("") }
    var current by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val confirming = first.isNotEmpty()

    fun submit(entered: String) {
        if (!confirming) {
            first = entered
            current = ""
            error = null
        } else if (entered != first) {
            first = ""
            current = ""
            error = "Die PINs stimmen nicht überein. Bitte noch einmal von vorn."
        } else {
            saving = true
            scope.launch {
                when (val r = container.adminService.setAdminPin(entered)) {
                    is AdminResult.Ok -> {
                        seedDefaultProducts(container)
                        onDone()
                    }
                    is AdminResult.Error -> {
                        error = r.error.message()
                        first = ""
                        current = ""
                        saving = false
                    }
                }
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AdaptiveLayout(Modifier.fillMaxSize()) { layout ->
            val compact = layout.isCompact
            val landscape = maxWidth > maxHeight
            val pad = if (compact) 20.dp else 32.dp

            @Composable
            fun Header(modifier: Modifier = Modifier) {
                Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Einrichtung",
                        style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (confirming) "Admin-PIN wiederholen" else "Neue 6-stellige Admin-PIN festlegen",
                        style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(if (compact) 12.dp else 24.dp))
                    PinDotRow(
                        total = ADMIN_PIN_LENGTH,
                        filled = current.length,
                        dotSize = if (compact) 18.dp else 28.dp,
                    )
                    Spacer(Modifier.height(8.dp))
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
                    enabled = !saving,
                    onDigit = { d ->
                        if (current.length < ADMIN_PIN_LENGTH) {
                            current += d
                            if (current.length == ADMIN_PIN_LENGTH) submit(current)
                        }
                    },
                    onDelete = { current = current.dropLast(1) },
                    modifier = m,
                )
            }

            if (landscape) {
                Row(
                    Modifier.fillMaxSize().padding(pad),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Header(Modifier.weight(1f))
                    keypad(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize().padding(pad), horizontalAlignment = Alignment.CenterHorizontally) {
                    Header()
                    keypad(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}
