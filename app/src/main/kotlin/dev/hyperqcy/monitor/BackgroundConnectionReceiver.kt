package dev.hyperqcy.monitor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import dev.hyperqcy.bluetooth.BleScanner
import dev.hyperqcy.ui.announceConnection

/**
 * Announces the last used headset when Android connects it while HyperQCY is closed.
 *
 * `ACTION_ACL_CONNECTED` is on the implicit-broadcast exemption list, so a manifest receiver
 * gets it without any always-on service — and therefore without the permanent "headset alerts
 * are on" notification. The announcement itself is the same [announceConnection] path the app
 * uses: the drawn island when its permission is granted, the Focus notification otherwise.
 */
class BackgroundConnectionReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        if (!BackgroundConnectionMonitor.isEnabled(context)) return

        val device = intent.parcelableDevice() ?: return
        val address = runCatching { device.address }.getOrNull()
        val watchedAddress = BackgroundConnectionMonitor.address(context)
        val watchedName = BackgroundConnectionMonitor.deviceName(context)
        val deviceName = runCatching { device.name }.getOrNull()

        // H3 advertises separate audio and control names ("QCY H3" / "H3 app").
        val matchesAddress = address.equals(watchedAddress, ignoreCase = true)
        val matchesName = !deviceName.isNullOrBlank() &&
            BleScanner.baseKeyOf(deviceName) == BleScanner.baseKeyOf(watchedName)
        if (!matchesAddress && !matchesName) return

        // The in-app connection path announces its own GATT connection; only speak for
        // connections Android made on its own.
        val gattConnected = runCatching {
            context.getSystemService(BluetoothManager::class.java)
                .getConnectedDevices(BluetoothProfile.GATT)
                .any { it.address.equals(address, ignoreCase = true) }
        }.getOrDefault(false)
        if (gattConnected) return

        if (!BackgroundConnectionMonitor.consumeAnnouncementSlot(
                context,
                SystemClock.elapsedRealtime(),
                ANNOUNCEMENT_DEBOUNCE_MS,
            )
        ) {
            return
        }
        announceConnection(context, watchedName)
    }

    @Suppress("DEPRECATION")
    private fun Intent.parcelableDevice(): BluetoothDevice? =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

    private companion object {
        const val ANNOUNCEMENT_DEBOUNCE_MS = 10_000L
    }
}
