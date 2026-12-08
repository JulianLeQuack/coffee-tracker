package coffee.tracker

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import coffee.tracker.kiosk.ExitKioskDialog
import coffee.tracker.kiosk.KioskController
import coffee.tracker.kiosk.LocalKiosk
import androidx.compose.runtime.CompositionLocalProvider
import coffee.tracker.kiosk.VolumeComboDetector
import coffee.tracker.ui.AppRoot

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
        super.onCreate(savedInstanceState)
        kiosk = KioskController(this)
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
            MaterialTheme {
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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                    combo.onKeyDown(code)
                    if (combo.bothHeld) {
                        handler.removeCallbacks(comboPoll)
                        handler.postDelayed(comboPoll, POLL_MILLIS)
                    }
                }
                KeyEvent.ACTION_UP -> combo.onKeyUp(code)
            }
            if (kiosk.isKioskEnabled) return true // keep volume unchanged in kiosk
        }
        return super.dispatchKeyEvent(event)
    }

    private companion object {
        const val POLL_MILLIS = 250L
    }
}
