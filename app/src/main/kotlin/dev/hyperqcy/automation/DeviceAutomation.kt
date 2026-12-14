package dev.hyperqcy.automation

import android.content.Context
import dev.hyperqcy.protocol.NoiseMode
import java.util.Locale

/** Minutes in a day, used by the schedule window. */
const val MINUTES_PER_DAY = 24 * 60

/** Half-hour steps offered by the schedule time pickers. */
val TIME_CHOICES: List<Int> = (0 until MINUTES_PER_DAY step 30).toList()

/** `930` → `"15:30"`, the way HyperOS Settings writes a time. */
fun formatMinuteOfDay(minuteOfDay: Int): String {
    val minute = ((minuteOfDay % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
    return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)
}

/** The sleep timer's choices, in ascending order. */
enum class SleepTimerOption(val minutes: Int, val label: String) {
    OFF(0, "Off"),
    FIVE(5, "After 5 minutes"),
    TEN(10, "After 10 minutes"),
    FIFTEEN(15, "After 15 minutes"),
    THIRTY(30, "After 30 minutes"),
    SIXTY(60, "After 1 hour"),
    NINETY(90, "After 1.5 hours");

    companion object {
        fun forMinutes(minutes: Int): SleepTimerOption =
            entries.firstOrNull { it.minutes == minutes } ?: OFF
    }
}

/**
 * Phone-side automation for one headset.
 *
 * None of this needs firmware support: every field is enforced by HyperQCY itself while a
 * session is open, so it works on headsets whose own firmware has no sleep timer, schedule
 * or battery alert — the H3 among them.
 *
 * Stored per control endpoint address, so the T13 and the H3 keep separate settings.
 */
data class DeviceAutomation(
    /** Minutes of continuous silence before the app drops the session; 0 disables. */
    val sleepTimerMinutes: Int = 0,

    /** Apply [scheduleInsideMode] inside the window and [scheduleOutsideMode] outside it. */
    val scheduleEnabled: Boolean = false,
    val scheduleStartMinute: Int = 22 * 60,
    val scheduleEndMinute: Int = 7 * 60,
    val scheduleInsideMode: NoiseMode = NoiseMode.ANC,
    val scheduleOutsideMode: NoiseMode = NoiseMode.OFF,

    /** Post a notification when a bud / headband falls to [lowBatteryThreshold]. */
    val lowBatteryAlerts: Boolean = false,
    val lowBatteryThreshold: Int = 20,

    /** Re-write the saved profile (noise mode, strength, EQ preset) after every connect. */
    val applyProfileOnConnect: Boolean = false,
    /** Human-readable description of what [applyProfileOnConnect] restores. */
    val profileSummary: String? = null,
    val profileAncMode: NoiseMode? = null,
    /** ANC strength 0..100, only meaningful when the saved mode is ANC. */
    val profileAncLevel: Int = 0,
    /** JieLi SDK graphic-equaliser preset index (T13 / H3 path). */
    val profileClassicPreset: Int? = null,
    /** Parametric-equaliser preset index (A001 models that report a curve). */
    val profileParametricPreset: Int? = null,
) {

    /** True once "save current settings" has captured something. */
    val hasProfile: Boolean get() = profileSummary != null

    /**
     * Whether [minuteOfDay] falls inside the schedule window.
     *
     * A window that crosses midnight (`22:00 → 07:00`) is two segments, which is the case
     * this mostly exists for. Start and end equal means an empty window: the automation
     * writes nothing rather than guessing that the user meant "all day".
     */
    fun scheduleContains(minuteOfDay: Int): Boolean {
        val start = scheduleStartMinute % MINUTES_PER_DAY
        val end = scheduleEndMinute % MINUTES_PER_DAY
        val minute = minuteOfDay % MINUTES_PER_DAY
        return when {
            start == end -> false
            start < end -> minute in start until end
            else -> minute >= start || minute < end
        }
    }
}

/** Per-device storage for [DeviceAutomation], keyed by the control endpoint address. */
class DeviceAutomationStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(address: String): DeviceAutomation {
        val key = key(address)
        return DeviceAutomation(
            sleepTimerMinutes = prefs.getInt("$key.sleep", 0),
            scheduleEnabled = prefs.getBoolean("$key.schedule", false),
            scheduleStartMinute = prefs.getInt("$key.start", 22 * 60),
            scheduleEndMinute = prefs.getInt("$key.end", 7 * 60),
            scheduleInsideMode = readMode("$key.inside") ?: NoiseMode.ANC,
            scheduleOutsideMode = readMode("$key.outside") ?: NoiseMode.OFF,
            lowBatteryAlerts = prefs.getBoolean("$key.batteryAlerts", false),
            lowBatteryThreshold = prefs.getInt("$key.batteryThreshold", 20),
            applyProfileOnConnect = prefs.getBoolean("$key.profile", false),
            profileSummary = prefs.getString("$key.profileSummary", null),
            profileAncMode = readMode("$key.profileMode"),
            profileAncLevel = prefs.getInt("$key.profileLevel", 0),
            profileClassicPreset = prefs.getInt("$key.profileClassic", -1).takeIf { it >= 0 },
            profileParametricPreset = prefs.getInt("$key.profileParametric", -1).takeIf { it >= 0 },
        )
    }

    fun save(address: String, value: DeviceAutomation) {
        val key = key(address)
        prefs.edit()
            .putInt("$key.sleep", value.sleepTimerMinutes)
            .putBoolean("$key.schedule", value.scheduleEnabled)
            .putInt("$key.start", value.scheduleStartMinute)
            .putInt("$key.end", value.scheduleEndMinute)
            .putString("$key.inside", value.scheduleInsideMode.name)
            .putString("$key.outside", value.scheduleOutsideMode.name)
            .putBoolean("$key.batteryAlerts", value.lowBatteryAlerts)
            .putInt("$key.batteryThreshold", value.lowBatteryThreshold)
            .putBoolean("$key.profile", value.applyProfileOnConnect)
            .putString("$key.profileSummary", value.profileSummary)
            .putString("$key.profileMode", value.profileAncMode?.name)
            .putInt("$key.profileLevel", value.profileAncLevel)
            .putInt("$key.profileClassic", value.profileClassicPreset ?: -1)
            .putInt("$key.profileParametric", value.profileParametricPreset ?: -1)
            .apply()
    }

    private fun readMode(key: String): NoiseMode? =
        prefs.getString(key, null)?.let { name ->
            runCatching { NoiseMode.valueOf(name) }.getOrNull()
        }

    private fun key(address: String): String = address.uppercase(Locale.ROOT)

    private companion object {
        const val PREFS = "device_automation"
    }
}

/** One-line summary for the device home row; null when every automation is off. */
fun automationSummary(config: DeviceAutomation): String? {
    val parts = buildList {
        if (config.sleepTimerMinutes > 0) {
            add("Sleep ${SleepTimerOption.forMinutes(config.sleepTimerMinutes).minutes} min")
        }
        if (config.scheduleEnabled) {
            add(
                "Schedule ${formatMinuteOfDay(config.scheduleStartMinute)}–" +
                    formatMinuteOfDay(config.scheduleEndMinute),
            )
        }
        if (config.lowBatteryAlerts) add("Battery alert")
        if (config.applyProfileOnConnect && config.hasProfile) add("Profile")
    }
    return parts.joinToString(" · ").ifBlank { null }
}
