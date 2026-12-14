package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hyperqcy.protocol.AiAncState
import dev.hyperqcy.ui.SettingsGroup
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Button
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SliderPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.designsystem.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * AI ANC configuration (cmds 84 / 85 / 86 / 90, APK `AIAncStatusActivity` +
 * `AIAncConfigActivity`).
 *
 * The APK's UX contract is a preview session: op 1 enters when the screen opens,
 * op 2 applies on every picker / seek change, op 3 exits when the screen closes.
 * This page is that session — it enters and exits on its own and never exposes the
 * opcodes as buttons.
 *
 * Cmd 85 is the read-only factory table; cmd 86 is the live table and the only one
 * written. Save writes just the slots the user changed (`changeConfigList`); Reset
 * pushes every cmd-85 slot into cmd 86.
 *
 * Action names, environment names, and the noise-level range come from panel JSON
 * in the official app (`AIAncConfigBean.actionList` / `sceneList` / `AIAncMode`),
 * which is server-defined per device and not baked into the APK. HyperQCY therefore
 * derives its options from whatever the headset reported and labels them with honest
 * fallbacks instead of inventing ids.
 */
fun LazyListScope.SettingsAiAncPage(
    state: AiAncState?,
    defaults: List<AiAncState>?,
    configs: List<AiAncState>?,
    onEnabled: (Boolean) -> Unit,
    onApplyEntry: (AiAncState) -> Unit,
    onReset: () -> Unit,
    onEnterPreview: () -> Unit,
    onPreview: (mode: Int, subScene: Int, noiseValue: Int) -> Unit,
    onExitPreview: () -> Unit,
    onRefresh: () -> Unit,
) {
    if (state == null && configs == null) {
        SettingsGroup(key = "aianc") {
            NotReportedRow()
        }
        return
    }

    // The preview session emits no rows, so it rides inside whichever card is
    // actually on screen — never as its own empty card.
    if (state != null) {
        SettingsGroup(key = "aianc-status", title = "Earbud Status") {
            AiAncPreviewSession(onEnterPreview, onExitPreview, onRefresh)
            val enabled = state.status != AiAncState.STATUS_DISABLED
            SwitchPreference(
                title = "AI noise cancellation",
                summary = if (enabled) {
                    "Adapts cancellation to the noise around you"
                } else {
                    "Off — fixed noise-control settings apply"
                },
                checked = enabled,
                onCheckedChange = onEnabled,
            )
            ArrowPreference(
                title = "Activity Status",
                summary = aiAncActivityLabel(state),
                onClick = null,
                enabled = false,
            )
        }
    }

    val reported = configs.orEmpty()
    if (reported.isNotEmpty()) {
        SettingsGroup(key = "aianc-config", title = "Noise Cancellation Settings") {
            if (state == null) {
                AiAncPreviewSession(onEnterPreview, onExitPreview, onRefresh)
            }
            AiAncConfigSection(
                state = state,
                configs = reported,
                defaults = defaults,
                onApplyEntry = onApplyEntry,
                onReset = onReset,
                onPreview = onPreview,
            )
        }
    }
}

/**
 * Enters the device's AI ANC preview on open and exits it on close, matching
 * `AIAncConfigActivity.onCreate` / `onDestroy`. The APK also re-pulls 84 / 85 / 86
 * on resume; we do that here too so the screen starts from the device's table.
 */
@Composable
private fun AiAncPreviewSession(
    onEnterPreview: () -> Unit,
    onExitPreview: () -> Unit,
    onRefresh: () -> Unit,
) {
    LaunchedEffect(Unit) {
        onEnterPreview()
        onRefresh()
    }
    DisposableEffect(Unit) {
        onDispose { onExitPreview() }
    }
}

/**
 * Picker pair plus the noise slider and the Save / Reset buttons, all sharing one
 * dirty map so a slider change is what Save actually writes.
 *
 * One pick of `(status, noiseScene)` selects a config slot, exactly the APK's
 * `selectAction` / `selectScene` pair. Every change is previewed with op 2 and
 * upserted into the dirty map the way `previewAncConfig` feeds `changeConfigList`.
 */
