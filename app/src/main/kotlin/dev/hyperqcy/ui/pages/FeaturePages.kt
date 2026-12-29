package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ChoiceChips
import dev.hyperqcy.designsystem.FeatureEmblem
import dev.hyperqcy.designsystem.HqCardInset
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.protocol.DisconnectPowerOff
import dev.hyperqcy.protocol.GameConfig
import dev.hyperqcy.protocol.WearDetection
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

private val WEAR_ACTION_LABELS = listOf("Do nothing", "Pause / resume", "Stop playback")

/** What happens when the headset is taken off. */
fun LazyListScope.SettingsWearPage(
    wear: WearDetection?,
    onEnabled: (Boolean) -> Unit,
    onMusicAction: (Int) -> Unit,
    onAncAction: (Int) -> Unit,
    onToneEnable: (Boolean) -> Unit,
) {
    if (wear == null) {
        PageItem(key = "wear-empty") { NotReportedRow() }
        return
    }

    item(key = "wear-emblem") { FeatureEmblem(HqIcons.Wear, on = wear.enabled) }
    SettingsGroup(key = "wear-main") {
        SwitchPreference(
            title = "Auto play / pause",
            summary = "Pause music when you take an earbud out",
            icon = HqIcons.Wear,
            checked = wear.enabled,
            onCheckedChange = onEnabled,
        )
    }
    SettingsGroup(key = "wear-actions", title = "When you take it off") {
        OverlayDropdownPreference(
            items = WEAR_ACTION_LABELS,
            selectedIndex = wear.musicAction.coerceIn(0, WEAR_ACTION_LABELS.lastIndex),
            title = "Music action",
            icon = HqIcons.Music,
            onSelectedIndexChange = onMusicAction,
        )
        OverlayDropdownPreference(
            items = WEAR_ACTION_LABELS,
            selectedIndex = wear.ancAction.coerceIn(0, WEAR_ACTION_LABELS.lastIndex),
            title = "Noise control action",
            icon = HqIcons.NoiseCancel,
            onSelectedIndexChange = onAncAction,
        )
        val toneEnable = wear.toneEnable
        if (toneEnable != null) {
            SwitchPreference(
                title = "Prompt tone",
                summary = "Play a tone when the earbud is removed",
                icon = HqIcons.Volume,
                checked = toneEnable,
                onCheckedChange = onToneEnable,
            )
        }
    }
}

/** Resuming playback when an earbud goes back in, and how readily the sensor decides it has. */
fun LazyListScope.SettingsInEarPage(
    enabled: Boolean?,
    sensitivity: Int?,
    onEnabled: (Boolean) -> Unit,
    onSensitivity: (Int) -> Unit,
) {
    if (enabled == null && sensitivity == null) {
        PageItem(key = "inear-empty") { NotReportedRow() }
        return
    }

    item(key = "inear-emblem") { FeatureEmblem(HqIcons.Headset, on = enabled != false) }
    SettingsGroup(key = "inear-main") {
        if (enabled != null) {
            SwitchPreference(
                title = "In-ear detection",
                summary = "Resume playback when you put the earbud back in",
                icon = HqIcons.Wear,
                checked = enabled,
                onCheckedChange = onEnabled,
            )
        }
        if (sensitivity != null) {
            CommitSliderPreference(
                title = "Sensitivity",
                value = sensitivity.toFloat(),
                onCommit = { onSensitivity(it.toInt()) },
                valueRange = 0f..3f,
                valueText = { "${it.toInt()}" },
            )
        }
    }
}

/**
 * Game mode.
 *
 * With [gameConfig] this is the APK's panel type 112 (`GameModeConfigActivity`): a named master
 * switch plus a checkable row whose label is the panel's `follow` field. The H3S panel names it
 * "turn on the game sound effect too" and warns that toggling restarts the headset
 * (`popViewRules` targetCID 74).
 */
fun LazyListScope.SettingsGamePage(
    gameMode: Boolean?,
    gameConfig: GameConfig?,
    onGameMode: (Boolean) -> Unit,
    onGameConfig: (Boolean, Boolean) -> Unit,
    deviceName: String? = null,
) {
    (gameConfig?.enabled ?: gameMode)?.let { on ->
        item(key = "game-emblem") { FeatureEmblem(HqIcons.Game, on = on) }
    }
    if (gameConfig != null) {
        val soundEffect = isH3S(deviceName)
        SettingsGroup(key = "game-main") {
            WarningSwitchPreference(
                title = "Game mode",
                summary = "Reduces audio delay for games and video",
                icon = HqIcons.Game,
                checked = gameConfig.enabled,
                onCheckedChange = { onGameConfig(it, gameConfig.tipEnabled) },
                conflict = gameModeConflict(deviceName),
            )
            SwitchPreference(
                title = if (soundEffect) "Game sound effect" else "Second option",
                summary = if (soundEffect) {
                    "Turn on the game sound effect together with game mode"
                } else {
                    "Sent with game mode · the official app labels this from your headset's profile"
                },
                icon = HqIcons.Volume,
                checked = gameConfig.tipEnabled,
                onCheckedChange = { onGameConfig(gameConfig.enabled, it) },
            )
        }
    } else if (gameMode != null) {
        SettingsGroup(key = "game-main") {
            SwitchPreference(
                title = "Low-latency audio",
                summary = "Game mode · reduces delay for games and video",
                icon = HqIcons.Game,
                checked = gameMode,
                onCheckedChange = onGameMode,
            )
        }
    } else {
        PageItem(key = "game-empty") { NotReportedRow() }
    }
}

