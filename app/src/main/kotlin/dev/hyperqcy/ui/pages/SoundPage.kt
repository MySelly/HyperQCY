package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.ModeOption
import dev.hyperqcy.designsystem.ModeSelector
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.eq.NamedCurve
import dev.hyperqcy.eq.SoundSettings
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.EqCurveBand
import dev.hyperqcy.protocol.EqPanelPresets
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.EqPresetCurve
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.SharedEq
import dev.hyperqcy.protocol.ToneSetting
import dev.hyperqcy.protocol.asCurve
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsDestination
import dev.hyperqcy.ui.SettingsGroup
import kotlin.math.roundToInt

private const val SPATIAL_SOUND = "Spatial Sound"
private const val VENDOR_CURVE = "The vendor's curve for this preset"
private const val USER_CURVE = "The curve reported by the headset"

private val SpatialSoundConflict = SwitchConflict(
    warning = "Selecting Spatial Sound restarts the headset and turns LDAC off.",
    confirmLabel = "Apply",
)

/**
 * The equaliser: the presets that choose a curve, then the curve with the bands that change it.
 *
 * Models report one of two equalisers. A parametric one ([eq], or [eqLeft] and [eqRight] when
 * each ear has its own) comes from the vendor panel; the others, the T13 ANC among them, keep
 * their curve in the JieLi SDK's ten-band [classicEq].
 */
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
    onClassicPreset: (Int) -> Unit = {},
    onClassicBand: (Int, Int, List<Int>?) -> Unit = { _, _, _ -> },
    onClassicReset: () -> Unit = {},
    onImportEq: (SharedEq) -> Unit = {},
    curves: List<NamedCurve> = emptyList(),
    onSaveCurve: (String, SharedEq) -> Unit = { _, _ -> },
    onDeleteCurve: (String) -> Unit = {},
    onOpenAutoEq: () -> Unit = {},
    deviceName: String? = null,
    onPanelEq: (EqSettings) -> Unit = {},
    oldEqSliders: Boolean = false,
    onOldEqSliders: (Boolean) -> Unit = {},
    settings: SoundSettings = SoundSettings(),
    onTone: (ToneSetting) -> Unit = {},
    onQuietListening: (Boolean) -> Unit = {},
    onOpen: (SettingsDestination) -> Unit = {},
    /** What the quality page would show, or null when the headset reports nothing for it. */
    quality: String? = null,
) {
    val perEar = eqLeft != null && eqRight != null
    val active: EqSettings? = when {
        perEar -> if (earLeftSelected) eqLeft else eqRight
        else -> eq ?: eqLeft ?: eqRight
    }

    if (perEar) {
        PageItem(key = "sound-ear") {
            ModeSelector(
                options = listOf(ModeOption("Left ear"), ModeOption("Right ear")),
                selectedIndex = if (earLeftSelected) 0 else 1,
                onSelect = { onSelectEar(it == 0) },
            )
        }
    }

    var shared: SharedEq? = null
    var onResetEq: (() -> Unit)? = null
    if (active != null) {
        shared = parametricEqualizer(
            active = active,
            deviceName = deviceName,
            oldEqSliders = oldEqSliders,
            onPreset = onPreset,
            onBand = onBand,
            onMasterGain = onMasterGain,
            onPanelEq = onPanelEq,
            onOpenBands = { onOpen(SettingsDestination.EQ_BANDS) },
        )
        onResetEq = { onReset(active) }
    } else if (classicEq != null || available) {
        shared = classicEqualizer(
            eq = classicEq ?: ClassicEqualizer.flat(),
            deviceName = deviceName,
            oldEqSliders = oldEqSliders,
            onPreset = onClassicPreset,
            onBand = onClassicBand,
        )
        onResetEq = onClassicReset
    } else {
        PageItem(key = "sound-empty") { NotReportedRow() }
    }

    if (onResetEq != null) {
        toneGroup(settings, onTone, onQuietListening)
        listeningGroup(settings, onOpen)
    }

    if (quality != null) {
        SettingsGroup(key = "sound-quality", title = "Connection") {
            ArrowPreference(
                title = SettingsDestination.QUALITY.title,
                summary = quality,
                icon = HqIcons.Quality,
                onClick = { onOpen(SettingsDestination.QUALITY) },
            )
        }
    }

    // Offered on every model: AutoEQ fits whichever equaliser the headset reports, and on a
    // model that reports none it explains that instead of writing blindly.
    SettingsGroup(key = "sound-autoeq", title = "Correction") {
        ArrowPreference(
            title = "AutoEQ",
            summary = "Correction profiles from measured QCY models",
            icon = HqIcons.Spark,
            onClick = onOpenAutoEq,
        )
    }

    if (onResetEq != null) {
        MyCurvesGroup(
            curves = curves,
            shared = shared,
            onSave = onSaveCurve,
            onApply = onImportEq,
            onDelete = onDeleteCurve,
        )
        EqShareGroup(shared = shared, onImport = onImportEq)
        SettingsGroup(key = "sound-layout", title = "Equaliser layout") {
            SwitchPreference(
                title = "Horizontal sliders",
                summary = "One row for each band instead of the side-by-side board",
                checked = oldEqSliders,
                onCheckedChange = onOldEqSliders,
                icon = HqIcons.Tune,
            )
        }
        PageItem(key = "sound-reset") {
            ActionButton(
                text = "Reset equaliser",
                onClick = onResetEq,
                modifier = Modifier.fillMaxWidth(),
                icon = HqIcons.Reset,
            )
        }
    }
}

