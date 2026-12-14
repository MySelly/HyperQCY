package dev.hyperqcy.autoeq

import android.content.Context
import java.util.Locale

/**
 * Remembers which AutoEq profile was last applied to each headset, keyed by the control
 * endpoint address — the same key [dev.hyperqcy.automation.DeviceAutomation] uses, so the
 * choice follows the headset across app restarts and reconnects.
 */
object AutoEqStore {
    private const val PREFS = "autoeq_profiles"

    fun profileName(context: Context, address: String): String? =
        prefs(context).getString(key(address), null)

    fun setProfile(context: Context, address: String, profileName: String) {
        prefs(context).edit().putString(key(address), profileName).apply()
    }

    fun clear(context: Context, address: String) {
        prefs(context).edit().remove(key(address)).apply()
    }

    private fun key(address: String): String = address.uppercase(Locale.ROOT)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
