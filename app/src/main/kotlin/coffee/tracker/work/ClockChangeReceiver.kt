package coffee.tracker.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import coffee.tracker.CoffeeApp
import java.util.TimeZone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Re-plans the daily export when the tablet's clock or time zone changes (by hand or
 * automatically, e.g. via network time), after a reboot and after an app update. These
 * broadcasts may be received through the manifest (Android: implicit broadcast exceptions).
 */
class ClockChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) TimeZone.setDefault(null) // re-read the system zone
        val app = context.applicationContext as CoffeeApp
        val pending = goAsync()
        scope.launch {
            try {
                val time = app.container.repository.settings().exportTime
                ExportScheduler.schedule(app, time, ScheduleReason.CHANGED)
            } catch (e: Exception) {
                Log.w(TAG, "Re-planning the export failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "ClockChangeReceiver"
        val ACTIONS = setOf(
            Intent.ACTION_TIME_CHANGED, // "android.intent.action.TIME_SET"
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
