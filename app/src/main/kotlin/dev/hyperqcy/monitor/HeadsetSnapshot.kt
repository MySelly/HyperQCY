package dev.hyperqcy.monitor

import android.content.Context
import dev.hyperqcy.protocol.BatteryStatus
import dev.hyperqcy.protocol.NoiseMode

/** What the notification, the tile and the widget show. */
data class HeadsetSnapshot(
    val name: String? = null,
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val battery: BatteryStatus? = null,
    val noiseMode: NoiseMode? = null,
    val remainingMinutes: Int? = null,
) {
    /** The battery as one line of parts the translation knows, or null when none was reported. */
    fun batteryLine(): String? {
        val levels = battery ?: return null
        return if (levels.isAggregate) {
            "Battery ${levels.leftPercent}%"
        } else {
            listOfNotNull(
                levels.leftPercent.takeIf { it > 0 }?.let { "Left $it%" },
                levels.rightPercent.takeIf { it > 0 }?.let { "Right $it%" },
                levels.casePercent.takeIf { levels.hasCase }?.let { "Case $it%" },
            ).joinToString(" · ").ifEmpty { null }
        }
    }
}

/** [minutes] of listening left, rounded to what such an estimate can promise. */
fun remainingText(minutes: Int): String =
    if (minutes < 10) "Less than 10 min left" else "About ${durationText(minutes / 10 * 10)} left"

fun durationText(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

fun noiseModeLabel(mode: NoiseMode): String = when (mode) {
    NoiseMode.ANC -> "Noise cancellation"
    NoiseMode.TRANSPARENCY -> "Transparency"
    NoiseMode.OFF -> "Off"
}

/** The mode after [mode] when one button steps through all of them. */
fun nextNoiseMode(mode: NoiseMode): NoiseMode = when (mode) {
    NoiseMode.ANC -> NoiseMode.TRANSPARENCY
    NoiseMode.TRANSPARENCY -> NoiseMode.OFF
    NoiseMode.OFF -> NoiseMode.ANC
}

/**
 * The last snapshot on disk, for a widget or tile drawn in a process that has no session yet.
 * It holds the headset's name and battery and no address.
 */
internal object SnapshotStore {
    private const val PREFERENCES = "headset_snapshot"

    fun write(context: Context, snapshot: HeadsetSnapshot) {
        val battery = snapshot.battery
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .putString("name", snapshot.name)
            .putBoolean("has_battery", battery != null)
            .putInt("left", battery?.leftPercent ?: 0)
            .putInt("right", battery?.rightPercent ?: 0)
            .putInt("case", battery?.casePercent ?: 0)
            .putBoolean("aggregate", battery?.isAggregate == true)
            .apply()
    }

    /** Never connected: whoever wrote it is gone, and the session with it. */
    fun read(context: Context): HeadsetSnapshot {
        val prefs = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        return HeadsetSnapshot(
            name = prefs.getString("name", null),
            battery = if (!prefs.getBoolean("has_battery", false)) {
                null
            } else {
                BatteryStatus(
                    leftPercent = prefs.getInt("left", 0),
                    rightPercent = prefs.getInt("right", 0),
                    casePercent = prefs.getInt("case", 0),
                    leftCharging = false,
                    rightCharging = false,
                    caseCharging = false,
                    isAggregate = prefs.getBoolean("aggregate", false),
                )
            },
        )
    }
}
