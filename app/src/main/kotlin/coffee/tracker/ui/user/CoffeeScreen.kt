package coffee.tracker.ui.user

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import coffee.tracker.AppContainer
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.User
import coffee.tracker.ui.common.AdaptiveLayout
import coffee.tracker.ui.common.LayoutClass
import coffee.tracker.ui.common.isCompact
import coffee.tracker.ui.common.kioskOutlinedButtonColors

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
        AdaptiveLayout(Modifier.fillMaxSize()) { layout ->
            val compact = layout.isCompact
            val typo = MaterialTheme.typography
            val pad = if (compact) 20.dp else 32.dp
            val gap = if (compact) 8.dp else 16.dp
            Column(modifier = Modifier.fillMaxSize().padding(pad), verticalArrangement = Arrangement.spacedBy(gap)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Hallo ${user.name}",
                            style = when (layout) {
                                LayoutClass.COMPACT -> typo.headlineSmall
                                LayoutClass.MEDIUM -> typo.headlineMedium
                                LayoutClass.EXPANDED -> typo.headlineLarge
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "Guthaben: ${formatEuro(state.balance)}",
                            style = if (compact) typo.titleLarge else typo.headlineMedium,
                            color = if (state.balance < 0) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            "Minusgrenze: ${formatEuro(state.limit)}",
                            style = if (compact) typo.bodyMedium else typo.titleMedium,
                        )
                    }
                    if (state.phase is CoffeePhase.Selecting) {
                        OutlinedButton(
                            onClick = vm::onShowHistory,
                            colors = kioskOutlinedButtonColors(),
                            modifier = Modifier.height(if (compact) 48.dp else 64.dp),
                        ) { Text("Verlauf") }
                        Spacer(Modifier.width(if (compact) 8.dp else 16.dp))
                        OutlinedButton(
                            onClick = vm::onCancel,
                            colors = kioskOutlinedButtonColors(),
                            modifier = Modifier.height(if (compact) 48.dp else 64.dp),
                        ) { Text("Abbrechen") }
                    }
                }

                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when (val phase = state.phase) {
                        CoffeePhase.Loading, CoffeePhase.Booking -> Unit
                        is CoffeePhase.Selecting ->
                            if (state.showHistory) HistoryView(state.history, compact, vm::onHideHistory)
                            else if (phase.tiles.isEmpty()) NoProducts(compact)
                            else if (phase.allDisabled) LimitReached(state.paypalUrl, compact)
                            else ProductGrid(phase.tiles, columns = if (maxWidth >= 700.dp) 3 else 2, compact, gap, vm::onProductTap, vm::onScroll)
                        is CoffeePhase.Booked -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 24.dp),
                        ) {
                            // Booking confirmation accent: filled secondary card.
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Text(
                                    "${phase.productName} gebucht, neues Guthaben ${formatEuro(phase.newBalance)}",
                                    style = if (compact) typo.titleLarge else typo.headlineMedium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(if (compact) 16.dp else 24.dp),
                                )
                            }
                            // Two equal buttons in the same style: undo the booking, or book another one.
                            Row(
                                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 24.dp),
                            ) {
                                ConfirmationButton("Rückgängig (${phase.secondsLeft})", compact, vm::onUndo, Modifier.weight(1f))
                                ConfirmationButton("Weitere Buchung", compact, vm::onMore, Modifier.weight(1f))
                            }
                        }
                        CoffeePhase.Undone -> Text(
                            "Storniert",
                            style = if (compact) typo.headlineMedium else typo.headlineLarge,
                        )
                        is CoffeePhase.Notice -> Text(
                            phase.text,
                            style = if (compact) typo.titleLarge else typo.headlineMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

/** One of the two equal buttons under the booking card; the text shrinks rather than wraps or clips. */
@Composable
private fun ConfirmationButton(text: String, compact: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall
    Button(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = modifier.height(if (compact) 64.dp else 96.dp),
    ) {
        Text(
            text,
            style = style,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = style.fontSize),
        )
    }
}

/**
 * The tiles fill the available area exactly: 3 columns on wide screens, 2 on phones in portrait,
 * tile height derived from the space. If that would make tiles lower than [MIN_TILE_HEIGHT]
 * (many products), they keep that height and only the tile area scrolls; [onScroll] reports
 * scrolling so the inactivity period can restart.
 */