fun LazyListScope.SettingsSleepPage(
    sleepMode: Boolean?,
    onSleepMode: (Boolean) -> Unit,
) {
    if (sleepMode == null) {
        PageItem(key = "sleep-empty") { NotReportedRow() }
        return
    }
    item(key = "sleep-emblem") { FeatureEmblem(HqIcons.Moon, on = sleepMode) }
    SettingsGroup(key = "sleep-main") {
        SwitchPreference(
            title = "Sleep mode",
            summary = "Disable prompts and touch while you sleep",
            icon = HqIcons.Moon,
            checked = sleepMode,
            onCheckedChange = onSleepMode,
        )
    }
}

/** Wire minutes for each choice; 0xFFFF is the headset's "never". */
private val AUTO_POWER_OFF = listOf(
    0xFFFF to "Never", 5 to "5 min", 10 to "10 min", 15 to "15 min", 30 to "30 min", 60 to "60 min",
)

/** Command 31: the H3S panel names it "power off after disconnect" and offers these. */
private val DISCONNECT_POWER_OFF = listOf(
    DisconnectPowerOff.OFF to "Off", 5 to "5 min", 10 to "10 min", 30 to "30 min", 60 to "60 min",
)

fun LazyListScope.SettingsPowerPage(
    autoPowerOffMinutes: Int?,
    onAutoPowerOff: (Int) -> Unit,
    disconnectPowerOffMinutes: Int? = null,
    onDisconnectPowerOff: (Int) -> Unit = {},
) {
    if (autoPowerOffMinutes == null && disconnectPowerOffMinutes == null) {
        PageItem(key = "power-empty") { NotReportedRow() }
        return
    }
    if (autoPowerOffMinutes != null) {
        val minutes = if (autoPowerOffMinutes <= 0 || autoPowerOffMinutes >= 0xFFFF) 0xFFFF else autoPowerOffMinutes
        minutesChips("power-main", "Turn off when idle", AUTO_POWER_OFF, minutes, onAutoPowerOff)
    }
    if (disconnectPowerOffMinutes != null) {
        minutesChips(
            "power-disconnect",
            "Power off after disconnect",
            DISCONNECT_POWER_OFF,
            disconnectPowerOffMinutes,
            onDisconnectPowerOff,
        )
    }
}

/** A value outside the vendor's list gets its own chip, so the reported state is always shown. */
private fun LazyListScope.minutesChips(
    key: String,
    title: String,
    known: List<Pair<Int, String>>,
    minutes: Int,
    onSelect: (Int) -> Unit,
) {
    val choices = if (known.any { it.first == minutes }) known else known + (minutes to "$minutes min")
    SettingsGroup(key = key, title = title) {
        ChoiceChips(
            options = choices.map { it.second },
            selectedIndex = choices.indexOfFirst { it.first == minutes },
            onSelect = { index -> choices.getOrNull(index)?.let { onSelect(it.first) } },
            modifier = Modifier.fillMaxWidth().padding(horizontal = HqCardInset, vertical = 14.dp),
        )
    }
}

private const val LED_EFFECTS = 8

fun LazyListScope.SettingsLedPage(
    ledSwitch: Boolean?,
    ledEffectIndex: Int?,
    onLedSwitch: (Boolean) -> Unit,
    onLedEffect: (Int) -> Unit,
    onFlashlight: (Boolean) -> Unit,
) {
    if (ledSwitch == null && ledEffectIndex == null) {
        PageItem(key = "led-empty") { NotReportedRow() }
        return
    }

    item(key = "led-emblem") { FeatureEmblem(HqIcons.Light, on = ledSwitch != false) }
    if (ledSwitch != null) {
        SettingsGroup(key = "led-main") {
            SwitchPreference(
                title = "LED indicator",
                icon = HqIcons.Light,
                checked = ledSwitch,
                onCheckedChange = onLedSwitch,
            )
        }
    }
    if (ledEffectIndex != null) {
        SettingsGroup(key = "led-effect", title = "Light effect") {
            ChoiceChips(
                options = (1..LED_EFFECTS).map { "Effect $it" },
                selectedIndex = ledEffectIndex.coerceIn(0, LED_EFFECTS - 1),
                onSelect = onLedEffect,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HqCardInset, vertical = 14.dp),
            )
        }
    }

    PageItem(key = "led-find") {
        ActionButton(
            text = "Find my earbuds",
            onClick = { onFlashlight(true) },
            modifier = Modifier.fillMaxWidth(),
            icon = HqIcons.Search,
        )
        Note("Flash the earbud LEDs")
    }
}
