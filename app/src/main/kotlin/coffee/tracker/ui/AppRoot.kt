package coffee.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import coffee.tracker.AppContainer
import coffee.tracker.core.model.User
import coffee.tracker.ui.admin.AdminRoot
import coffee.tracker.ui.admin.SetupScreen
import coffee.tracker.ui.user.CoffeeScreen
import coffee.tracker.ui.user.PinScreen

/** Top-level screens. The kiosk always returns to [Pin]. */
sealed interface Screen {
    /** First start: no admin PIN yet. */
    data object Setup : Screen
    data object Pin : Screen
    data class Coffee(val user: User) : Screen
    data object Admin : Screen
}

/**
 * Navigation shell. Each screen owns its own ViewModel; this only switches screens.
 * Contracts (implemented in ui.user and ui.admin):
 *  - SetupScreen(container, onDone)                  sets the 6-digit admin PIN on first start
 *  - PinScreen(container, onUser, onAdmin)           4-digit user PIN or lock icon -> 6-digit admin PIN; shows PayPal QR
 *  - CoffeeScreen(container, user, onDone)           one tile per active product, one tap books, 5 s undo, then onDone (back to PIN)
 *  - AdminRoot(container, onExit)                    all admin functions, stays inside kiosk mode
 */
@Composable
fun AppRoot(container: AppContainer) {
    var screen: Screen? by remember { mutableStateOf(null) }

    LaunchedEffect(Unit) {
        screen = if (container.repository.settings().adminPinHash.isBlank()) Screen.Setup else Screen.Pin
    }

    // Edge-to-edge (targetSdk 37): the background fills the window, content stays clear of system bars and cutouts.
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        WithCreditFooter {
            when (val current = screen) {
                null -> Unit // loading settings, a few ms
                Screen.Setup -> SetupScreen(container, onDone = { screen = Screen.Pin })
                Screen.Pin -> PinScreen(
                    container,
                    onUser = { user -> screen = Screen.Coffee(user) },
                    onAdmin = { screen = Screen.Admin },
                )
                is Screen.Coffee -> CoffeeScreen(container, current.user, onDone = { screen = Screen.Pin })
                Screen.Admin -> AdminRoot(container, onExit = { screen = Screen.Pin })
            }
        }
    }
}
