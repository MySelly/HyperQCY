package dev.hyperqcy.integration

import android.content.SharedPreferences

/** What the app does on the phone while its own screen is closed. */
data class IntegrationSettings(
    /** Keep the headset session, and its notification, after the app is swiped away. */
    val keepConnected: Boolean = true,
    /** Save where the phone was when the headset connection ended. */
    val rememberPlace: Boolean = false,
)

object IntegrationStore {
    const val PREFERENCES = "phone_integration"
    const val KEY_KEEP_CONNECTED = "keep_connected"
    const val KEY_REMEMBER_PLACE = "remember_place"

    fun read(prefs: SharedPreferences): IntegrationSettings {
        val defaults = IntegrationSettings()
        return IntegrationSettings(
            keepConnected = prefs.getBoolean(KEY_KEEP_CONNECTED, defaults.keepConnected),
            rememberPlace = prefs.getBoolean(KEY_REMEMBER_PLACE, defaults.rememberPlace),
        )
    }

    fun write(prefs: SharedPreferences, settings: IntegrationSettings) {
        prefs.edit()
            .putBoolean(KEY_KEEP_CONNECTED, settings.keepConnected)
            .putBoolean(KEY_REMEMBER_PLACE, settings.rememberPlace)
            .apply()
    }
}
