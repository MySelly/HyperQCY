package dev.hyperqcy.eq

import android.content.SharedPreferences
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.ToneSetting

/** What the app adds to the chosen curve on one headset. */
data class SoundSettings(
    val tone: ToneSetting = ToneSetting(),
    /** More bass and treble at low volume. */
    val quietListening: Boolean = false,
    /** Saved curve to use in a noise mode; a mode without an entry keeps the normal curve. */
    val modeCurves: Map<NoiseMode, String> = emptyMap(),
)

/**
 * Stores [SoundSettings] per headset, and the curve underneath while something is on top of it.
 *
 * The curve is kept in a file of its own that is not part of a backup: it mirrors what is on the
 * headset right now, so an old copy would be wrong.
 */
class SoundSettingsStore(
    private val prefs: SharedPreferences,
    private val basePrefs: SharedPreferences,
) {
    fun load(address: String): SoundSettings = SoundSettings(
        tone = ToneSetting(
            prefs.getInt("$address$BASS", 0),
            prefs.getInt("$address$VOCAL", 0),
            prefs.getInt("$address$TREBLE", 0),
        ).clamped(),
        quietListening = prefs.getBoolean("$address$QUIET", false),
        modeCurves = NoiseMode.entries.mapNotNull { mode ->
            prefs.getString("$address$CURVE${mode.name}", null)?.let { mode to it }
        }.toMap(),
    )

    fun save(address: String, settings: SoundSettings) {
        prefs.edit().apply {
            putInt("$address$BASS", settings.tone.bassDb)
            putInt("$address$VOCAL", settings.tone.vocalDb)
            putInt("$address$TREBLE", settings.tone.trebleDb)
            putBoolean("$address$QUIET", settings.quietListening)
            NoiseMode.entries.forEach { mode ->
                val key = "$address$CURVE${mode.name}"
                val curve = settings.modeCurves[mode]
                if (curve == null) remove(key) else putString(key, curve)
            }
        }.apply()
    }

    fun loadBase(address: String): HeadsetEq? = basePrefs.getString(address, null)?.let(HeadsetEqCodec::decode)

    fun saveBase(address: String, base: HeadsetEq?) {
        basePrefs.edit().apply {
            if (base == null) remove(address) else putString(address, HeadsetEqCodec.encode(base))
        }.apply()
    }

    companion object {
        const val PREFERENCES = "sound_shaping"
        const val BASE_PREFERENCES = "eq_underneath"
        private const val BASS = ".bass"
        private const val VOCAL = ".vocal"
        private const val TREBLE = ".treble"
        private const val QUIET = ".quiet"
        private const val CURVE = ".curve."

        /** Whether a backup entry is one of ours, with the right type. */
        fun accepts(key: String, value: Any): Boolean {
            // Bluetooth addresses hold no dots, so the setting starts at the first one.
            val name = key.substringAfter('.', "").let { ".$it" }
            return when {
                name == BASS || name == VOCAL || name == TREBLE -> value is Int
                name == QUIET -> value is Boolean
                name.startsWith(CURVE) ->
                    value is String && NoiseMode.entries.any { it.name == name.removePrefix(CURVE) }
                else -> false
            }
        }
    }
}
