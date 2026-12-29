package dev.hyperqcy.ui.pages

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.HqCardInset
import dev.hyperqcy.designsystem.HqIcon
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.hqSurface
import dev.hyperqcy.protocol.EqPresetCurve
import kotlinx.coroutines.delay
import kotlin.math.abs

/** One preset of [PresetStrip]: its name, and what it sounds like when a curve for it is known. */
internal class PresetCard(val name: String, val curve: EqPresetCurve?)

/**
 * The presets side by side, each with a small picture of its curve, so that they can be told apart
 * before they are heard. The strip runs to the edges of the screen and starts at the one in use.
 */
@Composable
internal fun PresetStrip(
    presets: List<PresetCard>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 1).coerceAtLeast(0))
    // Bigger text gets a wider card before it gets an ellipsis.
    val cardWidth = 112.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    LazyRow(
        modifier = modifier.bleed(PageInset).selectableGroup(),
        state = list,
        contentPadding = PaddingValues(horizontal = PageInset),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(presets, key = { _, preset -> preset.name }) { index, preset ->
            PresetTile(preset, selected = index == selectedIndex, width = cardWidth) { onSelect(index) }
        }
    }
}

@Composable
private fun PresetTile(preset: PresetCard, selected: Boolean, width: Dp, onClick: () -> Unit) {
    val colors = ZeroTheme.colors
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(20.dp)
    val ring by animateColorAsState(if (selected) colors.accent else Color.Transparent, label = "preset-ring")
    val ink by animateColorAsState(if (selected) colors.accent else colors.contentMuted, label = "preset-ink")
    Column(
        modifier = Modifier
            .width(width)
            .hqSurface(shape)
            .border(1.5.dp, ring, shape)
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton) {
                if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(38.dp), contentAlignment = Alignment.CenterStart) {
            if (preset.curve != null) MiniCurve(preset.curve, ink) else HqIcon(HqIcons.Tune, tint = ink, size = 24.dp)
        }
        Text(
            text = preset.name,
            color = if (selected) colors.content else colors.contentMuted,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** The shape of a curve and nothing else. */
@Composable
private fun MiniCurve(curve: EqPresetCurve, color: Color) {
    val points = remember(curve) { responseSamples(curve, MINI_SAMPLES) }
    val top = remember(points) { points.maxOf { abs(it) }.coerceAtLeast(6f) }
    val zero = ZeroTheme.colors.outline
    Canvas(Modifier.fillMaxWidth().height(38.dp)) {
        val stroke = 2.dp.toPx()
        val mid = size.height / 2f
        drawLine(
            zero,
            start = Offset(0f, mid),
            end = Offset(size.width, mid),
            strokeWidth = 1.dp.toPx(),
        )
        val line = Path()
        points.forEachIndexed { index, db ->
            val x = size.width * index / (points.size - 1)
            val y = mid - db / top * (mid - stroke)
            if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        drawPath(line, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * The curve and the bands that shape it, as one instrument: the curve follows the finger while a
 * band moves, and the headset is written to once, when the finger lifts.
 *
 * @param editable The curve the [bands] make by themselves; it is what a change starts from, and
 *   differs from [drawn] while a preset of the vendor is selected.
 */
@Composable
internal fun EqInstrument(
    name: String,
    caption: String?,
    drawn: DrawnCurve?,
    editable: EqPresetCurve?,
    bands: List<EqBandValue>,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onCommit: (index: Int, gainDb: Float) -> Unit,
) {
    var moving by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    // The value just let go of, kept until the headset answers so that the band does not jump back.
    var held by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    LaunchedEffect(bands, held) {
        val (index, gain) = held ?: return@LaunchedEffect
        if (abs((bands.getOrNull(index)?.gainDb ?: gain) - gain) >= 0.05f) delay(HOLD_MS)
        held = null
    }
    val change = moving ?: held
    val shown = if (change == null || editable == null || change.first !in editable.bands.indices) {
        drawn?.curve
    } else {
        editable.copy(
            bands = editable.bands.mapIndexed { index, band ->
                if (index == change.first) band.copy(gainDb = change.second) else band
            },
        )
    }
    Column(Modifier.padding(horizontal = HqCardInset).padding(top = 12.dp, bottom = 6.dp)) {
        Text(text = name, color = ZeroTheme.colors.content, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (caption != null) {
            Text(
                text = caption,
                color = ZeroTheme.colors.contentMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (shown != null) {
            EqCurveChart(
                curve = shown,
                rangeDb = drawn?.rangeDb ?: 8f,
                modifier = Modifier.padding(top = 16.dp),
                height = 184.dp,
                live = moving != null,
            )
        }
    }
    if (bands.isNotEmpty()) {
        EqBandsBoard(
            bands = bands.mapIndexed { index, band ->
                if (index == held?.first) band.copy(gainDb = held?.second ?: band.gainDb) else band
            },
            range = range,
            step = step,
            onMove = { index, gain -> moving = gain?.let { index to it } },
            onCommit = { index, gain ->
                held = index to gain
                onCommit(index, gain)
            },
        )
    }
}

/** Space between the page's edge and its cards; see `SettingsPageScaffold`. */
private val PageInset = 14.dp

/** Lets a row run past the page's side padding, to the edges of the screen. */
private fun Modifier.bleed(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra),
    )
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

private const val MINI_SAMPLES = 40
private const val HOLD_MS = 700L
