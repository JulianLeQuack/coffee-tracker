package coffee.tracker.kiosk

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import android.view.WindowManager

/**
 * Lock task ("kiosk") handling. Only active when the app is device owner
 * (see docs/SETUP.md); otherwise every call is a harmless no-op and the app runs normally.
 */
class KioskController(private val activity: Activity) {
    private val dpm = activity.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val am = activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val admin = ComponentName(activity, CoffeeDeviceAdminReceiver::class.java)
    private val pkg = activity.packageName

    /** Set by [stopKiosk] so onResume does not immediately re-lock. Reset on process restart. */
    private var released = false

    val isDeviceOwner: Boolean get() = dpm.isDeviceOwnerApp(pkg)

    /** True while a lock task (kiosk) is running for this app. */
    val isLocked: Boolean
        get() = am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE

    /** Kiosk is in effect: device owner and not released. Used to consume back/volume keys. */
    val isKioskEnabled: Boolean get() = isDeviceOwner && !released

    fun startKiosk() {
        if (!isDeviceOwner) {
            Log.i(TAG, "Not device owner, kiosk mode disabled")
            return
        }
        if (released) return
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        try {
            dpm.setLockTaskPackages(admin, arrayOf(pkg))
            // NONE: no home, overview, notifications, system info, global actions or keyguard.
            dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
            dpm.addPersistentPreferredActivity(admin, homeFilter(), ComponentName(activity, activity.javaClass))
            if (!isLocked && dpm.isLockTaskPermitted(pkg)) activity.startLockTask()
        } catch (e: SecurityException) {
            Log.w(TAG, "Kiosk setup failed", e)
        }
    }

    /** Leaves kiosk mode (after admin PIN). The app keeps running as a normal app. */
    fun stopKiosk() {
        released = true
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!isDeviceOwner) return
        try {
            if (isLocked) activity.stopLockTask()
            dpm.clearPackagePersistentPreferredActivities(admin, pkg)
            // Un-whitelist so android:lockTaskMode="if_whitelisted" does not re-lock on next launch.
            dpm.setLockTaskPackages(admin, emptyArray())
        } catch (e: SecurityException) {
            Log.w(TAG, "Kiosk stop failed", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "stopLockTask failed", e)
        }
    }

    /**
     * Leaves lock task for a moment so a system screen (the USB folder picker) can open.
     * MainActivity.onResume calls [startKiosk] again when the user comes back.
     */
    fun suspendForSystemUi() {
        if (!isDeviceOwner || !isLocked) return
        try {
            activity.stopLockTask()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "stopLockTask failed", e)
        }
    }

    /** Gives up device owner so the app can be uninstalled. Also leaves kiosk mode first. */
    @Suppress("DEPRECATION")
    fun releaseDeviceOwner() {
        if (!isDeviceOwner) return
        stopKiosk()
        dpm.clearDeviceOwnerApp(pkg)
    }

    private fun homeFilter() = IntentFilter(Intent.ACTION_MAIN).apply {
        addCategory(Intent.CATEGORY_HOME)
        addCategory(Intent.CATEGORY_DEFAULT)
    }

    private companion object {
        const val TAG = "KioskController"
    }
}
