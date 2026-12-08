package coffee.tracker.kiosk

import android.view.KeyEvent
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VolumeComboDetectorTest {
    private var t = 0L
    private val d = VolumeComboDetector(3000) { t }
    private val up = KeyEvent.KEYCODE_VOLUME_UP
    private val down = KeyEvent.KEYCODE_VOLUME_DOWN

    @Test fun bothHeldThreeSecondsTriggers() {
        d.onKeyDown(up); t = 500; d.onKeyDown(down)
        t = 3499; assertFalse(d.check())
        t = 3500; assertTrue(d.check())
    }

    @Test fun singleKeyNeverTriggers() {
        d.onKeyDown(up); t = 10_000
        assertFalse(d.check())
    }

    @Test fun releaseResetsTimer() {
        d.onKeyDown(up); d.onKeyDown(down); t = 2000
        d.onKeyUp(down); t = 2100; d.onKeyDown(down); t = 4000
        assertFalse(d.check())
        t = 5100; assertTrue(d.check())
    }

    @Test fun repeatedDownDoesNotRestartTimer() {
        d.onKeyDown(up); d.onKeyDown(down); t = 2000
        d.onKeyDown(up); d.onKeyDown(down); t = 3000
        assertTrue(d.check())
    }

    @Test fun otherKeysIgnoredAndResetClears() {
        assertFalse(d.onKeyDown(KeyEvent.KEYCODE_A))
        d.onKeyDown(up); d.onKeyDown(down); d.reset(); t = 5000
        assertFalse(d.check())
    }
}
