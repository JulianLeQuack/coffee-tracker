package coffee.tracker.kiosk

import androidx.compose.runtime.staticCompositionLocalOf

/** The activity's kiosk controller, provided by MainActivity. Null in previews and tests. */
val LocalKiosk = staticCompositionLocalOf<KioskController?> { null }
