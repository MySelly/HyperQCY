package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.ChoiceChips
import dev.hyperqcy.designsystem.HeadsetIllustration
import dev.hyperqcy.designsystem.HqCardInset
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.ModeOption
import dev.hyperqcy.designsystem.ModeSelector
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.protocol.AncScene
import dev.hyperqcy.protocol.AncSetting
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

/**
 * Listening mode, and the noise cancellation settings while it is on. The drawing at the top
 * shows what the mode does: waves stop at the headset, or pass through it.
 */
fun LazyListScope.SettingsNoisePage(
    noiseMode: NoiseMode?,
    anc: AncSetting?,
    monitor: Boolean?,
    onMode: (NoiseMode) -> Unit,
    onScene: (AncScene) -> Unit,
    onLevel: (Int) -> Unit,
    onMonitor: (Boolean) -> Unit,
    available: Boolean = false,
    deviceName: String? = null,
) {
    if (noiseMode == null && anc == null && monitor == null && !available) {
        PageItem(key = "noise-empty") { NotReportedRow() }
        return
    }

    // A JieLi headset without a reported mode still takes these writes: the vendor app
    // always shows the three-mode switch, and the T13 ANC in particular never answers the
    // custom ANC read on some firmwares.
    if (noiseMode != null || available) {
        PageItem(key = "noise-mode") {
            HeadsetIllustration(
                shape = headsetShapeOf(deviceName, null),
                ambience = ambienceOf(noiseMode),
                modifier = Modifier.fillMaxWidth().height(190.dp).padding(bottom = 14.dp),
            )
            NoiseModeSelector(mode = noiseMode, onMode = onMode)
        }
    }

    val showAncSettings = noiseMode == NoiseMode.ANC ||
        (noiseMode == null && (anc != null || available))
    if (showAncSettings) {
        val current = anc ?: AncSetting(NoiseMode.ANC, level = 100)
        // The scene list is model-specific: the H3S panel's "Outdoor" occupies the id the H3
        // uses for "Indoor", and it has no "Noisy" scene at all.
        val scenes = AncScene.scenesFor(deviceName)
        val selectedScene = AncScene.fromSubScene(deviceName, current.subScene)
        SettingsGroup(key = "noise-scene", title = "Scene") {
            ChoiceChips(
                options = scenes.map { it.label },
                selectedIndex = scenes.indexOf(selectedScene),
                onSelect = { onScene(scenes[it]) },
                modifier = Modifier.padding(horizontal = HqCardInset, vertical = 14.dp),
            )
        }
        // H3S scenes take a 0..2 level and Adaptive/Anti-wind take none; other models keep
        // the 0..100 percentage.
        val levelMax = selectedScene?.let { AncScene.maxLevelFor(deviceName, it) } ?: 100
        if (levelMax in 1..4) {
            SettingsGroup(key = "noise-level", title = "Strength") {
                ModeSelector(
                    options = (0..levelMax).map { ModeOption("Level $it") },
                    selectedIndex = current.level.coerceIn(0, levelMax),
                    onSelect = onLevel,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        } else if (levelMax > 0) {
            SettingsGroup(key = "noise-level", title = "Strength") {
                CommitSliderPreference(
                    title = "Noise reduction",
                    value = current.level.coerceIn(0, levelMax).toFloat(),
                    onCommit = { onLevel(it.toInt()) },
                    valueRange = 0f..levelMax.toFloat(),
                    valueText = { if (anc == null) "Not reported" else "${it.toInt()}" },
                )
            }
        }
    }

    if (monitor != null) {
        SettingsGroup(key = "noise-monitor", title = "Transparency") {
            SwitchPreference(
                title = "Transparency monitor",
                summary = "Hear your surroundings without removing the earbuds",
                checked = monitor,
                onCheckedChange = onMonitor,
                icon = HqIcons.Transparency,
            )
        }
    }
}
