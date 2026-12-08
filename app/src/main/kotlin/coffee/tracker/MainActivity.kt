package coffee.tracker

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import coffee.tracker.kiosk.ExitKioskDialog
import coffee.tracker.kiosk.KioskController
import coffee.tracker.kiosk.LocalKiosk
import androidx.compose.runtime.CompositionLocalProvider
import coffee.tracker.kiosk.VolumeComboDetector
import coffee.tracker.ui.AppRoot
import coffee.tracker.ui.CoffeeTheme

class MainActivity : ComponentActivity() {
    private lateinit var kiosk: KioskController
    private val combo = VolumeComboDetector(now = { SystemClock.elapsedRealtime() })
    private val handler = Handler(Looper.getMainLooper())
    private var showExitDialog by mutableStateOf(false)

    private val comboPoll = object : Runnable {
        override fun run() {
            if (combo.check()) {
                combo.reset()
                showExitDialog = true
            } else if (combo.bothHeld) {
                handler.postDelayed(this, POLL_MILLIS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Draw edge-to-edge with transparent bars; AppRoot pads content by WindowInsets.safeDrawing
        // (status/navigation bars and the front-camera cutout).
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        kiosk = KioskController(this)
        // Tablets stay in landscape; phones follow the sensor (portrait fits the screens better).
        requestedOrientation = if (resources.configuration.smallestScreenWidthDp >= 600) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        val container = (application as CoffeeApp).container

        // Back does nothing while in kiosk mode.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!kiosk.isKioskEnabled) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        setContent {
            CoffeeTheme {
                CompositionLocalProvider(LocalKiosk provides kiosk) {
                    AppRoot(container)
                }
                if (showExitDialog) {
                    ExitKioskDialog(
                        container,
                        onExit = {
                            showExitDialog = false
                            kiosk.stopKiosk()
                        },
                        onDismiss = { showExitDialog = false },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        kiosk.startKiosk()
    }

    override fun onPause() {
        handler.removeCallbacks(comboPoll)
        combo.reset()
        super.onPause()
    }

    // onKeyDown/onKeyUp instead of dispatchKeyEvent: overriding ComponentActivity.dispatchKeyEvent
    // trips lint's RestrictedApi check. Compose does not consume volume keys, so they reach the activity.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!isVolumeKey(keyCode)) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) {
            combo.onKeyDown(keyCode)
            if (combo.bothHeld) {
                handler.removeCallbacks(comboPoll)
                handler.postDelayed(comboPoll, POLL_MILLIS)
            }
        }
        return kiosk.isKioskEnabled || super.onKeyDown(keyCode, event) // keep volume unchanged in kiosk
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (!isVolumeKey(keyCode)) return super.onKeyUp(keyCode, event)
        combo.onKeyUp(keyCode)
        return kiosk.isKioskEnabled || super.onKeyUp(keyCode, event)
    }

    private fun isVolumeKey(code: Int) = code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN

    private companion object {
        const val POLL_MILLIS = 250L
    }
}