@Composable
private fun ProductGrid(
    tiles: List<ProductTile>,
    columns: Int,
    compact: Boolean,
    gap: androidx.compose.ui.unit.Dp,
    onTap: (Product) -> Unit,
    onScroll: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val rows = tiles.chunked(columns)
        val fitted = (maxHeight - gap * (rows.size - 1)) / rows.size
        val scrolls = fitted < MIN_TILE_HEIGHT
        val scrollState = rememberScrollState()
        val currentOnScroll by rememberUpdatedState(onScroll)
        LaunchedEffect(scrollState) {
            snapshotFlow { scrollState.value }.drop(1).collect { currentOnScroll() }
        }
        Column(
            modifier = if (scrolls) Modifier.fillMaxWidth().verticalScroll(scrollState) else Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            rows.forEach { rowTiles ->
                Row(
                    modifier = if (scrolls) Modifier.fillMaxWidth().height(MIN_TILE_HEIGHT)
                    else Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    rowTiles.forEach { tile ->
                        Button(
                            onClick = { onTap(tile.product) },
                            enabled = tile.enabled,
                            shape = RoundedCornerShape(if (compact) 16.dp else 24.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            ProductTileContent(tile, compact)
                        }
                    }
                    repeat(columns - rowTiles.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Tiles never get lower than this; below it the tile area scrolls instead. */
private val MIN_TILE_HEIGHT = 80.dp

/** No active product at all: not the user's limit, so no top-up hint. */
@Composable
private fun NoProducts(compact: Boolean) {
    Text(
        "Keine Produkte aktiv",
        style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun LimitReached(paypalUrl: String, compact: Boolean) {
    val typo = MaterialTheme.typography
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val message: @Composable (Modifier) -> Unit = { m ->
            Text(
                "Minusgrenze erreicht, bitte aufladen",
                style = if (compact) typo.headlineSmall else typo.headlineLarge,
                color = MaterialTheme.colorScheme.error,
                modifier = m,
                textAlign = TextAlign.Center,
            )
        }
        val noLink: @Composable () -> Unit = {
            Text(
                "PayPal-Link im Admin-Modus hinterlegen",
                style = if (compact) typo.titleMedium else typo.titleLarge,
                textAlign = TextAlign.Center,
            )
        }
        if (wide) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                message(Modifier.weight(1f))
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    if (paypalUrl.isBlank()) noLink()
                    else QrCodeImage(paypalUrl, Modifier.size(min(maxWidth, maxHeight)))
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                message(Modifier.fillMaxWidth())
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (paypalUrl.isBlank()) noLink()
                    else QrCodeImage(paypalUrl, Modifier.size(min(maxWidth, maxHeight).coerceAtMost(360.dp).coerceAtLeast(0.dp)))
                }
            }
        }
    }
}

/** The user's own booking history (newest first) with a "Zurück" button. */
@Composable
private fun HistoryView(entries: List<HistoryEntry>, compact: Boolean, onBack: () -> Unit) {
    val typo = MaterialTheme.typography
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp)) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (entries.isEmpty()) {
                Text(
                    "Noch keine Buchungen",
                    style = if (compact) typo.titleLarge else typo.headlineMedium,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(entries, key = { it.id }) { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = if (compact) 8.dp else 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    entry.description,
                                    style = if (compact) typo.titleMedium else typo.titleLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(entry.time, style = if (compact) typo.bodyMedium else typo.bodyLarge)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                formatEuro(entry.amountCents),
                                style = if (compact) typo.titleMedium else typo.titleLarge,
                                color = if (entry.amountCents < 0) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
        OutlinedButton(
            onClick = onBack,
            colors = kioskOutlinedButtonColors(),
            modifier = Modifier.fillMaxWidth().height(if (compact) 48.dp else 64.dp),
        ) { Text("Zurück") }
    }
}

/**
 * Icon, name and price of one tile. Tall tiles stack them; short, wide tiles (phone in
 * landscape) put the icon left of the text, so it stays large instead of being squeezed.
 */
@Composable
private fun ProductTileContent(tile: ProductTile, compact: Boolean) {
    val typo = MaterialTheme.typography
    val icon = productIconRes(tile.product.name)
    val iconAlpha = if (tile.enabled) 1f else 0.38f
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val sideBySide = icon != null && maxHeight < SIDE_BY_SIDE_BELOW && maxWidth >= maxHeight * 2
        val iconSize = (maxHeight - 8.dp).coerceIn(24.dp, 96.dp) // read here: RowScope hides the constraints
        if (sideBySide && icon != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Image(
                    painter = painterResource(icon),
                    contentDescription = null,
                    modifier = Modifier.size(iconSize).alpha(iconAlpha),
                )
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.Start) {
                    Text(tile.product.name, style = if (compact) typo.titleLarge else typo.headlineMedium, maxLines = 2)
                    Text(formatEuro(tile.product.priceCents), style = if (compact) typo.titleMedium else typo.titleLarge)
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (icon != null) {
                    // Shrinks on short tiles (weight without fill), capped on large ones.
                    Image(
                        painter = painterResource(icon),
                        contentDescription = null,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(max = if (compact) 72.dp else 128.dp)
                            .aspectRatio(1f)
                            .alpha(iconAlpha),
                    )
                    Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
                }
                Text(
                    tile.product.name,
                    style = if (compact) typo.titleLarge else typo.headlineMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
                Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
                Text(
                    formatEuro(tile.product.priceCents),
                    style = if (compact) typo.titleMedium else typo.titleLarge,
                )
            }
        }
    }
}

/** Below this tile height the icon moves next to the text (if the tile is wide enough). */
private val SIDE_BY_SIDE_BELOW = 140.dp
