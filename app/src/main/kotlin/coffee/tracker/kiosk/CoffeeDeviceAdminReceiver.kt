package coffee.tracker.kiosk

import android.app.admin.DeviceAdminReceiver

/** Marker receiver so the app can be provisioned as device owner (`dpm set-device-owner`). */
class CoffeeDeviceAdminReceiver : DeviceAdminReceiver()
