package coffee.tracker.ui.user

import coffee.tracker.core.auth.AdminLoginResult
import coffee.tracker.core.auth.LoginResult
import coffee.tracker.core.auth.PinAuthenticator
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant

enum class PinMode(val length: Int) { USER(4), ADMIN(6) }

data class PinUiState(
    val mode: PinMode = PinMode.USER,
    /** Only the number of entered digits is ever exposed, never the digits. */
    val entered: Int = 0,
    val message: String? = null,
    val lockedSeconds: Int = 0,
    /** Incremented on every wrong PIN to trigger the shake animation. */
    val shake: Int = 0,
    val paypalUrl: String = "",
) {
    val locked: Boolean get() = lockedSeconds > 0
}

sealed interface PinEvent {
    data class UserLoggedIn(val user: User) : PinEvent
    data object AdminLoggedIn : PinEvent
}

/** State holder for the PIN screen. Lives as long as the [scope] it is given. */
class PinViewModel(
    private val authenticator: PinAuthenticator,
    private val repository: LedgerRepository,
    private val clock: Clock,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(PinUiState())
    val state: StateFlow<PinUiState> = _state

    private val _events = Channel<PinEvent>(Channel.BUFFERED)
    val events: Flow<PinEvent> = _events.receiveAsFlow()

    private var digits = ""
    private var busy = false
    private var lockJob: Job? = null
    private var inactivityJob: Job? = null
    private var messageJob: Job? = null

    init {
        scope.launch {
            val url = runCatching { repository.settings().paypalMeUrl }.getOrDefault("")
            _state.update { it.copy(paypalUrl = url) }
        }
    }

    fun onDigit(d: Char) {
        val s = _state.value
        if (busy || s.locked || d !in '0'..'9' || digits.length >= s.mode.length) return
        touch()
        digits += d
        _state.update { it.copy(entered = digits.length, message = null) }
        if (digits.length == s.mode.length) submit(s.mode, digits)
    }

    fun onDelete() {
        if (busy || _state.value.locked || digits.isEmpty()) return
        touch()
        digits = digits.dropLast(1)
        _state.update { it.copy(entered = digits.length) }
    }

    fun switchToAdmin() = setMode(PinMode.ADMIN)

    fun switchToUser() = setMode(PinMode.USER)

    private fun setMode(mode: PinMode) {
        if (busy) return
        lockJob?.cancel()
        messageJob?.cancel()
        digits = ""
        _state.update { it.copy(mode = mode, entered = 0, message = null, lockedSeconds = 0) }
        inactivityJob?.cancel()
        if (mode == PinMode.ADMIN) touch()
        // A running lock of the new mode keeps counting down (it is never extended or restarted).
        val until = if (mode == PinMode.ADMIN) authenticator.adminLockedUntil() else authenticator.userLockedUntil()
        until?.let { locked(it) }
    }

    /** Restarts the admin-mode inactivity timer. */
    private fun touch() {
        if (_state.value.mode != PinMode.ADMIN) return
        inactivityJob?.cancel()
        inactivityJob = scope.launch {
            delay(UserTiming.INACTIVITY_MS)
            setMode(PinMode.USER)
        }
    }

    private fun submit(mode: PinMode, pin: String) {
        busy = true
        scope.launch {
            try {
                when (mode) {
                    PinMode.USER -> when (val r = authenticator.loginUser(pin)) {
                        is LoginResult.Success -> _events.send(PinEvent.UserLoggedIn(r.user))
                        LoginResult.WrongPin -> wrong()
                        is LoginResult.Locked -> locked(r.until)
                        LoginResult.InvalidFormat -> reset()
                    }
                    PinMode.ADMIN -> when (val r = authenticator.loginAdmin(pin)) {
                        AdminLoginResult.Success -> {
                            inactivityJob?.cancel()
                            _events.send(PinEvent.AdminLoggedIn)
                        }
                        AdminLoginResult.WrongPin -> wrong()
                        is AdminLoginResult.Locked -> locked(r.until)
                        AdminLoginResult.InvalidFormat -> reset()
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    private fun reset() {
        digits = ""
        _state.update { it.copy(entered = 0) }
    }

    private fun wrong() {
        reset()
        _state.update { it.copy(message = "Falsche PIN", shake = it.shake + 1) }
        messageJob?.cancel()
        messageJob = scope.launch {
            delay(UserTiming.WRONG_PIN_SHOWN_MS)
            _state.update { if (it.message == "Falsche PIN") it.copy(message = null) else it }
        }
    }

    private fun locked(until: Instant) {
        reset()
        lockJob?.cancel()
        lockJob = scope.launch {
            while (true) {
                val ms = Duration.between(clock.instant(), until).toMillis()
                if (ms <= 0) break
                val seconds = ((ms + 999) / 1000).toInt()
                _state.update { it.copy(lockedSeconds = seconds, message = LOCKED_MESSAGE) }
                delay(UserTiming.LOCK_TICK_MS)
            }
            _state.update { it.copy(lockedSeconds = 0, message = null) }
        }
    }

    companion object {
        const val LOCKED_MESSAGE = "Zu viele Fehlversuche, bitte warten"
    }
}
