package coffee.tracker.ui.user

import coffee.tracker.core.booking.BookingResult
import coffee.tracker.core.booking.BookingService
import coffee.tracker.core.booking.UndoResult
import coffee.tracker.core.model.Cents
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.User
import coffee.tracker.core.repo.LedgerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class ProductTile(val product: Product, val enabled: Boolean)

sealed interface CoffeePhase {
    data object Loading : CoffeePhase

    /** Product selection. [allDisabled] (with tiles) means the limit is reached for every product; no tiles = no active product. */
    data class Selecting(val tiles: List<ProductTile>) : CoffeePhase {
        val allDisabled: Boolean get() = tiles.none { it.enabled }
    }

    /** A tap was made, the booking is running. All tiles stay locked. */
    data object Booking : CoffeePhase

    data class Booked(
        val productName: String,
        val newBalance: Cents,
        val txId: String,
        val secondsLeft: Int,
    ) : CoffeePhase

    data object Undone : CoffeePhase

    /** Short error text, e.g. undo no longer possible or booking refused. */
    data class Notice(val text: String) : CoffeePhase
}

data class CoffeeUiState(
    val phase: CoffeePhase = CoffeePhase.Loading,
    val balance: Cents = 0,
    val limit: Cents = 0,
    val paypalUrl: String = "",
    /** True while the booking history replaces the product grid (only during [CoffeePhase.Selecting]). */
    val showHistory: Boolean = false,
    val history: List<HistoryEntry> = emptyList(),
)

/** State holder for the coffee screen. Lives as long as the [scope] it is given. */
class CoffeeViewModel(
    private val user: User,
    private val repository: LedgerRepository,
    private val bookingService: BookingService,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(CoffeeUiState(limit = user.minBalanceCents))
    val state: StateFlow<CoffeeUiState> = _state

    private val _done = Channel<Unit>(Channel.CONFLATED)
    /** Emits once when the screen should return to the PIN screen. */
    val done: Flow<Unit> = _done.receiveAsFlow()

    /** One booking per selection: set on the first tap, reset only by "Weitere Buchung". */
    private var tapped = false
    private var timerJob: Job? = null
    private var inactivityJob: Job? = null

    init {
        scope.launch { loadSelection() }
    }

    /** (Re)opens the product selection with fresh balance and tiles and a new inactivity period. */
    private suspend fun loadSelection() {
        val products = repository.products().filter { it.active }.sortedBy { it.sortOrder }
        val balance = repository.balance(user.id)
        val url = runCatching { repository.settings().paypalMeUrl }.getOrDefault("")
        _state.value = CoffeeUiState(
            phase = CoffeePhase.Selecting(tilesFor(products, balance)),
            balance = balance,
            limit = user.minBalanceCents,
            paypalUrl = url,
        )
        tapped = false
        restartInactivityTimer()
    }

    private fun restartInactivityTimer() {
        inactivityJob?.cancel()
        inactivityJob = scope.launch {
            delay(UserTiming.INACTIVITY_MS)
            finish()
        }
    }

    private fun tilesFor(products: List<Product>, balance: Cents) =
        products.map { ProductTile(it, balance - it.priceCents >= user.minBalanceCents) }

    fun onProductTap(product: Product) {
        if (tapped || _state.value.phase !is CoffeePhase.Selecting) return
        tapped = true
        inactivityJob?.cancel()
        _state.value = _state.value.copy(phase = CoffeePhase.Booking, showHistory = false)
        scope.launch {
            when (val r = bookingService.bookCoffee(user.id, product.id)) {
                is BookingResult.Booked -> {
                    _state.value = _state.value.copy(balance = r.newBalance)
                    startUndoCountdown(product.name, r.newBalance, r.transaction.id)
                }
                is BookingResult.BelowLimit -> notice("Minusgrenze erreicht, bitte aufladen")
                BookingResult.UserInactive -> notice("Benutzer ist deaktiviert")
                BookingResult.ProductInactive -> notice("Produkt nicht mehr verfügbar")
                BookingResult.NotFound -> notice("Buchung nicht möglich")
            }
        }
    }

    private fun startUndoCountdown(name: String, balance: Cents, txId: String) {
        timerJob = scope.launch {
            for (left in UserTiming.UNDO_SECONDS downTo 1) {
                _state.value = _state.value.copy(phase = CoffeePhase.Booked(name, balance, txId, left))
                delay(1_000)
            }
            finish()
        }
    }

    fun onUndo() {
        val phase = _state.value.phase as? CoffeePhase.Booked ?: return
        timerJob?.cancel()
        timerJob = scope.launch {
            when (val r = bookingService.undo(phase.txId)) {
                is UndoResult.Undone -> {
                    _state.value = _state.value.copy(balance = r.newBalance, phase = CoffeePhase.Undone)
                    delay(UserTiming.UNDONE_SHOWN_MS)
                }
                else -> {
                    _state.value = _state.value.copy(phase = CoffeePhase.Notice("Stornierung nicht mehr möglich"))
                    delay(UserTiming.UNDONE_SHOWN_MS)
                }
            }
            finish()
        }
    }

    /**
     * "Weitere Buchung": ends the undo period of the last booking and reopens the selection for
     * the same user without a PIN. Only possible while the undo countdown runs.
     */
    fun onMore() {
        if (_state.value.phase !is CoffeePhase.Booked) return
        timerJob?.cancel()
        // Lock at once so a fast double tap opens the selection only once.
        _state.value = _state.value.copy(phase = CoffeePhase.Loading)
        timerJob = scope.launch { loadSelection() }
    }

    /** "Abbrechen" on the selection screen. */
    fun onCancel() {
        if (_state.value.phase is CoffeePhase.Selecting) finish()
    }

    /** "Verlauf": shows the user's own latest transactions instead of the product grid. */
    fun onShowHistory() {
        if (_state.value.phase !is CoffeePhase.Selecting) return
        restartInactivityTimer()
        scope.launch {
            val names = repository.products().associate { it.id to it.name }
            val entries = historyEntries(repository.transactionsForUser(user.id), names)
            // The user may have tapped a product meanwhile; the history then stays hidden.
            if (_state.value.phase is CoffeePhase.Selecting) {
                _state.value = _state.value.copy(showHistory = true, history = entries)
            }
        }
    }

    /** Scrolling the tiles (many products) counts as activity. */
    fun onScroll() {
        if (_state.value.phase is CoffeePhase.Selecting) restartInactivityTimer()
    }

    /** "Zurück": back from the history to the product grid. */
    fun onHideHistory() {
        if (_state.value.phase !is CoffeePhase.Selecting) return
        restartInactivityTimer()
        _state.value = _state.value.copy(showHistory = false)
    }

    private fun notice(text: String) {
        timerJob = scope.launch {
            _state.value = _state.value.copy(phase = CoffeePhase.Notice(text))
            delay(UserTiming.ERROR_SHOWN_MS)
            finish()
        }
    }

    private fun finish() {
        _done.trySend(Unit)
    }
}
