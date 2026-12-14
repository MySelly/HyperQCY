package dev.hyperqcy.monitor

import android.content.Context

/**
 * User-controlled watcher for the last headset connected in HyperQCY.
 *
 * The watcher is a plain manifest broadcast receiver, not a foreground service, so it adds no
 * permanent notification: Android wakes the app for the headset's ACL connection, the receiver
 * draws the same island the in-app path would, and the process can sleep again.
 */
object BackgroundConnectionMonitor {
    private const val PREFS = "background_connection_monitor"
    private const val KEY_CONFIGURED = "configured"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_ADDRESS = "address"
    private const val KEY_NAME = "name"
    private const val KEY_LAST_ANNOUNCED = "last_announced"

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun address(context: Context): String? = prefs(context).getString(KEY_ADDRESS, null)

    fun deviceName(context: Context): String =
        prefs(context).getString(KEY_NAME, null) ?: "QCY headset"

    /** Enable by default on first use; later explicit opt-outs are respected. */
    fun configureForDevice(context: Context, address: String, name: String): Boolean {
        val preferences = prefs(context)
        val firstSetup = !preferences.getBoolean(KEY_CONFIGURED, false)
        val enabled = preferences.getBoolean(KEY_ENABLED, false) || firstSetup
        preferences.edit()
            .putBoolean(KEY_CONFIGURED, true)
            .putBoolean(KEY_ENABLED, enabled)
            .putString(KEY_ADDRESS, address)
            .putString(KEY_NAME, name)
            .apply()
        return enabled
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit()
            .putBoolean(KEY_CONFIGURED, true)
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    /**
     * True when this connection was already announced inside the debounce window, so a burst
     * of ACL events (audio + control identity, profile reconnects) shows one card.
     */
    fun consumeAnnouncementSlot(context: Context, nowMillis: Long, windowMillis: Long): Boolean {
        val preferences = prefs(context)
        val last = preferences.getLong(KEY_LAST_ANNOUNCED, 0L)
        if (nowMillis - last < windowMillis) return false
        preferences.edit().putLong(KEY_LAST_ANNOUNCED, nowMillis).apply()
        return true
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
