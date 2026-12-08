package coffee.tracker.ui.user

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coffee.tracker.AppContainer
import coffee.tracker.core.model.User

@Composable
fun CoffeeScreen(container: AppContainer, user: User, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val vm = remember(container, user.id) {
        CoffeeViewModel(user, container.repository, container.bookingService, scope)
    }
    val state by vm.state.collectAsState()
    val currentOnDone by rememberUpdatedState(onDone)

    LaunchedEffect(vm) {
        vm.done.collect { currentOnDone() }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Hallo ${user.name}", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "Guthaben: ${formatEuro(state.balance)}",
                        style = MaterialTheme.typography.headlineMedium,
                        color = if (state.balance < 0) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onBackground,
                    )
                    Text("Minusgrenze: ${formatEuro(state.limit)}", style = MaterialTheme.typography.titleMedium)
                }
                if (state.phase is CoffeePhase.Selecting) {
                    OutlinedButton(onClick = vm::onCancel, modifier = Modifier.height(64.dp)) { Text("Abbrechen") }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when (val phase = state.phase) {
                    CoffeePhase.Loading, CoffeePhase.Booking -> Unit
                    is CoffeePhase.Selecting ->
                        if (phase.allDisabled) LimitReached(state.paypalUrl) else ProductGrid(phase.tiles, vm::onProductTap)
                    is CoffeePhase.Booked -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        Text(
                            "${phase.productName} gebucht, neues Guthaben ${formatEuro(phase.newBalance)}",
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                        )
                        Button(onClick = vm::onUndo, modifier = Modifier.heightIn(min = 96.dp)) {
                            Text("Rückgängig (${phase.secondsLeft})", style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                    CoffeePhase.Undone -> Text("Storniert", style = MaterialTheme.typography.headlineLarge)
                    is CoffeePhase.Notice -> Text(
                        phase.text,
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductGrid(tiles: List<ProductTile>, onTap: (coffee.tracker.core.model.Product) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(tiles, key = { it.product.id }) { tile ->
            Button(
                onClick = { onTap(tile.product) },
                enabled = tile.enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tile.product.name, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text(formatEuro(tile.product.priceCents), style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}

@Composable
private fun LimitReached(paypalUrl: String) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Minusgrenze erreicht, bitte aufladen",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
        )
        Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            if (paypalUrl.isBlank()) {
                Text("PayPal-Link im Admin-Modus hinterlegen", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            } else {
                QrCodeImage(paypalUrl, Modifier.fillMaxHeight().aspectRatio(1f))
            }
        }
    }
}