@Composable
private fun AiAncConfigSection(
    state: AiAncState?,
    configs: List<AiAncState>,
    defaults: List<AiAncState>?,
    onApplyEntry: (AiAncState) -> Unit,
    onReset: () -> Unit,
    onPreview: (mode: Int, subScene: Int, noiseValue: Int) -> Unit,
) {
    val actions = remember(configs) { configs.map { it.status }.distinct().sorted() }
    val scenes = remember(configs) { configs.map { it.noiseScene }.distinct().sorted() }
    val dirty = remember(configs) { mutableStateMapOf<Pair<Int, Int>, AiAncState>() }

    val liveStatus = state?.status
    val liveScene = state?.noiseScene
    var selectedKey by remember(configs) {
        val liveMatches = liveStatus != null &&
            actions.contains(liveStatus) &&
            liveScene != null &&
            scenes.contains(liveScene)
        mutableStateOf(
            if (liveMatches) liveStatus to liveScene else actions.firstOrNull() to scenes.firstOrNull(),
        )
    }

    val selected = configs.firstOrNull {
        it.status == selectedKey.first && it.noiseScene == selectedKey.second
    } ?: configs.first()
    var noiseValue by remember(selected.status, selected.noiseScene) {
        mutableStateOf(selected.noiseValue.toFloat())
    }

    // The real range is panel-JSON `AIAncMode.minLevel`/`maxLevel`. Derive one from
    // the reported slots so the control is never narrower than the device's table;
    // `home_aianc_lev0` / `home_aianc_lev1` only name the Mild / Deep endpoints.
    val levelRange = remember(configs) {
        val observed = configs.map { it.noiseValue }
        val min = minOf(0, observed.minOrNull() ?: 0)
        val max = maxOf(2, observed.maxOrNull() ?: 2)
        min.toFloat()..max.toFloat()
    }

    OverlayDropdownPreference(
        items = actions.map { actionLabel(it) },
        selectedIndex = actions.indexOf(selected.status).coerceAtLeast(0),
        title = "Activity Status",
        summary = "Currently Using: " + actionLabel(selected.status),
        onSelectedIndexChange = { index ->
            val next = actions.getOrNull(index) ?: return@OverlayDropdownPreference
            selectedKey = next to selectedKey.second
        },
    )

    OverlayDropdownPreference(
        items = scenes.map { sceneLabel(it) },
        selectedIndex = scenes.indexOf(selected.noiseScene).coerceAtLeast(0),
        title = "Environment",
        summary = sceneLabel(selected.noiseScene),
        onSelectedIndexChange = { index ->
            val next = scenes.getOrNull(index) ?: return@OverlayDropdownPreference
            selectedKey = selectedKey.first to next
        },
    )

    SliderPreference(
        value = noiseValue,
        onValueChange = { noiseValue = it },
        onValueChangeFinished = {
            val next = selected.copy(noiseValue = noiseValue.toInt())
            dirty[selected.status to selected.noiseScene] = next
            onApplyEntry(next)
            onPreview(next.mode, next.subScene, next.noiseValue)
        },
        title = "Ambient Noise Level",
        summary = "Mild to Deep",
        valueText = noiseValue.toInt().toString(),
        valueRange = levelRange,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = {
                dirty.values.forEach(onApplyEntry)
                dirty.clear()
            },
            enabled = dirty.isNotEmpty(),
            modifier = Modifier.weight(1f),
        ) {
            Text(text = "Save", style = MiuixTheme.textStyles.button)
        }
        Button(
            onClick = {
                dirty.clear()
                onReset()
            },
            // Reset writes every cmd-85 default slot into cmd 86; without a
            // reported default table there is nothing to push.
            enabled = !defaults.isNullOrEmpty(),
            modifier = Modifier.weight(1f),
        ) {
            // APK `home_aianc_defset`.
            Text(text = "Default Settings", style = MiuixTheme.textStyles.button)
        }
    }
    Text(
        // APK `home_aianc_deftip`.
        text = "Re-enabling this will reset the earbuds to default settings.",
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Live status readout, using the APK's own English strings. */
fun aiAncActivityLabel(state: AiAncState): String = when (state.status) {
    AiAncState.STATUS_LEARNING ->
        // APK `anc_adapting`.
        "Adaptive process is proceeding, please wait"

    AiAncState.STATUS_DISABLED -> "Off"

    // `home_aianc_state` = "Activity Status"; the names themselves are panel JSON.
    else -> "Activity ${state.status}"
}

/** Fallback for a config slot's action id — the real name is panel JSON. */
private fun actionLabel(status: Int): String = when (status) {
    AiAncState.STATUS_LEARNING -> "Adaptive"
    AiAncState.STATUS_DISABLED -> "Off"
    else -> "Activity $status"
}

/** Fallback for a config slot's environment id — the real name is panel JSON. */
private fun sceneLabel(noiseScene: Int): String = "Environment $noiseScene"