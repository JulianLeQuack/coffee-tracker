package coffee.tracker.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.dp
import coffee.tracker.AppContainer
import coffee.tracker.core.admin.AdminResult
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

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Einrichtung", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                if (confirming) "Admin-PIN wiederholen" else "Neue 6-stellige Admin-PIN festlegen",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(24.dp))
            PinDots(current.length, ADMIN_PIN_LENGTH)
            Spacer(Modifier.height(12.dp))
            Text(error ?: " ", color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
            Keypad(
                enabled = !saving,
                onDigit = { d ->
                    if (current.length < ADMIN_PIN_LENGTH) {
                        current += d
                        if (current.length == ADMIN_PIN_LENGTH) submit(current)
                    }
                },
                onBackspace = { current = current.dropLast(1) },
            )
        }
    }
}

@Composable
private fun Keypad(enabled: Boolean, onDigit: (Char) -> Unit, onBackspace: () -> Unit) {
    val rows = listOf("123", "456", "789")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { KeyButton(it.toString(), enabled) { onDigit(it) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Spacer(Modifier.size(width = 88.dp, height = 72.dp))
            KeyButton("0", enabled) { onDigit('0') }
            KeyButton("⌫", enabled, onBackspace)
        }
    }
}

@Composable
private fun KeyButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.size(width = 88.dp, height = 72.dp)) {
        Text(label, style = MaterialTheme.typography.headlineSmall)
    }
}
