package dev.hyperqcy.ui.pages

import androidx.compose.foundation.lazy.LazyListScope
import dev.hyperqcy.automation.DeviceAutomation
import dev.hyperqcy.automation.SleepTimerOption
import dev.hyperqcy.automation.TIME_CHOICES
import dev.hyperqcy.automation.formatMinuteOfDay
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.ui.SettingsGroup
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SliderPreference
import dev.hyperqcy.designsystem.SwitchPreference

/**
 * Phone features: automation the app enforces itself.
 *
 * None of these rows needs anything from the headset's firmware, so they are offered for
 * every model — including headsets whose own firmware has no sleep mode or noise schedule.
 *
 * The sleep timer and the battery alert report through notifications, so turning one of them
 * on asks for the notification permission; while it is missing, a row says so.
 */
fun LazyListScope.SettingsAutomationPage(
    config: DeviceAutomation,
    deviceName: String,
    notificationsAllowed: Boolean,
    onRequestNotifications: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onConfig: (DeviceAutomation) -> Unit,
    onSaveProfile: () -> Unit,
    onClearProfile: () -> Unit,
) {
    if (!notificationsAllowed && (config.lowBatteryAlerts || config.sleepTimerMinutes > 0)) {
        SettingsGroup(key = "automation-notifications", title = "Permissions") {
            ArrowPreference(
                title = "Allow notifications",
                summary = "Alerts stay hidden until HyperQCY may post notifications",
                onClick = onOpenNotificationSettings,
            )
        }
    }

    SettingsGroup(key = "automation-sleep", title = "Sleep timer") {
        val options = SleepTimerOption.entries
        OverlayDropdownPreference(
            items = options.map { it.label },
            selectedIndex = options.indexOf(SleepTimerOption.forMinutes(config.sleepTimerMinutes)),
            title = "Disconnect when idle",
            summary = if (config.sleepTimerMinutes > 0) {
                "After ${config.sleepTimerMinutes} min without audio"
            } else {
                "Off"
            },
            onSelectedIndexChange = { index ->
                options.getOrNull(index)?.let {
                    if (it.minutes > 0 && !notificationsAllowed) onRequestNotifications()
                    onConfig(config.copy(sleepTimerMinutes = it.minutes))
                }
            },
        )
        ArrowPreference(
            title = "How it works",
            summary = "HyperQCY closes the connection after this long with no audio playing; " +
                "the headset then powers itself down. This needs no firmware support.",
            onClick = null,
            enabled = false,
        )
    }

    SettingsGroup(key = "automation-schedule", title = "Noise schedule") {
        SwitchPreference(
            title = "Use a schedule",
            summary = "Switch noise control at the window edges",
            checked = config.scheduleEnabled,
            onCheckedChange = { onConfig(config.copy(scheduleEnabled = it)) },
        )
        if (config.scheduleEnabled) {
            val times = TIME_CHOICES
            OverlayDropdownPreference(
                items = times.map { formatMinuteOfDay(it) },
                selectedIndex = times.indexOf(nearestTime(config.scheduleStartMinute)),
                title = "Starts",
                summary = formatMinuteOfDay(config.scheduleStartMinute),
                onSelectedIndexChange = { index ->
                    times.getOrNull(index)?.let {
                        onConfig(config.copy(scheduleStartMinute = it))
                    }
                },
            )
            OverlayDropdownPreference(
                items = times.map { formatMinuteOfDay(it) },
                selectedIndex = times.indexOf(nearestTime(config.scheduleEndMinute)),
                title = "Ends",
                summary = formatMinuteOfDay(config.scheduleEndMinute),
                onSelectedIndexChange = { index ->
                    times.getOrNull(index)?.let {
                        onConfig(config.copy(scheduleEndMinute = it))
                    }
                },
            )
            OverlayDropdownPreference(
                items = MODE_LABELS,
                selectedIndex = MODE_CHOICES.indexOf(config.scheduleInsideMode),
                title = "During the window",
                summary = MODE_LABELS[MODE_CHOICES.indexOf(config.scheduleInsideMode)],
                onSelectedIndexChange = { index ->
                    MODE_CHOICES.getOrNull(index)?.let {
                        onConfig(config.copy(scheduleInsideMode = it))
                    }
                },
            )
            OverlayDropdownPreference(
                items = MODE_LABELS,
                selectedIndex = MODE_CHOICES.indexOf(config.scheduleOutsideMode),
                title = "Outside the window",
                summary = MODE_LABELS[MODE_CHOICES.indexOf(config.scheduleOutsideMode)],
                onSelectedIndexChange = { index ->
                    MODE_CHOICES.getOrNull(index)?.let {
                        onConfig(config.copy(scheduleOutsideMode = it))
                    }
                },
            )
        }
    }

    SettingsGroup(key = "automation-battery", title = "Battery") {
        SwitchPreference(
            title = "Low battery alert",
            summary = "One notification when the headset gets low",
            checked = config.lowBatteryAlerts,
            onCheckedChange = {
                if (it && !notificationsAllowed) onRequestNotifications()
                onConfig(config.copy(lowBatteryAlerts = it))
            },
        )
        if (config.lowBatteryAlerts) {
            SliderPreference(
                title = "Alert at",
                value = config.lowBatteryThreshold.toFloat(),
                onValueChange = { onConfig(config.copy(lowBatteryThreshold = it.toInt())) },
                valueRange = 5f..50f,
                valueText = "${config.lowBatteryThreshold} %",
            )
        }
    }

    SettingsGroup(key = "automation-profile", title = "Profile for $deviceName") {
        SwitchPreference(
            title = "Reapply on connect",
            summary = config.profileSummary?.let { "Restores $it" }
                ?: "Save your current settings first",
            checked = config.applyProfileOnConnect,
            onCheckedChange = { onConfig(config.copy(applyProfileOnConnect = it)) },
        )
        ArrowPreference(
            title = "Save current settings",
            summary = config.profileSummary
                ?.let { "Saved: $it" }
                ?: "Captures noise mode, strength and equaliser preset",
            onClick = onSaveProfile,
        )
        if (config.hasProfile) {
            ArrowPreference(
                title = "Clear profile",
                summary = "Forgets the saved settings",
                onClick = onClearProfile,
            )
        }
    }
}

private val MODE_CHOICES = listOf(NoiseMode.ANC, NoiseMode.TRANSPARENCY, NoiseMode.OFF)
private val MODE_LABELS = listOf("Noise cancellation", "Transparency", "Off")

/** Timeline sliders and prefilled windows can carry minutes that are not on the half hour. */
private fun nearestTime(minuteOfDay: Int): Int =
    TIME_CHOICES.minBy { candidate ->
        val delta = kotlin.math.abs(candidate - minuteOfDay)
        minOf(delta, dev.hyperqcy.automation.MINUTES_PER_DAY - delta)
    }
