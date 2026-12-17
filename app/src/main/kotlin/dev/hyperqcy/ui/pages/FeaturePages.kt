package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.hyperqcy.BuildConfig
import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.protocol.AiAncState
import dev.hyperqcy.protocol.AncScene
import dev.hyperqcy.protocol.AncSetting
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.DisconnectPowerOff
import dev.hyperqcy.protocol.Compactness
import dev.hyperqcy.protocol.EqCurveBand
import dev.hyperqcy.protocol.EqPanelPresets
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.EqPresetCurve
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.GameConfig
import dev.hyperqcy.protocol.HearHealth
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.PromptLanguage
import dev.hyperqcy.protocol.SharedEq
import dev.hyperqcy.protocol.SingleValuePicker
import dev.hyperqcy.protocol.TouchAction
import dev.hyperqcy.protocol.TouchGesture
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.protocol.WearDetection
import dev.hyperqcy.protocol.asCurve
import dev.hyperqcy.ui.SettingsGroup
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Button
import dev.hyperqcy.designsystem.OverlayDialog
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.RadioButtonPreference
import dev.hyperqcy.designsystem.SliderPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

// ---------------------------------------------------------------------------
// Shared rows
// ---------------------------------------------------------------------------

/** Placeholder shown when a page has no reported feature at all. */
@Composable
fun NotReportedRow() {
    ArrowPreference(
        title = "Not reported",
        summary = "This headset has not exposed this feature yet",
        onClick = null,
        enabled = false,
    )
}

/**
 * A slider that writes to the headset once, when the drag ends.
 *
 * [SliderPreference] reports every dragged pixel through `onValueChange`. Forwarding those
 * straight to the device sent dozens of writes a second, and each one raised and cleared the
 * "Applying…" state, so the whole screen strobed while a value was dragged. This keeps the
 * drag in local state — the thumb and [valueText] follow the finger — and calls [onCommit]
 * once on release. The committed value is held until the reported one catches up (or for a
 * short grace period, if the headset never echoes it), so the thumb does not jump back while
 * the write is still in flight.
 */
@Composable
private fun CommitSliderPreference(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onCommit: (Float) -> Unit,
    valueText: (Float) -> String,
    enabled: Boolean = true,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var pending by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(value, pending) {
        val held = pending ?: return@LaunchedEffect
        if (abs(value - held) < 0.001f) {
            pending = null
            return@LaunchedEffect
        }
        delay(700)
        if (pending == held) pending = null
    }
    val shown = drag ?: pending ?: value
    SliderPreference(
        title = title,
        value = shown,
        onValueChange = { drag = it },
        onValueChangeFinished = {
            val committed = drag
            drag = null
            if (committed != null) {
                pending = committed
                onCommit(committed)
            }
        },
        valueRange = valueRange,
        valueText = valueText(shown),
        enabled = enabled,
    )
}

/**
 * Destructive action row that asks for confirmation first, the way HyperOS
 * Settings handles factory reset and similar.
 */
@Composable
fun ConfirmPreferenceRow(
    title: String,
    summary: String,
    confirmTitle: String,
    confirmBody: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    ArrowPreference(
        title = title,
        summary = summary,
        onClick = { show = true },
    )
    OverlayDialog(
        show = show,
        title = confirmTitle,
        summary = confirmBody,
        onDismissRequest = { show = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    show = false
                    onConfirm()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = confirmLabel, style = MiuixTheme.textStyles.button)
            }
            Button(
                onClick = { show = false },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "Cancel", style = MiuixTheme.textStyles.button)
            }
        }
    }
}

/**
 * Switch row that warns before turning a setting on when it conflicts with another
 * feature (for example Multipoint turning LDAC off).
 */
