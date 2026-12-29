package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.ChoiceChips
import dev.hyperqcy.designsystem.HqCardInset
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.protocol.AiAncState
import dev.hyperqcy.protocol.Compactness
import dev.hyperqcy.protocol.HearHealth
import dev.hyperqcy.protocol.SingleValuePicker
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

private val ENV_ADAPTATION_LABELS = listOf("Off", "Weak", "Medium", "Strong")

/** The rarer features; every group appears only on a headset that reports it. */
fun LazyListScope.SettingsAdvancedPage(
    envAdaptation: Int?,
    hearHealth: HearHealth?,
    playMode: Int?,
    aiAnc: AiAncState?,
    aiPick: SingleValuePicker?,
    compactness: Compactness?,
    onEnvAdaptation: (Int) -> Unit,
    onPlayMode: (Int) -> Unit,
    onAiAncEnabled: (Boolean) -> Unit,
    onOpenAiAnc: () -> Unit,
    onAiPick: (enabled: Boolean, index: Int) -> Unit,
    onCompactnessEnable: (Boolean) -> Unit,
) {
    val reported = listOf<Any?>(envAdaptation, hearHealth, playMode, aiAnc, aiPick, compactness)
    if (reported.all { it == null }) {
        PageItem(key = "advanced-empty") { NotReportedRow() }
        return
    }

    if (envAdaptation != null) {
        SettingsGroup(key = "advanced-env", title = "Environmental adaptation") {
            val maxValue = maxOf(ENV_ADAPTATION_LABELS.lastIndex, envAdaptation.coerceIn(0, 0xFF))
            val choices = (0..maxValue).map { ENV_ADAPTATION_LABELS.getOrNull(it) ?: "Device value $it" }
            ChoiceChips(
                options = choices,
                selectedIndex = envAdaptation.coerceIn(0, maxValue),
                onSelect = onEnvAdaptation,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HqCardInset, vertical = 14.dp),
            )
        }
    }

    if (aiAnc != null) {
        SettingsGroup(key = "advanced-aianc", title = "AI noise cancellation") {
            val enabled = aiAnc.status != AiAncState.STATUS_DISABLED
            SwitchPreference(
                title = "AI noise cancellation",
                summary = if (enabled) {
                    "Adapts cancellation to the noise around you"
                } else {
                    "Off — fixed noise-control settings apply"
                },
                icon = HqIcons.Spark,
                checked = enabled,
                onCheckedChange = onAiAncEnabled,
            )
            ArrowPreference(
                title = "Noise cancellation settings",
                summary = aiAncActivityLabel(aiAnc),
                icon = HqIcons.NoiseCancel,
                onClick = onOpenAiAnc,
            )
        }
    }

    if (aiPick != null) {
        SettingsGroup(key = "advanced-aipick", title = "AI mode") {
            // Panel type 117 (`AIPickingActivity`): one switch plus one selected index.
            // The panel supplies both the command id and the option names, so the list
            // is not reproducible here — the switch is live and the choice is read-only.
            SwitchPreference(
                title = "AI mode",
                icon = HqIcons.Spark,
                checked = aiPick.enabled,
                onCheckedChange = { onAiPick(it, aiPick.index) },
            )
            ArrowPreference(title = "Selected option", value = "${aiPick.index + 1}")
        }
    }

    if (playMode != null || hearHealth != null) {
        SettingsGroup(key = "advanced-play", title = "Playback") {
            if (playMode != null) {
                val values = deviceModeValues(playMode)
                OverlayDropdownPreference(
                    items = deviceModeLabels(values),
                    selectedIndex = values.indexOf(playMode),
                    title = "Play mode",
                    summary = "The headset numbers these; it does not name them",
                    icon = HqIcons.Music,
                    onSelectedIndexChange = { index -> values.getOrNull(index)?.let(onPlayMode) },
                )
            }
            if (hearHealth != null) {
                ArrowPreference(
                    title = "Hearing health reading",
                    value = hearHealth.value.toString(),
                    icon = HqIcons.Volume,
                )
            }
        }
    }

    if (compactness != null) {
        SettingsGroup(key = "advanced-compactness", title = "Earbuds fitting check") {
            FitCheck(compactness, onCompactnessEnable)
        }
    }
}

@Composable
private fun FitCheck(reported: Compactness, onEnable: (Boolean) -> Unit) {
    var running by remember { mutableStateOf(false) }
    // A STATUS_RESULT report means the measurement finished; drop back to idle.
    LaunchedEffect(reported.status) {
        if (reported.status == Compactness.STATUS_RESULT) running = false
    }
    if (reported.status == Compactness.STATUS_RESULT) {
        ArrowPreference(title = "Left eartip", value = compactnessResultLabel(reported.leftResult))
        ArrowPreference(title = "Right eartip", value = compactnessResultLabel(reported.rightResult))
    }
    // APK `v2_compactness_info` and the `v2_compactness_tip1..3` marquee.
    Note(
        "Tap Start checking before wearing both earbuds. " +
            "Please keep the device still, test in a quiet environment, and don't talk.",
    )
    ActionButton(
        // APK `v2_compactness_start` / `v2_compactness_testing`.
        text = if (running) "Checking" else "Start checking",
        onClick = {
            running = !running
            onEnable(running)
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        style = if (running) ActionStyle.Quiet else ActionStyle.Primary,
        icon = HqIcons.Wear,
    )
}

/**
 * Eartip seal score, matching the APK's `txt_compactness_result0..3` exactly:
 * 3 → "Good Fit", 2 and 1 → "Poor Fit", anything else → "Test Failed".
 * (The Chinese resources split 1 and 2; the English ones collapse both to "Poor Fit".)
 */
private fun compactnessResultLabel(result: Int): String = when (result) {
    3 -> "Good Fit"
    2, 1 -> "Poor Fit"
    else -> "Test Failed"
}
