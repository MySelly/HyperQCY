package dev.hyperqcy.ui.pages

import androidx.compose.foundation.lazy.LazyListScope
import dev.hyperqcy.automation.SituationSettings
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.monitor.noiseModeLabel
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.ui.SettingsGroup

private val MODES = listOf(NoiseMode.ANC, NoiseMode.TRANSPARENCY, NoiseMode.OFF)

/** Noise modes that follow calls and steps. */
internal fun LazyListScope.SettingsSituationsPage(
    settings: SituationSettings,
    hasStepSensor: Boolean,
    onChange: (SituationSettings) -> Unit,
    /** Turning it on may first have to ask for the permission. */
    onFollowMotion: (Boolean) -> Unit,
) {
    SettingsGroup(key = "situations-calls", title = "Calls") {
        val modes = listOf(null) + MODES
        OverlayDropdownPreference(
            title = "During a call",
            summary = "The mode from before comes back when the call ends",
            icon = HqIcons.Phone,
            items = modes.map { it?.let(::noiseModeLabel) ?: "Leave as it is" },
            selectedIndex = modes.indexOf(settings.callMode).coerceAtLeast(0),
            onSelectedIndexChange = { onChange(settings.copy(callMode = modes[it])) },
        )
        Note("Works for phone calls and for calls in apps such as WhatsApp or Teams.")
    }
    SettingsGroup(key = "situations-motion", title = "Walking") {
        SwitchPreference(
            title = "Follow my steps",
            summary = if (hasStepSensor) {
                "Changes the mode when you walk and when you stop"
            } else {
                "This phone has no step sensor"
            },
            icon = HqIcons.Place,
            enabled = hasStepSensor,
            checked = settings.followMotion && hasStepSensor,
            onCheckedChange = onFollowMotion,
        )
        if (settings.followMotion && hasStepSensor) {
            OverlayDropdownPreference(
                title = "While walking",
                icon = HqIcons.Transparency,
                items = MODES.map(::noiseModeLabel),
                selectedIndex = MODES.indexOf(settings.walkingMode).coerceAtLeast(0),
                onSelectedIndexChange = { onChange(settings.copy(walkingMode = MODES[it])) },
            )
            val still = listOf(null) + MODES
            OverlayDropdownPreference(
                title = "After stopping",
                icon = HqIcons.NoiseCancel,
                items = still.map { it?.let(::noiseModeLabel) ?: "The mode from before" },
                selectedIndex = still.indexOf(settings.stillMode).coerceAtLeast(0),
                onSelectedIndexChange = { onChange(settings.copy(stillMode = still[it])) },
            )
        }
        Note(
            "The mode changes after about ten steps, and again after a minute without any. A " +
                "mode you choose yourself on the way stays when the walk ends. Steps are only counted " +
                "while the headset is connected and never leave the phone.",
        )
    }
}

/** What the home page says of it. */
internal fun SituationSettings.summary(): String = listOfNotNull(
    callMode?.let { "Calls" },
    "Walking".takeIf { followMotion },
).joinToString(" · ").ifEmpty { "Off" }
