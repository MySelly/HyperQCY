package dev.hyperqcy.ui.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.Card
import dev.hyperqcy.designsystem.ChoiceChips
import dev.hyperqcy.designsystem.HqCardInset
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.ModeOption
import dev.hyperqcy.designsystem.ModeSelector
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.ambienceTint
import dev.hyperqcy.protocol.AncScene
import dev.hyperqcy.protocol.AncSetting
import dev.hyperqcy.protocol.NoiseMode

/** The listening modes in the order the headset cycles through them. */
internal val NoiseModeOptions = listOf(
    NoiseMode.ANC to ModeOption("ANC", HqIcons.NoiseCancel),
    NoiseMode.OFF to ModeOption("Off", HqIcons.Off),
    NoiseMode.TRANSPARENCY to ModeOption("Transparency", HqIcons.Transparency),
)

@Composable
internal fun NoiseModeSelector(mode: NoiseMode?, onMode: (NoiseMode) -> Unit, modifier: Modifier = Modifier) {
    ModeSelector(
        options = NoiseModeOptions.map { it.second },
        selectedIndex = NoiseModeOptions.indexOfFirst { it.first == mode },
        onSelect = { onMode(NoiseModeOptions[it].first) },
        modifier = modifier,
        tint = ambienceTint(ambienceOf(mode)),
    )
}

/** Whether there is anything about noise to show: something reported, or a transport known to have it. */
internal val HomeState.hasNoiseControl: Boolean
    get() = noiseMode != null || anc != null || monitor != null || assumesNoiseAndSound

/**
 * Listening mode, and everything that belongs to it, in one place: while noise cancelling is on,
 * the kind and the strength open under the switch.
 */
@Composable
internal fun NoiseCard(state: HomeState, actions: HomeActions) {
    // A JieLi headset without a reported mode still takes these writes: the vendor app
    // always shows the three-mode switch, and the T13 ANC in particular never answers the
    // custom ANC read on some firmwares.
    val hasModes = state.noiseMode != null || state.assumesNoiseAndSound
    val showAnc = state.noiseMode == NoiseMode.ANC ||
        (state.noiseMode == null && (state.anc != null || state.assumesNoiseAndSound))
    val still = LocalReducedMotion.current
    Card(
        insideMargin = PaddingValues(vertical = 12.dp),
        modifier = Modifier.padding(bottom = 12.dp),
    ) {
        if (hasModes) {
            NoiseModeSelector(
                mode = state.noiseMode,
                onMode = actions.onNoiseMode,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        AnimatedVisibility(
            visible = showAnc,
            enter = if (still) EnterTransition.None else expandVertically() + fadeIn(),
            exit = if (still) ExitTransition.None else shrinkVertically() + fadeOut(),
        ) {
            AncControls(state.anc, state.deviceName, actions.onAncScene, actions.onAncLevel)
        }
        if (state.monitor != null) {
            Spacer(Modifier.height(4.dp))
            SwitchPreference(
                title = "Transparency monitor",
                summary = "Hear your surroundings without removing the earbuds",
                checked = state.monitor,
                onCheckedChange = actions.onMonitor,
            )
        }
    }
}

@Composable
private fun AncControls(
    anc: AncSetting?,
    deviceName: String?,
    onScene: (AncScene) -> Unit,
    onLevel: (Int) -> Unit,
) {
    val current = anc ?: AncSetting(NoiseMode.ANC, level = 100)
    // The scene list is model-specific: the H3S panel's "Outdoor" occupies the id the H3
    // uses for "Indoor", and it has no "Noisy" scene at all.
    val scenes = AncScene.scenesFor(deviceName)
    val selected = AncScene.fromSubScene(deviceName, current.subScene)
    // H3S scenes take a 0..2 level and Adaptive/Anti-wind take none; other models keep
    // the 0..100 percentage.
    val levelMax = selected?.let { AncScene.maxLevelFor(deviceName, it) } ?: 100
    Column {
        Caption("Scene")
        ChoiceChips(
            options = scenes.map { it.label },
            selectedIndex = scenes.indexOf(selected),
            onSelect = { onScene(scenes[it]) },
            modifier = Modifier.padding(horizontal = HqCardInset),
        )
        if (levelMax in 1..4) {
            Caption("Strength")
            ModeSelector(
                options = (0..levelMax).map { ModeOption("Level $it") },
                selectedIndex = current.level.coerceIn(0, levelMax),
                onSelect = onLevel,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        } else if (levelMax > 0) {
            Spacer(Modifier.height(6.dp))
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

@Composable
private fun Caption(text: String) {
    Text(
        text = text,
        color = ZeroTheme.colors.contentMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = HqCardInset, end = HqCardInset, top = 14.dp, bottom = 8.dp),
    )
}
