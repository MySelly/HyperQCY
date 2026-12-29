package dev.hyperqcy.ui.pages

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.ComparedCurve
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Card
import dev.hyperqcy.designsystem.ChoiceChips
import dev.hyperqcy.designsystem.HqCardInset
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.ModeOption
import dev.hyperqcy.designsystem.ModeSelector
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SmallTitle
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.eq.NamedCurve
import dev.hyperqcy.eq.SoundSettings
import dev.hyperqcy.hearing.HearingProblem
import dev.hyperqcy.hearing.HearingState
import dev.hyperqcy.monitor.noiseModeLabel
import dev.hyperqcy.protocol.EqBand
import dev.hyperqcy.protocol.EqBandLimits
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.SharedEq
import dev.hyperqcy.protocol.ToneSetting
import dev.hyperqcy.protocol.autoeq.AutoEqFilterType
import dev.hyperqcy.protocol.canAddBand
import dev.hyperqcy.protocol.hasGain
import dev.hyperqcy.protocol.peakDb
import dev.hyperqcy.protocol.roundedFrequency
import dev.hyperqcy.protocol.shape
import dev.hyperqcy.protocol.withNewBand
import dev.hyperqcy.protocol.withShape
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsDestination
import dev.hyperqcy.ui.SettingsGroup
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

// --- on the sound page ---

/** Corrections that ride on top of whichever curve is chosen. */
internal fun LazyListScope.toneGroup(
    settings: SoundSettings,
    onTone: (ToneSetting) -> Unit,
    onQuietListening: (Boolean) -> Unit,
) {
    SettingsGroup(key = "sound-tone", title = "Tone") {
        val tone = settings.tone
        ToneSlider("Bass", tone.bassDb) { onTone(tone.copy(bassDb = it)) }
        ToneSlider("Vocals", tone.vocalDb) { onTone(tone.copy(vocalDb = it)) }
        ToneSlider("Treble", tone.trebleDb) { onTone(tone.copy(trebleDb = it)) }
        Note("Added to the curve above. The level drops by as much as the loudest note gains, so nothing distorts.")
        SwitchPreference(
            title = "Fuller sound at low volume",
            summary = "Raises bass and treble a little when the phone's volume is low",
            icon = HqIcons.Volume,
            checked = settings.quietListening,
            onCheckedChange = onQuietListening,
        )
    }
}

@Composable
private fun ToneSlider(title: String, db: Int, onChange: (Int) -> Unit) {
    val limit = ToneSetting.LIMIT_DB.toFloat()
    CommitSliderPreference(
        title = title,
        value = db.toFloat(),
        valueRange = -limit..limit,
        onCommit = { onChange(it.roundToInt()) },
        valueText = { signedDb(it.roundToInt()) },
    )
}

private fun signedDb(db: Int): String = if (db > 0) "+$db dB" else "$db dB"

/** Doors to the pages that choose a curve in some other way than by hand. */
internal fun LazyListScope.listeningGroup(
    settings: SoundSettings,
    onOpen: (SettingsDestination) -> Unit,
) {
    SettingsGroup(key = "sound-listening", title = "Find your sound") {
        ArrowPreference(
            title = SettingsDestination.EQ_COMPARE.title,
            summary = "Switch between two curves at one tap, equally loud",
            icon = HqIcons.Reset,
            onClick = { onOpen(SettingsDestination.EQ_COMPARE) },
        )
        ArrowPreference(
            title = SettingsDestination.HEARING.title,
            summary = "Makes a curve from the quietest tones you hear",
            icon = HqIcons.Headset,
            onClick = { onOpen(SettingsDestination.HEARING) },
        )
        ArrowPreference(
            title = SettingsDestination.EQ_MODES.title,
            summary = "A curve of its own for noise cancelling, transparency and off",
            value = if (settings.modeCurves.isEmpty()) "Off" else "On",
            icon = HqIcons.NoiseCancel,
            onClick = { onOpen(SettingsDestination.EQ_MODES) },
        )
    }
}

// --- band editor ---

private val SHAPES = linkedMapOf(
    AutoEqFilterType.PEAKING to "Bell",
    AutoEqFilterType.LOW_SHELF to "Low shelf",
    AutoEqFilterType.HIGH_SHELF to "High shelf",
    AutoEqFilterType.LOW_PASS to "Low pass",
    AutoEqFilterType.HIGH_PASS to "High pass",
)