/** Returns the curve to offer for sharing, or null when nothing is known to share. */
private fun LazyListScope.parametricEqualizer(
    active: EqSettings,
    deviceName: String?,
    oldEqSliders: Boolean,
    onPreset: (EqSettings, Int) -> Unit,
    onBand: (EqSettings, Int, Int) -> Unit,
    onMasterGain: (EqSettings, Int) -> Unit,
    onPanelEq: (EqSettings) -> Unit,
    onOpenBands: () -> Unit,
): SharedEq? {
    val drawn = drawnCurve(deviceName, active)
    // The H3S numbers its presets from 1 and lists four more than the older panels. A preset the
    // app does not know is still listed, because the headset says it is the one in use.
    val current = EqPreset.fromIndex(deviceName, active.index)
    val known = EqPreset.presetsFor(deviceName)
    val presets = if (known.any { it.name == current.name }) known else known + current
    val hasSpatial = known.any { it.name == SPATIAL_SOUND }

    val strip = presets.map { PresetCard(it.name, EqPanelPresets.curveFor(deviceName, it.index)) }
    PageItem(key = "sound-preset") {
        var pendingSpatial by remember { mutableStateOf<EqPreset?>(null) }
        PresetStrip(
            presets = strip,
            selectedIndex = presets.indexOfFirst { it.name == current.name },
            onSelect = { index ->
                val preset = presets[index]
                if (preset.name == SPATIAL_SOUND && preset.name != current.name) {
                    pendingSpatial = preset
                } else {
                    onPreset(active, preset.index)
                }
            },
        )
        ConflictDialog(
            show = pendingSpatial != null,
            title = SPATIAL_SOUND,
            conflict = SpatialSoundConflict,
            onConfirm = {
                pendingSpatial?.let { onPreset(active, it.index) }
                pendingSpatial = null
            },
            onDismiss = { pendingSpatial = null },
        )
    }

    SettingsGroup(key = "sound-bands") {
        EqInstrument(
            name = current.name,
            caption = drawn?.let { if (it.isVendorPreset) VENDOR_CURVE else USER_CURVE },
            drawn = drawn,
            editable = active.takeIf { it.bands.isNotEmpty() }?.asCurve(),
            bands = if (oldEqSliders) {
                emptyList()
            } else {
                active.bands.map { EqBandValue(it.frequencyHz, it.gainCentiDb / 100f) }
            },
            range = -12.7f..12.7f,
            step = 0.1f,
            onCommit = { index, db -> onBand(active, index, (db * 100).roundToInt()) },
        )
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
        }
        CommitSliderPreference(
            title = "Master gain",
            value = active.masterGainCentiDb / 100f,
            onCommit = { onMasterGain(active, (it * 100).toInt().coerceIn(-1270, 1270)) },
            valueRange = -12.7f..12.7f,
            valueText = { "%.1f dB".format(it) },
        )
        // The H3 panel exposes a ten-band parametric grid while most presets report seven bands.
        // Offer to lift the reported curve onto the panel's full grid so every band is editable.
        val panelLayout = EqPanelPresets.layoutFor(deviceName)
        if (panelLayout != null && active.bands.map { it.frequencyHz } != panelLayout.map { it.frequencyHz }) {
            ArrowPreference(
                title = "Use the 10-band parametric curve",
                summary = "Adds the bands that the current preset does not have",
                icon = HqIcons.Equalizer,
                onClick = { onPanelEq(active) },
            )
        }
        if (active.bands.isNotEmpty()) {
            ArrowPreference(
                title = SettingsDestination.EQ_BANDS.title,
                summary = "Frequency, width and filter of every band",
                icon = HqIcons.Tune,
                onClick = onOpenBands,
            )
        }
        if (hasSpatial) {
            Note("Spatial Sound and LDAC cannot be on at the same time.")
        }
    }

    return drawn?.curve?.let { SharedEq.fromCurve(it, deviceName) }
}

