package coffee.tracker.ui.admin

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import coffee.tracker.AppContainer
import kotlinx.coroutines.delay

private const val IDLE_TIMEOUT_MS = 3 * 60 * 1000L

private enum class AdminTab(val title: String) {
    USERS("Nutzer"), CREDIT("Guthaben"), PRODUCTS("Produkte"), SETTINGS("Einstellungen"), EXPORT("Export"), DEVICE("Gerät")
}

/** Admin mode: side navigation (width >= 600dp) or scrollable top tabs (phones) + content. Leaves via [onExit] or after 3 minutes without touch input. */
@OptIn(ExperimentalMaterial3Api::class)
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
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= WIDE_BREAKPOINT
                CompositionLocalProvider(LocalAdminCompact provides !wide) {
                    if (wide) {
                        Row(Modifier.fillMaxSize()) {
                            SideNav(tab, { tab = it }, onExit)
                            AdminContent(tab, container, Modifier.weight(1f).fillMaxHeight().padding(24.dp))
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            TopNav(tab, { tab = it }, onExit)
                            AdminContent(tab, container, Modifier.weight(1f).fillMaxWidth().padding(16.dp))
                        }
                    }
                }
            }
        }
    }
}

private val WIDE_BREAKPOINT = 600.dp

@Composable
private fun AdminContent(tab: AdminTab, container: AppContainer, modifier: Modifier) {
    Box(modifier) {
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

@Composable
private fun exitButtonColors() = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.secondary,
    contentColor = MaterialTheme.colorScheme.onSecondary,
)

/** Tablet / large screen: fixed-width navigation column. */
@Composable
private fun SideNav(tab: AdminTab, onSelect: (AdminTab) -> Unit, onExit: () -> Unit) {
    Column(Modifier.width(220.dp).fillMaxHeight().padding(12.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Admin", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(8.dp))
            AdminTab.entries.forEach { t ->
                val modifier = Modifier.fillMaxWidth().height(52.dp).padding(vertical = 2.dp)
                if (t == tab) {
                    Button(onClick = { onSelect(t) }, modifier = modifier) { Text(t.title, style = MaterialTheme.typography.titleMedium) }
                } else {
                    FilledTonalButton(onClick = { onSelect(t) }, colors = adminTonalButtonColors(), modifier = modifier) {
                        Text(t.title, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        Button(
            onClick = onExit,
            colors = exitButtonColors(),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) { Text("Admin beenden", style = MaterialTheme.typography.titleMedium) }
    }
}

/** Phone: title + compact exit button, scrollable tab row below. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopNav(tab: AdminTab, onSelect: (AdminTab) -> Unit, onExit: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Admin", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Button(
                onClick = onExit,
                colors = exitButtonColors(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(40.dp),
            ) { Text("Beenden") }
        }
        PrimaryScrollableTabRow(
            selectedTabIndex = tab.ordinal,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            edgePadding = 8.dp,
            indicator = {},
            divider = {},
        ) {
            AdminTab.entries.forEach { t ->
                val selected = t == tab
                Tab(
                    selected = selected,
                    onClick = { onSelect(t) },
                    modifier = Modifier.background(
                        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    ),
                    selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    text = { Text(t.title, maxLines = 1) },
                )
            }
        }
    }
}
