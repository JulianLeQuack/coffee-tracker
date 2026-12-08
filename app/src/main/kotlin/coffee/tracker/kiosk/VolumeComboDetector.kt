package coffee.tracker.kiosk

import android.view.KeyEvent

/**
 * Detects "volume up + volume down held together for [holdMillis]".
 * Pure logic (time injected) so it can be unit-tested; the activity polls [check] from a timer.
 */
class VolumeComboDetector(
    private val holdMillis: Long = 3000,
    private val now: () -> Long,
) {
    private var upSince: Long? = null
    private var downSince: Long? = null

    /** Returns true if this key is part of the combo (callers may consume it). */
    fun onKeyDown(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> if (upSince == null) upSince = now()
            KeyEvent.KEYCODE_VOLUME_DOWN -> if (downSince == null) downSince = now()
            else -> return false
        }
        return true
    }

    fun onKeyUp(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> upSince = null
            KeyEvent.KEYCODE_VOLUME_DOWN -> downSince = null
            else -> return false
        }
        return true
    }

    val bothHeld: Boolean get() = upSince != null && downSince != null

    /** True once both keys have been held together for at least [holdMillis]. */
    fun check(): Boolean {
        val up = upSince ?: return false
        val down = downSince ?: return false
        return now() - maxOf(up, down) >= holdMillis
    }

    fun reset() {
        upSince = null
        downSince = null
    }
}