/** Frequency, gain, width and filter shape of every band of a parametric equaliser. */
internal fun LazyListScope.SettingsEqBandsPage(
    eq: EqSettings?,
    /** Null unless each ear has its own curve. */
    earLeftSelected: Boolean?,
    onSelectEar: (Boolean) -> Unit,
    limitDb: Int,
    deviceName: String?,
    onBand: (EqSettings, Int, EqBand) -> Unit,
    onAdd: (EqSettings) -> Unit,
    onRemove: (EqSettings, Int) -> Unit,
    onMasterGain: (EqSettings, Int) -> Unit,
) {
    if (earLeftSelected != null) {
        PageItem(key = "bands-ear") {
            ModeSelector(
                options = listOf(ModeOption("Left ear"), ModeOption("Right ear")),
                selectedIndex = if (earLeftSelected) 0 else 1,
                onSelect = { onSelectEar(it == 0) },
            )
        }
    }
    if (eq == null) {
        PageItem(key = "bands-empty") { NotReportedRow() }
        return
    }
    val drawn = drawnCurve(deviceName, eq)
    if (eq.bands.isEmpty()) {
        PageItem(key = "bands-empty") {
            Note("This preset does not say which bands it has. Choose another one on the sound page.")
        }
        return
    }

    SettingsGroup(key = "bands-curve", title = "Curve") {
        if (drawn != null) {
            EqCurveCard(drawn, caption = "Changing a band makes this your own curve")
        }
        val peak = drawn?.curve?.peakDb() ?: 0.0
        if (peak > 0.25) {
            ArrowPreference(
                title = "Prevent distortion",
                summary = "The loudest note is %.1f dB above full level. Lowers the master gain by as much".format(peak),
                icon = HqIcons.Warning,
                onClick = { onMasterGain(eq, eq.masterGainCentiDb - (peak * 100).roundToInt()) },
            )
        }
    }

    item(key = "bands-editor") {
        // Beside the groups, not in one, because both of them need to know the chosen band.
        var chosen by remember { mutableIntStateOf(0) }
        val index = chosen.coerceIn(eq.bands.indices)
        val band = eq.bands[index]
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            TitledCard("Bands") {
                ChoiceChips(
                    options = eq.bands.map { frequencyText(it.frequencyHz) },
                    selectedIndex = index,
                    onSelect = { chosen = it },
                    modifier = Modifier.padding(horizontal = HqCardInset, vertical = 14.dp),
                )
                if (eq.canAddBand) {
                    ArrowPreference(
                        title = "Add a band",
                        summary = "In the widest gap between the others",
                        icon = HqIcons.Plus,
                        onClick = {
                            // Bands are kept in order of frequency, so the new one is not the last.
                            chosen = eq.withNewBand().bands.indexOfFirst { it !in eq.bands }.coerceAtLeast(0)
                            onAdd(eq)
                        },
                    )
                }
            }
            TitledCard("Chosen band") {
                BandControls(eq, band, limitDb) { onBand(eq, index, it) }
                if (eq.bands.size > 1) {
                    ArrowPreference(
                        title = "Remove this band",
                        icon = HqIcons.Trash,
                        onClick = { onRemove(eq, index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BandControls(eq: EqSettings, band: EqBand, limitDb: Int, onChange: (EqBand) -> Unit) {
    // Without a type byte in its frames the headset can only do bells.
    if (eq.usesTypeByte) {
        OverlayDropdownPreference(
            title = "Filter",
            items = SHAPES.values.toList(),
            selectedIndex = SHAPES.keys.indexOf(band.shape),
            onSelectedIndexChange = { onChange(band.withShape(SHAPES.keys.elementAt(it))) },
        )
    }
    val hz = EqBandLimits.FREQUENCY_HZ
    CommitSliderPreference(
        title = "Frequency",
        value = log2(band.frequencyHz.coerceIn(hz).toFloat()),
        valueRange = log2(hz.first.toFloat())..log2(hz.last.toFloat()),
        onCommit = { onChange(band.copy(frequencyHz = roundedFrequency(2.0.pow(it.toDouble())))) },
        valueText = { frequencyText(roundedFrequency(2.0.pow(it.toDouble()))) },
    )
    if (band.shape.hasGain) {
        CommitSliderPreference(
            title = "Gain",
            value = band.gainCentiDb / 100f,
            valueRange = -limitDb.toFloat()..limitDb.toFloat(),
            onCommit = { onChange(band.copy(gainCentiDb = (it * 10).roundToInt() * 10)) },
            valueText = { "%.1f dB".format(it) },
        )
    }
    val q = EqBandLimits.Q_HUNDREDTHS
    CommitSliderPreference(
        title = "Width (Q)",
        value = log2(band.qHundredths.coerceIn(q).toFloat()),
        valueRange = log2(q.first.toFloat())..log2(q.last.toFloat()),
        onCommit = { onChange(band.copy(qHundredths = 2f.pow(it).roundToInt().coerceIn(q))) },
        valueText = { "%.2f".format(2f.pow(it) / 100) },
    )
    Note("A low Q reaches far to both sides, a high one changes only the notes next to it.")
}

internal fun frequencyText(hz: Int): String = when {
    hz < 1_000 -> "$hz Hz"
    hz % 1_000 == 0 -> "${hz / 1_000} kHz"
    else -> "${"%.2f".format(hz / 1_000f).trimEnd('0')} kHz"
}

// --- a curve for each noise mode ---

internal fun LazyListScope.SettingsEqModesPage(
    settings: SoundSettings,
    curves: List<String>,
    onCurve: (NoiseMode, String?) -> Unit,
) {
    SettingsGroup(key = "eq-modes", title = "Noise mode") {
        for (mode in listOf(NoiseMode.ANC, NoiseMode.TRANSPARENCY, NoiseMode.OFF)) {
            CurveDropdown(
                title = noiseModeLabel(mode),
                icon = when (mode) {
                    NoiseMode.ANC -> HqIcons.NoiseCancel
                    NoiseMode.TRANSPARENCY -> HqIcons.Transparency
                    NoiseMode.OFF -> HqIcons.Off
                },
                none = "Usual curve",
                curve = settings.modeCurves[mode],
                curves = curves,
                onCurve = { onCurve(mode, it) },
            )
        }
        Note(
            "Noise cancelling and transparency change how the headset sounds, bass most of all. " +
                "The curve switches with the mode while HyperQCY is connected. If you change the " +
                "equaliser yourself, your change stays until the mode changes again.",
        )
    }
}

/** Picks one of the saved curves, or none of them. */
@Composable
internal fun CurveDropdown(
    title: String,
    icon: ImageVector?,
    none: String,
    curve: String?,
    curves: List<String>,
    onCurve: (String?) -> Unit,
) {
    // A deleted curve stays in the list, so the row says what was asked for.
    val names = (listOf(null) + curves + curve).distinct()
    OverlayDropdownPreference(
        items = names.map { it ?: none },
        selectedIndex = names.indexOf(curve),
        title = title,
        summary = when {
            curve != null && curve !in curves -> "This curve was deleted"
            names.size == 1 -> "Save a curve on the sound page to choose it here"
            else -> null
        },
        icon = icon,
        enabled = names.size > 1,
        onSelectedIndexChange = { onCurve(names[it]) },
    )
}

// --- A/B ---

/** Two curves, one tap apart. The caller ends the comparison when the page is left. */
internal fun LazyListScope.SettingsEqComparePage(
    curves: List<NamedCurve>,
    /** Spatial Sound is not a curve, so nothing can be compared with it. */
    spatialSound: Boolean,
    onPlay: (first: ComparedCurve, second: ComparedCurve, playSecond: Boolean, sameLoudness: Boolean) -> Unit,
    onStop: () -> Unit,
    onKeep: (ComparedCurve) -> Unit,
) {
    if (spatialSound) {
        PageItem(key = "compare-spatial") {
            Note("Choose a preset other than Spatial Sound first. It replaces the equaliser.")
        }
        return
    }
    item(key = "compare") {
        val sides = listOf(ComparedCurve.Current, ComparedCurve.Flat) + curves.map { ComparedCurve.Saved(it.name) }
        var first by remember { mutableStateOf<ComparedCurve>(ComparedCurve.Current) }
        var second by remember {
            mutableStateOf(curves.firstOrNull()?.let { ComparedCurve.Saved(it.name) } ?: ComparedCurve.Flat)
        }
        var sameLoudness by remember { mutableStateOf(true) }
        // Null until one of them plays.
        var playing by remember { mutableStateOf<Boolean?>(null) }
        fun play(isSecond: Boolean) {
            playing = isSecond
            onPlay(first, second, isSecond, sameLoudness)
        }
        fun replay() {
            playing?.let(::play)
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            TitledCard("Curves") {
                SideDropdown("A", first, sides) {
                    first = it
                    replay()
                }
                SideDropdown("B", second, sides) {
                    second = it
                    replay()
                }
                SwitchPreference(
                    title = "Equally loud",
                    summary = "The louder of two curves always seems better, so the louder one is turned down",
                    icon = HqIcons.Volume,
                    checked = sameLoudness,
                    onCheckedChange = {
                        sameLoudness = it
                        replay()
                    },
                )
            }
            TitledCard("Listen") {
                Note("Play some music, then switch back and forth.")
                Column(
                    modifier = Modifier.padding(horizontal = HqCardInset, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ModeSelector(
                        options = listOf(ModeOption("A"), ModeOption("B")),
                        selectedIndex = when (playing) {
                            null -> -1
                            false -> 0
                            true -> 1
                        },
                        onSelect = { play(it == 1) },
                    )
                    if (playing != null) {
                        ActionButton(
                            text = if (playing == true) "Keep B" else "Keep A",
                            style = ActionStyle.Primary,
                            onClick = {
                                val kept = if (playing == true) second else first
                                playing = null
                                onKeep(kept)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ActionButton(
                            text = "Back to my curve",
                            onClick = {
                                playing = null
                                onStop()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SideDropdown(
    title: String,
    side: ComparedCurve,
    sides: List<ComparedCurve>,
    onSide: (ComparedCurve) -> Unit,
) {
    OverlayDropdownPreference(
        title = title,
        items = sides.map {
            when (it) {
                ComparedCurve.Current -> "My curve now"
                ComparedCurve.Flat -> "Flat"
                is ComparedCurve.Saved -> it.name
            }
        },
        selectedIndex = sides.indexOf(side).coerceAtLeast(0),
        onSelectedIndexChange = { onSide(sides[it]) },
    )
}

// --- hearing test ---

internal fun LazyListScope.SettingsHearingPage(
    state: HearingState,
    curves: List<NamedCurve>,
    onStart: () -> Unit,
    onHeard: () -> Unit,
    onStop: () -> Unit,
    onSave: (String, SharedEq) -> Unit,
    onApply: (SharedEq) -> Unit,
) {
    val result = state.result
    when {
        state.running -> item(key = "hearing-running") {
            TitledCard("Listening") {
                TestProgress(state.test.progress)
                Note("Press the button each time you hear the two short beeps, however quiet they are.")
                Column(
                    modifier = Modifier.padding(horizontal = HqCardInset, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ActionButton(
                        text = "I hear it",
                        style = ActionStyle.Primary,
                        onClick = onHeard,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ActionButton(text = "Stop", onClick = onStop, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        result != null -> SettingsGroup(key = "hearing-result", title = "Your curve") {
            var naming by remember { mutableStateOf(false) }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                EqCurveChart(curve = result.asCurve(), rangeDb = 8f)
            }
            if (state.test.inaudible.isNotEmpty()) {
                Note(
                    "Not heard at the loudest test level: " +
                        state.test.inaudible.sorted().joinToString(", ") { frequencyText(it) },
                )
            }
            Column(
                modifier = Modifier.padding(horizontal = HqCardInset, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActionButton(
                    text = "Use this curve",
                    style = ActionStyle.Primary,
                    onClick = { onApply(result) },
                    modifier = Modifier.fillMaxWidth(),
                )
                ActionButton(
                    text = "Save to My curves",
                    onClick = { naming = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                ActionButton(text = "Test again", onClick = onStart, modifier = Modifier.fillMaxWidth())
            }
            if (naming) {
                CurveNameDialog(
                    title = "Save to My curves",
                    curves = curves,
                    onSave = {
                        naming = false
                        onSave(it, result)
                    },
                    onDismiss = { naming = false },
                )
            }
        }

        else -> SettingsGroup(key = "hearing-intro", title = "Before you start") {
            state.problem?.let { Note(problemText(it)) }
            ArrowPreference(
                title = "Find a quiet room",
                summary = "Noise around you hides the quiet tones. Noise cancelling helps.",
                icon = HqIcons.NoiseCancel,
            )
            ArrowPreference(
                title = "Wear both sides",
                summary = "The tones play in both ears at once, and the result is one curve for both",
                icon = HqIcons.Headset,
            )
            ArrowPreference(
                title = "Leave the volume alone",
                summary = "The test sets the volume and puts it back, along with your equaliser, when it ends",
                icon = HqIcons.Volume,
            )
            ActionButton(
                text = "Start the test",
                style = ActionStyle.Primary,
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HqCardInset, vertical = 8.dp),
            )
        }
    }
    PageItem(key = "hearing-note") {
        Note(
            "This is not a medical test. It shows which notes you hear less of through this headset, " +
                "not how healthy your ears are. If your hearing worries you, see a doctor.",
        )
    }
}

private fun problemText(problem: HearingProblem): String = when (problem) {
    HearingProblem.NO_HEADSET -> "The headset is not playing the phone's sound. Connect it in the Bluetooth settings first."
    HearingProblem.SPATIAL_SOUND -> "Choose a preset other than Spatial Sound first. It replaces the equaliser."
    HearingProblem.NO_SOUND -> "The phone could not play the test tones."
}

/** Share of the test that is done. */
@Composable
private fun TestProgress(progress: Float) {
    val shown by animateFloatAsState(progress, label = "progress")
    Box(
        Modifier
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(ZeroTheme.colors.outline)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
    ) {
        Box(
            Modifier
                .fillMaxWidth(shown)
                .height(8.dp)
                .clip(CircleShape)
                .background(ZeroTheme.colors.accent),
        )
    }
}

/** A [SettingsGroup] for groups that share state, and so live in one list item. */
@Composable
private fun TitledCard(title: String, rows: @Composable ColumnScope.() -> Unit) {
    Column {
        SmallTitle(text = title)
        Card(insideMargin = PaddingValues(vertical = 6.dp), content = rows)
    }
}