/**
 * The ten-band graphic equaliser of the JieLi SDK.
 *
 * The SDK reports a preset index plus a curve. A preset selection is written as the index with
 * every band filled ([ClassicEqualizer.PRESET_GAIN_FILL]); moving a slider writes the user curve
 * (`-1`) with the band gains, which is exactly the vendor app's behaviour. A preset answer
 * carries no usable curve, so the vendor panel's `sys_eq` table for [deviceName] supplies both
 * the drawing and the gains a first edit starts from.
 */
private fun LazyListScope.classicEqualizer(
    eq: ClassicEqualizer,
    deviceName: String?,
    oldEqSliders: Boolean,
    onPreset: (Int) -> Unit,
    onBand: (Int, Int, List<Int>?) -> Unit,
): SharedEq {
    val limit = ClassicEqualizer.GAIN_LIMIT_DB
    val reportedMode = eq.mode and 0xFF
    val drawn = drawnCurve(deviceName, eq)
    // Preset slots are model-defined and never enumerated by the SDK; offer the labelled
    // conventional slots plus any higher index the headset actually reported.
    val presetCount = maxOf(ClassicEqualizer.PRESET_LABELS.size, if (eq.isCustom) 0 else reportedMode + 1)
    val vendorGains = drawn?.takeIf { it.isVendorPreset }?.curve?.bands
        ?.take(ClassicEqualizer.BAND_COUNT)
        ?.map { it.gainDb.roundToInt() }
        ?.takeIf { it.size == ClassicEqualizer.BAND_COUNT }
    val gains: List<Int> = when {
        vendorGains != null -> vendorGains
        eq.isPresetFill || drawn?.isVendorPreset == true -> List(ClassicEqualizer.BAND_COUNT) { 0 }
        else -> eq.gains
    }

    val labels = listOf("Custom curve") + (0 until presetCount).map { ClassicEqualizer.presetLabel(it) }
    val selected = if (eq.isCustom) 0 else reportedMode + 1
    PageItem(key = "sound-preset") {
        PresetStrip(
            presets = labels.mapIndexed { index, label ->
                PresetCard(label, if (index == 0) null else EqPanelPresets.curveFor(deviceName, index - 1))
            },
            selectedIndex = selected,
            // Index 0 is the user curve; the session writes a flat curve when no custom curve is
            // known yet instead of sending the preset filler with mode -1.
            onSelect = { onPreset(if (it <= 0) ClassicEqualizer.MODE_CUSTOM else it - 1) },
        )
    }

    SettingsGroup(key = "sound-bands") {
        val range = -limit.toFloat()..limit.toFloat()
        val commit = { index: Int, db: Float -> onBand(index, db.roundToInt().coerceIn(-limit, limit), gains) }
        val board = ClassicEqualizer.BAND_FREQUENCIES_HZ.mapIndexed { index, hz ->
            EqBandValue(hz, gains[index].toFloat())
        }
        EqInstrument(
            name = labels[selected],
            caption = drawn?.let { if (it.isVendorPreset) VENDOR_CURVE else USER_CURVE },
            drawn = drawn,
            editable = EqPresetCurve("", board.map { EqCurveBand(it.frequencyHz, it.gainDb) }),
            bands = if (oldEqSliders) emptyList() else board,
            range = range,
            step = 1f,
            onCommit = commit,
        )
        if (oldEqSliders) {
            ClassicEqualizer.BAND_FREQUENCIES_HZ.forEachIndexed { index, hz ->
                CommitSliderPreference(
                    title = if (hz >= 1_000) "${hz / 1_000} kHz" else "$hz Hz",
                    value = gains[index].toFloat(),
                    onCommit = { commit(index, it) },
                    valueRange = range,
                    valueText = { "${it.toInt()} dB" },
                )
            }
        }
        if (!eq.isCustom) Note("Move a slider to edit this preset as your own curve.")
    }

    return SharedEq.fromClassicGains(gains, deviceName)
}