@Composable
private fun WarningSwitchPreference(
    title: String,
    summary: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    warning: String? = null,
    warningOnEnable: Boolean = true,
    warningOnDisable: Boolean = false,
    confirmLabel: String = "Turn on",
) {
    var showWarning by remember { mutableStateOf(false) }
    SwitchPreference(
        title = title,
        summary = summary,
        checked = checked,
        onCheckedChange = { next ->
            if (warning != null && ((next && warningOnEnable) || (!next && warningOnDisable))) {
                showWarning = true
            } else {
                onCheckedChange(next)
            }
        },
    )
    if (showWarning) {
        OverlayDialog(
            show = true,
            title = title,
            summary = warning,
            onDismissRequest = { showWarning = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        showWarning = false
                        onCheckedChange(true)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = confirmLabel, style = MiuixTheme.textStyles.button)
                }
                Button(
                    onClick = { showWarning = false },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Cancel", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/** Pair-name editor: an arrow row that opens a text dialog. */
@Composable
fun PairNameEditorRow(
    currentName: String?,
    onCommit: (String) -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    var draft by remember(currentName) { mutableStateOf(currentName ?: "QCY") }
    ArrowPreference(
        title = "Pair name",
        summary = currentName ?: "Not reported",
        onClick = { show = true },
        enabled = currentName != null,
    )
    OverlayDialog(
        show = show,
        title = "Rename headset",
        summary = "This is the name other devices see while pairing",
        onDismissRequest = { show = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = draft,
                onValueChange = { draft = it },
                label = "Device name",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        show = false
                        onCommit(draft.trim().ifEmpty { currentName ?: "QCY" })
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "OK", style = MiuixTheme.textStyles.button)
                }
                Button(
                    onClick = { show = false },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Cancel", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Noise cancellation
// ---------------------------------------------------------------------------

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
        SettingsGroup(key = "noise-empty") { NotReportedRow() }
        return
    }

    // A JieLi headset without a reported mode still takes these writes: the vendor app
    // always shows the three-mode switch, and the T13 ANC in particular never answers the
    // custom ANC read on some firmwares.
    if (noiseMode != null || available) {
        SettingsGroup(key = "noise-mode", title = "Mode") {
            RadioButtonPreference(
                title = "Off",
                selected = noiseMode == NoiseMode.OFF,
                onClick = { onMode(NoiseMode.OFF) },
            )
            RadioButtonPreference(
                title = "Noise cancellation",
                selected = noiseMode == NoiseMode.ANC,
                onClick = { onMode(NoiseMode.ANC) },
            )
            RadioButtonPreference(
                title = "Transparency",
                selected = noiseMode == NoiseMode.TRANSPARENCY,
                onClick = { onMode(NoiseMode.TRANSPARENCY) },
            )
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
            for (scene in scenes) {
                RadioButtonPreference(
                    title = scene.label,
                    selected = selectedScene == scene,
                    onClick = { onScene(scene) },
                )
            }
        }
        // H3S scenes take a 0..2 level and Adaptive/Anti-wind take none; other models keep
        // the 0..100 percentage.
        val levelMax = selectedScene?.let { AncScene.maxLevelFor(deviceName, it) } ?: 100
        if (levelMax > 0) {
            SettingsGroup(key = "noise-level", title = "Strength") {
                CommitSliderPreference(
                    title = "Noise reduction",
                    value = current.level.coerceIn(0, levelMax).toFloat(),
                    onCommit = { onLevel(it.toInt()) },
                    valueRange = 0f..levelMax.toFloat(),
                    valueText = { "${it.toInt()}" + if (anc == null) " (not reported)" else "" },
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
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Sound / Equaliser
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsSoundPage(
    eq: EqSettings?,
    eqLeft: EqSettings?,
    eqRight: EqSettings?,
    earLeftSelected: Boolean,
    onSelectEar: (Boolean) -> Unit,
    onPreset: (EqSettings, Int) -> Unit,
    onBand: (EqSettings, Int, Int) -> Unit,
    onMasterGain: (EqSettings, Int) -> Unit,
    onReset: (EqSettings) -> Unit,
    classicEq: ClassicEqualizer? = null,
    available: Boolean = false,
    classicMasterGain: Int = 0,
    onClassicPreset: (Int) -> Unit = {},
    onClassicBand: (Int, Int, List<Int>?) -> Unit = { _, _, _ -> },
    onClassicMasterGain: (Int) -> Unit = {},
    onClassicReset: () -> Unit = {},
    onImportEq: (SharedEq) -> Unit = {},
    onOpenAutoEq: () -> Unit = {},
    deviceName: String? = null,
    onPanelEq: (EqSettings) -> Unit = {},
    oldEqSliders: Boolean = false,
    onOldEqSliders: (Boolean) -> Unit = {},
) {
    SettingsGroup(key = "sound-layout", title = "Equaliser layout") {
        SwitchPreference(
            title = "Old EQ design",
            summary = "Use rows of horizontal sliders instead of the side-by-side board",
            checked = oldEqSliders,
            onCheckedChange = onOldEqSliders,
        )
    }

    // Offered on every model: AutoEQ fits whichever equaliser the headset reports, and on a
    // model that reports none it explains that instead of writing blindly.
    SettingsGroup(key = "sound-autoeq", title = "Correction") {
        ArrowPreference(
            title = "AutoEQ",
            summary = "Correction profiles from measured QCY models",
            onClick = onOpenAutoEq,
        )
    }

    val perEar = eqLeft != null && eqRight != null
    val active: EqSettings? = when {
        perEar -> if (earLeftSelected) eqLeft else eqRight
        else -> eq ?: eqLeft ?: eqRight
    }
    if (active == null) {
        // Models without a panel-defined parametric EQ — the T13 ANC among them — keep their
        // curve in the JieLi SDK equaliser instead, which is what we render here.
        if (classicEq != null || available) {
            classicEqualizerSection(
                eq = classicEq ?: ClassicEqualizer.flat(),
                deviceName = deviceName,
                masterGain = classicMasterGain,
                onPreset = onClassicPreset,
                onBand = onClassicBand,
                onMasterGain = onClassicMasterGain,
                onReset = onClassicReset,
                onImportEq = onImportEq,
                oldEqSliders = oldEqSliders,
            )
        } else {
            SettingsGroup(key = "sound-empty") { NotReportedRow() }
        }
        return
    }

    if (perEar) {
        SettingsGroup(key = "sound-ear", title = "Equaliser target") {
            OverlayDropdownPreference(
                items = listOf("Left ear", "Right ear"),
                selectedIndex = if (earLeftSelected) 0 else 1,
                title = "Ear",
                summary = if (earLeftSelected) "Left ear" else "Right ear",
                onSelectedIndexChange = { onSelectEar(it == 0) },
            )
        }
    }

    SettingsGroup(key = "sound-preset", title = "Equaliser") {
        // The H3S numbers its presets from 1 and lists four more than the older panels.
        val modelPresets = remember(deviceName) { EqPreset.presetsFor(deviceName) }
        val presets = remember(active.index, modelPresets) {
            val known = modelPresets.map { it.name }
            val current = EqPreset.fromIndex(deviceName, active.index).name
            if (current in known) known else known + current
        }
        val selectedIndex = remember(active.index, presets) {
            presets.indexOf(EqPreset.fromIndex(deviceName, active.index).name).coerceAtLeast(0)
        }
        var pendingSpatial by remember { mutableStateOf(false) }
        OverlayDropdownPreference(
            items = presets,
            selectedIndex = selectedIndex,
            title = "Preset",
            summary = EqPreset.fromIndex(deviceName, active.index).name,
            onSelectedIndexChange = { index ->
                val name = presets.getOrNull(index) ?: return@OverlayDropdownPreference
                val preset = modelPresets.firstOrNull { it.name == name }
                    ?: EqPreset.fromIndex(deviceName, active.index)
                if (name == "Spatial Sound" && preset.index != (active.index and 0xFF)) {
                    pendingSpatial = true
                } else {
                    onPreset(active, preset.index)
                }
            },
        )
        if (pendingSpatial) {
            OverlayDialog(
                show = true,
                title = "Spatial Sound",
                summary = "Selecting Spatial Sound restarts the headset and turns LDAC off.",
                onDismissRequest = { pendingSpatial = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            pendingSpatial = false
                            modelPresets.firstOrNull { it.name == "Spatial Sound" }
                                ?.let { onPreset(active, it.index) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = "Apply", style = MiuixTheme.textStyles.button)
                    }
                    Button(
                        onClick = { pendingSpatial = false },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = "Cancel", style = MiuixTheme.textStyles.button)
                    }
                }
            }
        }
        CommitSliderPreference(
            title = "Master gain",
            value = active.masterGainCentiDb / 100f,
            onCommit = { onMasterGain(active, (it * 100).toInt().coerceIn(-1270, 1270)) },
            valueRange = -12.7f..12.7f,
            valueText = { "%.1f dB".format(it) },
        )
    }

    if (EqPreset.presetsFor(deviceName).any { it.name == "Spatial Sound" }) {
        SettingsGroup(key = "sound-spatial-warning") {
            ArrowPreference(
                title = "Spatial Sound and LDAC",
                summary = "They cannot be on at the same time. Selecting Spatial Sound " +
                    "restarts the headset and turns LDAC off.",
                onClick = null,
                enabled = false,
            )
        }
    }

    // A preset's shape lives on the headset, and the readback only carries the index, so the
    // chart draws the curve the vendor panel publishes for that preset. On the user curve the
    // reported curve is drawn instead.
    val panelPreset = if ((active.index and 0xFF) == EqPreset.CUSTOM_INDEX) {
        null
    } else {
        EqPanelPresets.curveFor(deviceName, active.index)
    }
    val previewCurve: EqPresetCurve? = panelPreset
        ?: active.takeIf { it.bands.isNotEmpty() }?.asCurve()
    if (previewCurve != null) {
        SettingsGroup(key = "sound-curve", title = "Curve preview") {
            EqCurveChart(
                caption = if (panelPreset != null) {
                    panelPreset.name + " · vendor preset curve"
                } else {
                    "User curve reported by the headset"
                },
                bands = previewCurve.bands,
                responseDb = previewCurve::responseDb,
                rangeDb = 8f,
            )
        }
    }

    if (active.bands.isNotEmpty()) {
        SettingsGroup(key = "sound-bands", title = "Frequency bands") {
            if (oldEqSliders) {
                active.bands.forEachIndexed { index, band ->
                    CommitSliderPreference(
                        title = "${band.frequencyHz} Hz",
                        value = band.gainCentiDb / 100f,
                        onCommit = { onBand(active, index, (it * 100).toInt()) },
                        valueRange = -12.7f..12.7f,
                        valueText = { "%.1f dB".format(it) },
                    )
                }
            } else {
                EqBandsBoard(
                    bands = active.bands.map { EqBandValue(it.frequencyHz, it.gainCentiDb / 100f) },
                    range = -12.7f..12.7f,
                    step = 0.1f,
                    onCommit = { index, db -> onBand(active, index, (db * 100).toInt()) },
                )
            }
        }
    }

    // The H3 panel exposes a ten-band parametric grid while most presets report seven bands.
    // Offer to lift the reported curve onto the panel's full grid so every band is editable.
    val panelLayout = EqPanelPresets.layoutFor(deviceName)
    if (panelLayout != null) {
        val reportedHz = active.bands.map { it.frequencyHz }
        val onLayout = reportedHz == panelLayout.map { it.frequencyHz }
        if (!onLayout) {
            SettingsGroup(key = "sound-panel-layout", title = "Panel layout") {
                ArrowPreference(
                    title = "Use the 10-band parametric curve",
                    summary = "Rewrites this curve on the panel's 55 Hz – 22 kHz grid, adding " +
                        "the bands the current preset does not expose",
                    onClick = { onPanelEq(active) },
                )
            }
        }
    }

    val shareCurve = if ((active.index and 0xFF) == EqPreset.CUSTOM_INDEX) {
        active.takeIf { it.bands.isNotEmpty() }?.asCurve()
    } else {
        panelPreset ?: active.takeIf { it.bands.isNotEmpty() }?.asCurve()
    }
    val sharedEq = shareCurve?.let { SharedEq.fromCurve(it, deviceName) }
    EqShareGroup(shared = sharedEq, onImport = onImportEq)

    SettingsGroup(key = "sound-reset") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = { onReset(active) },
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "Reset equaliser", style = MiuixTheme.textStyles.button)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Touch controls / buttons
// ---------------------------------------------------------------------------

/**
 * Ten-band graphic equaliser editor for [ClassicEqualizer].
 *
 * The SDK reports a preset index plus a curve. A preset selection is written as the index
 * with every band filled ([ClassicEqualizer.PRESET_GAIN_FILL]); moving a slider writes the
 * user curve (`-1`) with the band gains, which is exactly the vendor app's behaviour.
 *
 * A preset answer carries no usable curve, so the vendor panel's `sys_eq` table for
 * [deviceName] supplies both the preview and the gains a first edit starts from.
 */
private fun classicGainLimitDb(deviceName: String?): Int =
    if (deviceName.orEmpty().contains("t13", ignoreCase = true)) 6 else ClassicEqualizer.GAIN_LIMIT_DB

private fun LazyListScope.classicEqualizerSection(
    eq: ClassicEqualizer,
    deviceName: String?,
    masterGain: Int,
    onPreset: (Int) -> Unit,
    onBand: (Int, Int, List<Int>?) -> Unit,
    onMasterGain: (Int) -> Unit,
    onReset: () -> Unit,
    onImportEq: (SharedEq) -> Unit,
    oldEqSliders: Boolean,
) {
    val gainLimit = classicGainLimitDb(deviceName)
    val customSelected = eq.isCustom
    val reportedMode = eq.mode and 0xFF
    // Preset slots are model-defined and never enumerated by the SDK; offer the labelled
    // conventional slots plus any higher index the headset actually reported.
    val presetCount = maxOf(
        ClassicEqualizer.PRESET_LABELS.size,
        if (customSelected) 0 else reportedMode + 1,
    )
    val selectedIndex = if (customSelected) 0 else reportedMode + 1

    SettingsGroup(key = "sound-preset", title = "Equaliser") {
        val items = remember(presetCount) {
            listOf("Custom curve") + (0 until presetCount).map { ClassicEqualizer.presetLabel(it) }
        }
        OverlayDropdownPreference(
            items = items,
            selectedIndex = selectedIndex,
            title = "Preset",
            summary = items.getOrNull(selectedIndex) ?: "Custom curve",
            onSelectedIndexChange = { index ->
                // Index 0 is the user curve; the session writes a flat curve when no custom
                // curve is known yet instead of sending the preset filler with mode -1.
                onPreset(if (index <= 0) ClassicEqualizer.MODE_CUSTOM else index - 1)
            },
        )
        CommitSliderPreference(
            title = "Master gain",
            value = masterGain.coerceIn(-gainLimit, gainLimit).toFloat(),
            onCommit = { onMasterGain(it.roundToInt().coerceIn(-gainLimit, gainLimit)) },
            valueRange = -gainLimit.toFloat()..gainLimit.toFloat(),
            valueText = { db ->
                val rounded = db.roundToInt()
                if (rounded > 0) "+$rounded dB" else "$rounded dB"
            },
        )
    }

    val panelPreset = if (customSelected) {
        null
    } else {
        EqPanelPresets.curveFor(deviceName, reportedMode)
    }
    val displayGains: List<Int> = when {
        // A preset answer is filler; the panel's table is the curve the preset actually is.
        panelPreset != null -> {
            val gains = panelPreset.bands.take(ClassicEqualizer.BAND_COUNT)
                .map { it.gainDb.roundToInt() }
            if (gains.size == ClassicEqualizer.BAND_COUNT) {
                gains
            } else {
                List(ClassicEqualizer.BAND_COUNT) { 0 }
            }
        }
        eq.isPresetFill -> List(ClassicEqualizer.BAND_COUNT) { 0 }
        else -> eq.gains
    }

    val previewCurve: EqPresetCurve? = when {
        panelPreset != null -> panelPreset
        !eq.isPresetFill -> EqPresetCurve(
            name = "Current curve",
            bands = ClassicEqualizer.BAND_FREQUENCIES_HZ.indices.map { index ->
                EqCurveBand(ClassicEqualizer.BAND_FREQUENCIES_HZ[index], eq.gains[index].toFloat())
            },
        )
        else -> null
    }
    if (previewCurve != null) {
        SettingsGroup(key = "sound-curve", title = "Curve preview") {
            EqCurveChart(
                caption = if (panelPreset != null) {
                    panelPreset.name + " · vendor preset curve"
                } else {
                    "User curve reported by the headset"
                },
                bands = previewCurve.bands,
                responseDb = previewCurve::responseDb,
                rangeDb = ClassicEqualizer.GAIN_LIMIT_DB.toFloat(),
            )
        }
    }

    SettingsGroup(key = "sound-bands", title = "Frequency bands") {
        if (!customSelected) {
            ArrowPreference(
                title = "Preset curve",
                summary = if (panelPreset != null) {
                    "This is the panel's curve; move a slider to edit it as a custom curve"
                } else {
                    "Move a slider to create a custom curve"
                },
                onClick = null,
                enabled = false,
            )
        }
        if (oldEqSliders) {
            ClassicEqualizer.BAND_FREQUENCIES_HZ.forEachIndexed { index, hz ->
                val gain = displayGains[index]
                CommitSliderPreference(
                    title = if (hz >= 1_000) "${hz / 1_000} kHz" else "$hz Hz",
                    value = gain.toFloat(),
                    onCommit = { onBand(
                        index,
                        it.roundToInt().coerceIn(-gainLimit, gainLimit),
                        displayGains,
                    ) },
                    valueRange = -gainLimit.toFloat()..gainLimit.toFloat(),
                    valueText = { "${it.toInt()} dB" },
                )
            }
        } else {
            EqBandsBoard(
                bands = ClassicEqualizer.BAND_FREQUENCIES_HZ.mapIndexed { index, hz ->
                    EqBandValue(hz, displayGains[index].toFloat())
                },
                range = -gainLimit.toFloat()..gainLimit.toFloat(),
                step = 1f,
                onCommit = { index, db ->
                    onBand(
                        index,
                        db.roundToInt().coerceIn(-gainLimit, gainLimit),
                        displayGains,
                    )
                },
            )
        }
    }

    val sharedClassicEq = SharedEq.fromClassicGains(displayGains, deviceName)
    EqShareGroup(shared = sharedClassicEq, onImport = onImportEq)

    SettingsGroup(key = "sound-reset") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onReset,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "Reset equaliser", style = MiuixTheme.textStyles.button)
            }
        }
    }
}

fun LazyListScope.SettingsTouchPage(
    settings: TouchSettings?,
    useButtonIds: Boolean,
    deviceName: String? = null,
    onAction: (Int, TouchAction) -> Unit,
    onOpenTouchCheck: () -> Unit,
    onReload: () -> Unit,
    available: Boolean = false,
    touchEnabled: Boolean? = null,
    onTouchEnabled: (Boolean) -> Unit = {},
) {
    if (touchEnabled != null) {
        SettingsGroup(key = "touch-enable") {
            SwitchPreference(
                title = "Touch controls",
                summary = "Turn the headset's touch gestures on or off",
                checked = touchEnabled,
                onCheckedChange = onTouchEnabled,
            )
        }
    }
    val actions = settings?.actions
    if (actions.isNullOrEmpty()) {
        if (available && !useButtonIds) {
            // The map is unknown (its first answer is regularly lost on connection setup), but
            // the headset still accepts a write for one gesture at a time. Offer the standard
            // gesture ids so a button can be assigned without waiting for the map.
            //
            // Only for earbuds: over-ear models have physical buttons whose ids and names come
            // from the vendor panel data, and the tap-gesture table below uses ear ids that are
            // not those buttons. Listing them would invite writes for keys the headset lacks,
            // so an unknown over-ear map shows the honest empty state instead.
            SettingsGroup(key = "touch-gestures", title = "Gestures") {
                ArrowPreference(
                    title = "Button map not reported",
                    summary = "Tap a gesture below to write it anyway",
                    onClick = onReload,
                )
                // Only the functions this model's vendor panel offers; unknown models
                // keep the full table.
                val choices = remember(deviceName) { TouchAction.panelActions(deviceName) }
                val actionLabels = remember(deviceName) {
                    choices.map { it.pickerLabelFor(deviceName) }
                }
                val noneIndex = choices.indexOf(TouchAction.NONE).coerceAtLeast(0)
                for (gesture in TouchGesture.entries) {
                    OverlayDropdownPreference(
                        items = actionLabels,
                        selectedIndex = noneIndex,
                        title = gesture.label,
                        summary = "Not reported — tap to set",
                        onSelectedIndexChange = { index ->
                            choices.getOrNull(index)?.let { onAction(gesture.wireId, it) }
                        },
                    )
                }
            }
        } else {
            SettingsGroup(
                key = "touch-empty",
                title = if (useButtonIds) "Buttons" else null,
            ) {
                ArrowPreference(
                    title = if (useButtonIds) "Button map not reported" else "Not reported",
                    summary = if (useButtonIds) {
                        // Physical buttons are named and numbered by the headset's panel data.
                        // Without that read there is nothing truthful to list, so say so rather
                        // than showing the earbud gesture table.
                        "Physical buttons are only listed once the headset reports them"
                    } else {
                        "This headset has not exposed this feature yet"
                    },
                    onClick = null,
                    enabled = false,
                )
                ArrowPreference(
                    title = "Read buttons again",
                    summary = "Asks the headset for its button map without reconnecting",
                    onClick = onReload,
                )
            }
        }
    } else {
        SettingsGroup(
            key = "touch-gestures",
            title = if (useButtonIds) "Buttons" else "Gestures",
        ) {
            val panelActions = remember(deviceName) { TouchAction.panelActions(deviceName) }
            val visibleActions = remember(actions, deviceName, useButtonIds) {
                actions.filterKeys { keyId -> isVisibleTouchKey(keyId, deviceName, useButtonIds) }
            }
            for ((keyId, wireAction) in visibleActions.toSortedMap()) {
                val current = TouchAction.fromWire(wireAction) ?: TouchAction.NONE
                val label = touchKeyLabel(keyId, useButtonIds, deviceName)
                // The panel's list, plus whatever the headset actually reported even if the
                // panel does not offer it — the reported state must stay selectable.
                val choices = remember(deviceName, current) {
                    if (current in panelActions) panelActions else panelActions + current
                }
                val actionLabels = remember(deviceName, current) {
                    choices.map { it.pickerLabelFor(deviceName) }
                }
                val selectedIndex = choices.indexOf(current).coerceAtLeast(0)
                OverlayDropdownPreference(
                    items = actionLabels,
                    selectedIndex = selectedIndex,
                    title = label,
                    summary = current.pickerLabelFor(deviceName),
                    onSelectedIndexChange = { index ->
                        choices.getOrNull(index)?.let { onAction(keyId, it) }
                    },
                )
            }
        }
    }

    // The APK's `TouchCheckActivity` test screen. It needs only cmd 13, so it is offered
    // even when the headset never reported a touch map.
    SettingsGroup(key = "touch-diagnostics", title = "Diagnostics") {
        ArrowPreference(
            title = "Touch check",
            summary = "Check that every gesture is registering",
            onClick = onOpenTouchCheck,
        )
    }
}

/**
 * Label for a reported key id.
 *
 * Earbuds use the standard gesture ids 1..10. Over-ear models (the H3 among them) expose
 * real buttons instead; their panel eventIDs are packed as `(side << 8) | key`, so the low
 * byte is the button position on that side. [useButtonIds] forces button labels for models
 * known to be over-ear even if a firmware reuses the small ids.
 */
private fun touchKeyLabel(keyId: Int, useButtonIds: Boolean, deviceName: String?): String {
    if (!useButtonIds) {
        TouchGesture.entries.firstOrNull { it.wireId == keyId }?.let { return it.label }
    }
    if (useButtonIds && deviceName.orEmpty().contains("h3s", ignoreCase = true)) {
        when (keyId) {
            769 -> return "Volume down"
            1281 -> return "Volume up"
            1793 -> return "Multi-function · Single tap"
            1794 -> return "Multi-function · Double tap"
            1795 -> return "Multi-function · Triple tap"
            1796 -> return "Multi-function · Quadruple tap"
        }
    }
    val side = (keyId shr 8) and 0xFF
    val key = keyId and 0xFF
    // The H3 reports four sides (3, 5, 7 and 9) with gesture slots 1-5 and 0x81-0x85. Side 3
    // is the one this app has a name for; the others are shown by their raw side and key
    // rather than as a decimal key id, which hid which physical control they belong to.
    return when (side) {
        0 -> "Button $keyId"
        1 -> "Left button $key"
        2 -> "Right button $key"
        3 -> "Headphone button $key"
        else -> if (key >= 0x80) {
            "Button (side $side, key 0x%02X)".format(key)
        } else {
            "Button (side $side, key $key)"
        }
    }
}

/**
 * The physical button and gesture slots the connected model actually has.
 *
 * Both the H3 family and the older JieLi firmware report placeholder entries in the button
 * map for slots that have no physical control (and earbud maps can carry ids outside the
 * standard gesture table). Showing every raw map entry invented buttons the headset does
 * not have, so the page filters to the model's real controls:
 *
 * * H3S: the panel lists three physical controls — Volume + (1281), Volume − (769) and the
 *   multi-function button (1793 single, 1794 double, 1795 triple, 1796 quadruple).
 * * Other over-ear H3 firmware: only the side ids the H3 panel uses (3, 5, 7, 9).
 * * Earbuds: the standard gesture ids the app has labels for.
 */
private fun isVisibleTouchKey(keyId: Int, deviceName: String?, useButtonIds: Boolean): Boolean {
    if (!useButtonIds) {
        return TouchGesture.entries.any { it.wireId == keyId }
    }
    if (deviceName.orEmpty().contains("h3s", ignoreCase = true)) {
        return keyId == 769 || keyId == 1281 || keyId in 1793..1796
    }
    val side = (keyId shr 8) and 0xFF
    val key = keyId and 0xFF
    if (side !in setOf(3, 5, 7, 9)) return false
    return key in 1..5 || key in 0x81..0x85
}

// ---------------------------------------------------------------------------
// Wear detection
// ---------------------------------------------------------------------------

private val WEAR_ACTION_LABELS = listOf("Do nothing", "Pause / resume", "Stop playback")

fun LazyListScope.SettingsWearPage(
    wear: WearDetection?,
    onEnabled: (Boolean) -> Unit,
    onMusicAction: (Int) -> Unit,
    onAncAction: (Int) -> Unit,
    onToneEnable: (Boolean) -> Unit,
) {
    if (wear == null) {
        SettingsGroup(key = "wear-empty") { NotReportedRow() }
        return
    }

    SettingsGroup(key = "wear-main") {
        SwitchPreference(
            title = "Auto play / pause",
            summary = "Pause music when you take an earbud out",
            checked = wear.enabled,
            onCheckedChange = onEnabled,
        )
        OverlayDropdownPreference(
            items = WEAR_ACTION_LABELS,
            selectedIndex = wear.musicAction.coerceIn(0, WEAR_ACTION_LABELS.lastIndex),
            title = "Music action",
            summary = WEAR_ACTION_LABELS[wear.musicAction.coerceIn(0, WEAR_ACTION_LABELS.lastIndex)],
            onSelectedIndexChange = onMusicAction,
        )
        OverlayDropdownPreference(
            items = WEAR_ACTION_LABELS,
            selectedIndex = wear.ancAction.coerceIn(0, WEAR_ACTION_LABELS.lastIndex),
            title = "Noise control action",
            summary = WEAR_ACTION_LABELS[wear.ancAction.coerceIn(0, WEAR_ACTION_LABELS.lastIndex)],
            onSelectedIndexChange = onAncAction,
        )
        val toneEnable = wear.toneEnable
        if (toneEnable != null) {
            SwitchPreference(
                title = "Prompt tone",
                summary = "Play a tone when the earbud is removed",
                checked = toneEnable,
                onCheckedChange = onToneEnable,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// In-ear detection
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsInEarPage(
    enabled: Boolean?,
    sensitivity: Int?,
    onEnabled: (Boolean) -> Unit,
    onSensitivity: (Int) -> Unit,
) {
    if (enabled == null && sensitivity == null) {
        SettingsGroup(key = "inear-empty") { NotReportedRow() }
        return
    }

    SettingsGroup(key = "inear-main") {
        if (enabled != null) {
            SwitchPreference(
                title = "In-ear detection",
                summary = "Resume playback when you put the earbud back in",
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

// ---------------------------------------------------------------------------
// Game / sleep
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsGamePage(
    gameMode: Boolean?,
    gameConfig: GameConfig?,
    onGameMode: (Boolean) -> Unit,
    onGameConfig: (Boolean, Boolean) -> Unit,
    deviceName: String? = null,
) {
    if (gameMode == null && gameConfig == null) {
        SettingsGroup(key = "game-empty") { NotReportedRow() }
        return
    }
    SettingsGroup(key = "game-main") {
        val config = gameConfig
        val followLabel = deviceName.orEmpty().contains("h3s", ignoreCase = true)
        if (config != null) {
            // APK panel type 112 (`GameModeConfigActivity`): a named master switch plus a
            // checkable row whose label is the panel's `follow` field. The H3S panel names
            // it "turn on the game sound effect too" and warns that toggling restarts the
            // headset (`popViewRules` targetCID 74).
            WarningSwitchPreference(
                title = "Game mode",
                summary = "Reduces audio delay for games and video",
                checked = config.enabled,
                onCheckedChange = { onGameConfig(it, config.tipEnabled) },
                warning = if (followLabel) {
                    "Turning game mode on or off restarts the headset automatically."
                } else {
                    null
                },
                warningOnEnable = true,
                warningOnDisable = followLabel,
                confirmLabel = if (followLabel) "Restart" else "Turn on",
            )
            SwitchPreference(
                title = if (followLabel) "Game sound effect" else "Second option",
                summary = if (followLabel) {
                    "Turn on the game sound effect together with game mode"
                } else {
                    "Sent with game mode · the official app labels this from your headset's profile"
                },
                checked = config.tipEnabled,
                onCheckedChange = { onGameConfig(config.enabled, it) },
            )
        } else if (gameMode != null) {
            SwitchPreference(
                title = "Low-latency audio",
                summary = "Game mode · reduces delay for games and video",
                checked = gameMode,
                onCheckedChange = onGameMode,
            )
        }
    }
}

fun LazyListScope.SettingsSleepPage(
    sleepMode: Boolean?,
    onSleepMode: (Boolean) -> Unit,
) {
    if (sleepMode == null) {
        SettingsGroup(key = "sleep-empty") { NotReportedRow() }
        return
    }
    SettingsGroup(key = "sleep-main") {
        SwitchPreference(
            title = "Sleep mode",
            summary = "Disable prompts and touch while you sleep",
            checked = sleepMode,
            onCheckedChange = onSleepMode,
        )
    }
}

// ---------------------------------------------------------------------------
// Sound quality
// ---------------------------------------------------------------------------

private val MUSIC_MODE_LABELS = listOf("Standard", "Bass boost", "Treble boost")

/**
 * Music-mode values the H3S panel lists (cmd 46): 1 Music, 3 Game, 4 Film.
 *
 * The older A001 values 0/1/2 mean Standard/Bass/Treble; replaying them here made the H3S
 * announce "music mode" for a Bass-boost tap and then read back as Treble boost.
 */
private val H3S_MUSIC_MODES = listOf(1 to "Music", 3 to "Game", 4 to "Film")

/** How many raw values to offer for a panel-defined selector. */
private const val DEVICE_MODE_VALUES = 5

/**
 * Values to offer for a panel-defined selector such as space-audio mode (cmd 91)
 * or play mode (cmd 55).
 *
 * The official app never hard-codes these lists: `ControlpanelJSONManager` type 3
 * builds them from the server panel JSON, and `DataBean.CMDID_SPACE_AUDIO_MODE` /
 * `CMDID_PLAY_MODE` are only ever addressed through those panel entries. The panel
 * is not part of the APK, so we show the raw device values rather than invent
 * names, and always include the value the headset actually reported so an
 * out-of-range profile is never silently clamped to a different one.
 */
private fun deviceModeValues(current: Int): List<Int> =
    ((0 until DEVICE_MODE_VALUES) + current.coerceIn(0, 0xFF)).distinct().sorted()

private fun deviceModeLabels(values: List<Int>): List<String> =
    values.map { value -> "Device value $value" }

fun LazyListScope.SettingsQualityPage(
    ldac: Boolean?,
    multipoint: Boolean?,
    windDetection: Boolean?,
    balance: Int?,
    promptVolume: Int?,
    promptVolumeMax: Int?,
    promptLanguage: PromptLanguage? = null,
    musicMode: Int?,
    spaceAudio: Boolean?,
    spaceAudioMode: Int?,
    focusMode: Int?,
    volumeLeft: Int?,
    volumeRight: Int?,
    volumeMax: Int?,
    deviceName: String? = null,
    onLdac: (Boolean) -> Unit,
    onMultipoint: (Boolean) -> Unit,
    onWind: (Boolean) -> Unit,
    onBalance: (Int) -> Unit,
    onPromptVolume: (Int) -> Unit,
    onPromptLanguage: (PromptLanguage) -> Unit = {},
    onMusicMode: (Int) -> Unit,
    onSpaceAudio: (Boolean) -> Unit,
    onSpaceAudioMode: (Int) -> Unit,
    onFocusMode: (Int) -> Unit,
    onVolume: (Int, Int) -> Unit,
) {
    val anyReported = listOf<Any?>(
        ldac, multipoint, windDetection, balance, promptVolume, promptLanguage,
        musicMode, spaceAudio, focusMode, volumeLeft, volumeRight,
    ).any { it != null }
    if (!anyReported) {
        SettingsGroup(key = "quality-empty") { NotReportedRow() }
        return
    }

    if (ldac != null || multipoint != null || windDetection != null) {
        SettingsGroup(key = "quality-codec", title = "Codec & noise") {
            if (ldac != null) {
                WarningSwitchPreference(
                    title = "LDAC",
                    summary = "High-resolution wireless audio",
                    checked = ldac,
                    onCheckedChange = onLdac,
                    warning = if (multipoint == true) {
                        "Turning on LDAC turns off Multipoint, so only one device stays connected at a time."
                    } else {
                        null
                    },
                )
            }
            if (multipoint != null) {
                WarningSwitchPreference(
                    title = "Multipoint",
                    summary = "Connect to two devices at once",
                    checked = multipoint,
                    onCheckedChange = onMultipoint,
                    warning = "While two devices are connected, LDAC is turned off and the headset uses a standard codec.",
                )
            }
            if (windDetection != null) {
                SwitchPreference(
                    title = "Wind noise reduction",
                    checked = windDetection,
                    onCheckedChange = onWind,
                )
            }
            if (ldac != null && multipoint != null) {
                ArrowPreference(
                    title = "LDAC and Multipoint",
                    summary = "They cannot be on at the same time. Turning on Multipoint " +
                        "turns LDAC off, and turning on LDAC turns Multipoint off.",
                    onClick = null,
                    enabled = false,
                )
            }
        }
    }

    if (musicMode != null || spaceAudio != null || focusMode != null) {
        SettingsGroup(key = "quality-effects", title = "Sound effects") {
            if (musicMode != null) {
                val choices = if (deviceName.orEmpty().lowercase().contains("h3s")) {
                    H3S_MUSIC_MODES
                } else {
                    MUSIC_MODE_LABELS.mapIndexed { index, label -> index to label }
                }
                val selected = choices.indexOfFirst { it.first == musicMode }.coerceAtLeast(0)
                OverlayDropdownPreference(
                    items = choices.map { it.second },
                    selectedIndex = selected,
                    title = "Music mode",
                    summary = choices.getOrNull(selected)?.second ?: "$musicMode",
                    onSelectedIndexChange = { index ->
                        choices.getOrNull(index)?.let { onMusicMode(it.first) }
                    },
                )
            }
            if (spaceAudio != null) {
                WarningSwitchPreference(
                    title = "Space audio",
                    checked = spaceAudio,
                    onCheckedChange = onSpaceAudio,
                    warning = "Space audio cannot be used with LDAC. Turning it on restarts the headset and turns LDAC off.",
                )
                if (spaceAudioMode != null) {
                    val values = deviceModeValues(spaceAudioMode)
                    OverlayDropdownPreference(
                        items = deviceModeLabels(values),
                        selectedIndex = values.indexOf(spaceAudioMode).coerceAtLeast(0),
                        title = "Space audio mode",
                        summary = "Device-defined — value $spaceAudioMode",
                        onSelectedIndexChange = { index ->
                            values.getOrNull(index)?.let(onSpaceAudioMode)
                        },
                    )
                }
            }
            if (focusMode != null) {
                SwitchPreference(
                    title = "Focus mode",
                    summary = "Silence interruptions while you work",
                    checked = focusMode != 0,
                    onCheckedChange = { onFocusMode(if (it) 1 else 0) },
                )
            }
            if (spaceAudio != null && ldac != null) {
                ArrowPreference(
                    title = "Space audio and LDAC",
                    summary = "They cannot be on at the same time. Turning on Space audio " +
                        "restarts the headset and turns LDAC off.",
                    onClick = null,
                    enabled = false,
                )
            }
        }
    }

    if (balance != null) {
        SettingsGroup(key = "quality-balance", title = "Balance") {
            CommitSliderPreference(
                title = "Left / right balance",
                value = balance.toFloat(),
                onCommit = { onBalance(it.toInt().coerceIn(0, 100)) },
                valueRange = 0f..100f,
                valueText = { balanceLabel(it.toInt().coerceIn(0, 100)) },
            )
        }
    }

    if (promptVolume != null || promptLanguage != null) {
        SettingsGroup(key = "quality-prompt", title = "Voice prompt") {
            if (promptVolume != null) {
                CommitSliderPreference(
                    title = "Voice prompt volume",
                    value = promptVolume.toFloat(),
                    onCommit = { onPromptVolume(it.toInt()) },
                    valueRange = 0f..(promptVolumeMax ?: 15).toFloat(),
                    valueText = { "${it.toInt()}" },
                )
            }
            if (promptLanguage != null) {
                val choices = PromptLanguage.entries
                OverlayDropdownPreference(
                    items = choices.map { it.label },
                    selectedIndex = choices.indexOf(promptLanguage).coerceAtLeast(0),
                    title = "Prompt language",
                    summary = promptLanguage.label,
                    onSelectedIndexChange = { index ->
                        choices.getOrNull(index)?.let(onPromptLanguage)
                    },
                )
            }
        }
    }

    if (volumeLeft != null && volumeRight != null) {
        SettingsGroup(key = "quality-volume", title = "Volume") {
            val max = (volumeMax ?: 15).coerceAtLeast(1)
            CommitSliderPreference(
                title = "Left",
                value = volumeLeft.toFloat(),
                onCommit = { onVolume(it.toInt().coerceIn(0, max), volumeRight) },
                valueRange = 0f..max.toFloat(),
                valueText = { "${it.toInt()}" },
            )
            CommitSliderPreference(
                title = "Right",
                value = volumeRight.toFloat(),
                onCommit = { onVolume(volumeLeft, it.toInt().coerceIn(0, max)) },
                valueRange = 0f..max.toFloat(),
                valueText = { "${it.toInt()}" },
            )
        }
    }
}

/**
 * Balance caption using the vendor's percentage scale: 50 is centre, and the percentage is
 * how far the attenuated channel is turned down (`EQInfoFragment` halves it).
 */
private fun balanceLabel(value: Int): String = when {
    value < 50 -> "Left " + (50 - value) * 2 + "%"
    value > 50 -> "Right " + (value - 50) * 2 + "%"
    else -> "Center"
}

// ---------------------------------------------------------------------------
// Power
// ---------------------------------------------------------------------------

private val AUTO_POWER_OFF_LABELS = listOf(
    "Never", "5 minutes", "10 minutes", "15 minutes", "30 minutes", "60 minutes",
)

/** Wire minutes for each dropdown entry; 0xFFFF is the "never" sentinel. */
private val AUTO_POWER_OFF_MINUTES = listOf(0xFFFF, 5, 10, 15, 30, 60)

fun LazyListScope.SettingsPowerPage(
    autoPowerOffMinutes: Int?,
    onAutoPowerOff: (Int) -> Unit,
    disconnectPowerOffMinutes: Int? = null,
    onDisconnectPowerOff: (Int) -> Unit = {},
) {
    if (autoPowerOffMinutes == null && disconnectPowerOffMinutes == null) {
        SettingsGroup(key = "power-empty") { NotReportedRow() }
        return
    }
    if (disconnectPowerOffMinutes != null) {
        // Command 31: the H3S panel names it "power off after disconnect" and offers these.
        val minutes = disconnectPowerOffMinutes
        val choices = listOf(
            DisconnectPowerOff.OFF to "Off",
            5 to "5 min",
            10 to "10 min",
            30 to "30 min",
            60 to "60 min",
        )
        SettingsGroup(key = "power-disconnect", title = "Power off after disconnect") {
            OverlayDropdownPreference(
                items = choices.map { it.second },
                selectedIndex = choices.indexOfFirst { it.first == minutes }.coerceAtLeast(0),
                title = "Power off after disconnect",
                summary = choices.firstOrNull { it.first == minutes }?.second ?: "$minutes min",
                onSelectedIndexChange = { index ->
                    choices.getOrNull(index)?.let { onDisconnectPowerOff(it.first) }
                },
            )
        }
    }
    if (autoPowerOffMinutes == null) return
    SettingsGroup(key = "power-main", title = "Auto power off") {
        val selectedIndex = remember(autoPowerOffMinutes) {
            val never = autoPowerOffMinutes >= 0xFFFF || autoPowerOffMinutes <= 0
            if (never) {
                0
            } else {
                AUTO_POWER_OFF_MINUTES.indexOf(autoPowerOffMinutes).coerceAtLeast(0)
            }
        }
        OverlayDropdownPreference(
            items = AUTO_POWER_OFF_LABELS,
            selectedIndex = selectedIndex,
            title = "Turn off when idle",
            summary = AUTO_POWER_OFF_LABELS[selectedIndex],
            onSelectedIndexChange = { index ->
                onAutoPowerOff(AUTO_POWER_OFF_MINUTES[index.coerceIn(AUTO_POWER_OFF_MINUTES.indices)])
            },
        )
    }
}

// ---------------------------------------------------------------------------
// LED / case
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsLedPage(
    ledSwitch: Boolean?,
    ledEffectIndex: Int?,
    onLedSwitch: (Boolean) -> Unit,
    onLedEffect: (Int) -> Unit,
    onFlashlight: (Boolean) -> Unit,
) {
    if (ledSwitch == null && ledEffectIndex == null) {
        SettingsGroup(key = "led-empty") { NotReportedRow() }
        return
    }

    SettingsGroup(key = "led-main", title = "Earbud LED") {
        if (ledSwitch != null) {
            SwitchPreference(
                title = "LED indicator",
                checked = ledSwitch,
                onCheckedChange = onLedSwitch,
            )
        }
        if (ledEffectIndex != null) {
            val effects = remember { (1..8).map { "Effect $it" } }
            OverlayDropdownPreference(
                items = effects,
                selectedIndex = ledEffectIndex.coerceIn(0, 7),
                title = "Light effect",
                summary = effects[ledEffectIndex.coerceIn(0, 7)],
                onSelectedIndexChange = onLedEffect,
            )
        }
    }

    SettingsGroup(key = "led-case", title = "Case") {
        ArrowPreference(
            title = "Find my earbuds",
            summary = "Flash the earbud LEDs",
            onClick = { onFlashlight(true) },
        )
    }
}

// ---------------------------------------------------------------------------
// More settings
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsMorePage(
    pairName: String?,
    firmwareLeft: String?,
    firmwareRight: String?,
    onPairName: (String) -> Unit,
    onResetDefault: () -> Unit,
    onClearPairing: () -> Unit,
    onFactoryReset: () -> Unit,
) {
    SettingsGroup(key = "more-identity", title = "Identity") {
        PairNameEditorRow(currentName = pairName, onCommit = onPairName)
        ArrowPreference(
            title = "Firmware",
            summary = listOfNotNull(firmwareLeft, firmwareRight)
                .joinToString(" · ")
                .ifBlank { "Not reported" },
            onClick = null,
            enabled = false,
        )
    }

    SettingsGroup(key = "more-reset", title = "Reset") {
        ConfirmPreferenceRow(
            title = "Reset settings",
            summary = "Restore the headset's default settings",
            confirmTitle = "Reset settings?",
            confirmBody = "Every setting on the headset goes back to its default. Audio keeps playing.",
            confirmLabel = "Reset settings",
            onConfirm = onResetDefault,
        )
        ConfirmPreferenceRow(
            title = "Clear pairing",
            summary = "Forget the devices this headset remembers",
            confirmTitle = "Clear pairing?",
            confirmBody = "The headset forgets every paired phone and computer. You will need to pair again.",
            confirmLabel = "Clear pairing",
            onConfirm = onClearPairing,
        )
        ConfirmPreferenceRow(
            title = "Factory reset",
            summary = "Erase everything and restart the headset",
            confirmTitle = "Factory reset?",
            confirmBody = "All settings and pairings are erased. The headset restarts as if it were new.",
            confirmLabel = "Factory reset",
            onConfirm = onFactoryReset,
        )
    }
}

// ---------------------------------------------------------------------------
// About
// ---------------------------------------------------------------------------

/**
 * Facts about the connected headset: identity, firmware and protocol.
 *
 * These are the headset's own values, so they live on their own page instead of sharing
 * "About" with the app's version and licence information.
 */
fun LazyListScope.SettingsDeviceInfoPage(
    deviceName: String,
    address: String,
    firmwareLeft: String?,
    firmwareRight: String?,
    transport: String?,
) {
    SettingsGroup(key = "deviceinfo-main", title = "Headset") {
        ArrowPreference(title = "Name", summary = deviceName, onClick = null, enabled = false)
        ArrowPreference(title = "Address", summary = address, onClick = null, enabled = false)
        ArrowPreference(
            title = "Left firmware",
            summary = firmwareLeft ?: "Not reported",
            onClick = null,
            enabled = false,
        )
        if (firmwareRight != null) {
            ArrowPreference(
                title = "Right firmware",
                summary = firmwareRight,
                onClick = null,
                enabled = false,
            )
        }
        if (transport != null) {
            ArrowPreference(
                title = "Protocol",
                summary = transport,
                onClick = null,
                enabled = false,
            )
        }
    }
}

/**
 * About HyperQCY itself: version, licence and the credits.
 *
 * Headset-specific facts stay on [SettingsDeviceInfoPage], so this page reads the same for
 * every device.
 */
fun LazyListScope.SettingsAboutPage(
    uiLanguage: UiLanguage,
    onUiLanguageChange: (UiLanguage) -> Unit,
    onAppearance: () -> Unit,
) {
    SettingsGroup(key = "about-appearance", title = "Appearance") {
        // Look and feel lives on its own page now; it is app-wide, not device-specific,
        // so About keeps the entry point.
        ArrowPreference(
            title = "Appearance",
            summary = "Theme, colour, layout and motion",
            onClick = onAppearance,
        )
        OverlayDropdownPreference(
            items = LanguageChoices.map { it.second },
            selectedIndex = LanguageChoices.indexOfFirst { it.first == uiLanguage }.coerceAtLeast(0),
            title = "Language",
            summary = uiLanguage.label,
            onSelectedIndexChange = { index ->
                LanguageChoices.getOrNull(index)?.first?.let(onUiLanguageChange)
            },
        )
    }

    SettingsGroup(key = "about-app", title = "HyperQCY") {
        ArrowPreference(
            title = "App version",
            summary = BuildConfig.VERSION_NAME,
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "Licence",
            summary = "GPL-3.0-or-later · unofficial, community-built",
            onClick = null,
            enabled = false,
        )
    }

    SettingsGroup(key = "about-credits", title = "Credits") {
        ArrowPreference(
            title = "Miuix",
            summary = "HyperOS-style components by yukonga · Apache-2.0",
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "ZeroUI",
            summary = "Miuix and Material 3 component kit · Apache-2.0",
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "OpenQCY Desktop",
            summary = "Protocol research · MIT",
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "AutoEq",
            summary = "Correction curve data by jaakkopasanen · MIT",
            onClick = null,
            enabled = false,
        )
    }

    SettingsGroup(key = "about-links", title = "Community") {
        LinkPreference(
            title = "Maintainer mysellysenpai",
            summary = "t.me/mysellysenpai",
            url = "https://t.me/mysellysenpai",
        )
        LinkPreference(
            title = "Help chat",
            summary = "t.me/mysellyschat",
            url = "https://t.me/mysellyschat",
        )
    }

    SettingsGroup(key = "about-legal", title = "Disclaimer") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = "HyperQCY is an unofficial companion for QCY earbuds and is not " +
                    "affiliated with QCY or Xiaomi. Use at your own risk.",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Firmware updates, stores, accounts and shopping are deliberately " +
                    "out of scope.",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/** Language choices, in the order the dropdown shows them. */
private val LanguageChoices = listOf(
    UiLanguage.System to "System",
    UiLanguage.English to "English",
    UiLanguage.Turkish to "Türkçe",
)

/** The visible label of a language choice. */
private val UiLanguage.label: String
    get() = LanguageChoices.firstOrNull { it.first == this }?.second ?: name

/** Opens [url] in the browser or the matching app (Telegram links resolve to the app). */
@Composable
private fun LinkPreference(title: String, summary: String, url: String) {
    val uriHandler = LocalUriHandler.current
    ArrowPreference(
        title = title,
        summary = summary,
        onClick = { runCatching { uriHandler.openUri(url) } },
    )
}

// ---------------------------------------------------------------------------
// Advanced
// ---------------------------------------------------------------------------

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
    if (envAdaptation != null) {
        SettingsGroup(key = "advanced-env", title = "Environment") {
            val labels = listOf("Off", "Weak", "Medium", "Strong")
            val maxValue = maxOf(labels.lastIndex, envAdaptation.coerceIn(0, 0xFF))
            val choices = (0..maxValue).map { value ->
                value to (labels.getOrNull(value) ?: "Device value $value")
            }
            val selected = choices.indexOfFirst { it.first == envAdaptation }.coerceAtLeast(0)
            OverlayDropdownPreference(
                items = choices.map { it.second },
                selectedIndex = selected,
                title = "Environmental adaptation",
                summary = choices.getOrNull(selected)?.second ?: "$envAdaptation",
                onSelectedIndexChange = { index ->
                    choices.getOrNull(index)?.let { onEnvAdaptation(it.first) }
                },
            )
        }
    }

    if (hearHealth != null) {
        SettingsGroup(key = "advanced-health", title = "Hearing health") {
            ArrowPreference(
                title = "Hearing health reading",
                summary = hearHealth.value.toString(),
                onClick = null,
                enabled = false,
            )
        }
    }

    if (playMode != null) {
        SettingsGroup(key = "advanced-play", title = "Playback") {
            val values = deviceModeValues(playMode)
            OverlayDropdownPreference(
                items = deviceModeLabels(values),
                selectedIndex = values.indexOf(playMode).coerceAtLeast(0),
                title = "Play mode",
                summary = "Device-defined — value $playMode",
                onSelectedIndexChange = { index ->
                    values.getOrNull(index)?.let(onPlayMode)
                },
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
                checked = enabled,
                onCheckedChange = onAiAncEnabled,
            )
            ArrowPreference(
                title = "Noise cancellation settings",
                summary = aiAncActivityLabel(aiAnc),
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
                summary = if (aiPick.enabled) {
                    "Selected option ${aiPick.index + 1}"
                } else {
                    "Off"
                },
                checked = aiPick.enabled,
                onCheckedChange = { onAiPick(it, aiPick.index) },
            )
            ArrowPreference(
                title = "Selected option",
                summary = "${aiPick.index + 1}",
                onClick = null,
                enabled = false,
            )
        }
    }

    if (compactness != null) {
        SettingsGroup(key = "advanced-compactness", title = "Earbuds fitting check") {
            val reported = compactness
            var running by remember { mutableStateOf(false) }
            // A STATUS_RESULT report means the measurement finished; drop back to idle.
            LaunchedEffect(reported.status) {
                if (reported.status == Compactness.STATUS_RESULT) {
                    running = false
                }
            }
            if (reported.status == Compactness.STATUS_RESULT) {
                ArrowPreference(
                    title = "Left eartip",
                    summary = compactnessResultLabel(reported.leftResult),
                    onClick = null,
                    enabled = false,
                )
                ArrowPreference(
                    title = "Right eartip",
                    summary = compactnessResultLabel(reported.rightResult),
                    onClick = null,
                    enabled = false,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        val next = !running
                        running = next
                        onCompactnessEnable(next)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        // APK `v2_compactness_start` / `v2_compactness_testing`.
                        text = if (running) "Checking" else "Start checking",
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
            Text(
                // APK `v2_compactness_info` and the `v2_compactness_tip1..3` marquee.
                text = "Tap Start checking before wearing both earbuds. " +
                    "Please keep the device still, test in a quiet environment, and don't talk.",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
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