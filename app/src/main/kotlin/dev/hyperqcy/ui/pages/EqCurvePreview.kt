package dev.hyperqcy.ui.pages

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.cardFill
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.EqCurveBand
import dev.hyperqcy.protocol.EqPanelPresets
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.EqPresetCurve
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.asCurve
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow

private const val MIN_HZ = 20.0
private const val MAX_HZ = 20_000.0
private const val SAMPLES = 96

/** A curve and whether it is the vendor's published preset or what the headset reported. */
internal class DrawnCurve(val curve: EqPresetCurve, val isVendorPreset: Boolean, val rangeDb: Float)

/**
 * The curve to draw for a parametric equaliser.
 *
 * A preset's shape lives on the headset, and the readback only carries its index, so the chart
 * draws the curve the vendor panel publishes for that preset. On the user curve the reported
 * bands are drawn instead. Null when neither is known.
 */
internal fun drawnCurve(deviceName: String?, eq: EqSettings): DrawnCurve? {
    val preset = if (EqPreset.isCustom(deviceName, eq.index)) {
        null
    } else {
        EqPanelPresets.curveFor(deviceName, eq.index)
    }
    val curve = preset ?: eq.takeIf { it.bands.isNotEmpty() }?.asCurve() ?: return null
    return DrawnCurve(curve, isVendorPreset = preset != null, rangeDb = 8f)
}

/**
 * The curve to draw for the SDK graphic equaliser. While a preset is selected the headset answers
 * with filler gains, so without a published shape for it there is nothing honest to draw.
 */
internal fun drawnCurve(deviceName: String?, eq: ClassicEqualizer): DrawnCurve? {
    val range = ClassicEqualizer.GAIN_LIMIT_DB.toFloat()
    val preset = if (eq.isCustom) null else EqPanelPresets.curveFor(deviceName, eq.mode and 0xFF)
    if (preset != null) return DrawnCurve(preset, isVendorPreset = true, rangeDb = range)
    if (eq.isPresetFill) return null
    return DrawnCurve(
        curve = EqPresetCurve(
            name = "Current curve",
            bands = ClassicEqualizer.BAND_FREQUENCIES_HZ.indices.map { index ->
                EqCurveBand(ClassicEqualizer.BAND_FREQUENCIES_HZ[index], eq.gains[index].toFloat())
            },
        ),
        isVendorPreset = false,
        rangeDb = range,
    )
}

/** The response in dB at [count] + 1 frequencies, evenly spaced to the ear, from 20 Hz to 20 kHz. */
internal fun responseSamples(curve: EqPresetCurve, count: Int): FloatArray = FloatArray(count + 1) { i ->
    curve.responseDb(MIN_HZ * (MAX_HZ / MIN_HZ).pow(i / count.toDouble())).toFloat()
}

/**
 * Frequency response from 20 Hz to 20 kHz on a logarithmic axis, morphing from one curve to the
 * next. The dots mark the band centres. [axis] adds the frequency labels and the ±dB guides;
 * without it the drawing is a small picture of the sound rather than something to read off. While
 * [live] is set the curve is being shaped by hand and follows at once.
 */
@Composable
internal fun EqCurveChart(
    curve: EqPresetCurve,
    rangeDb: Float,
    modifier: Modifier = Modifier,
    height: Dp = 168.dp,
    axis: Boolean = true,
    lineColor: Color = ZeroTheme.colors.accent,
    live: Boolean = false,
) {
    val colors = ZeroTheme.colors
    val card = cardFill
    val reducedMotion = LocalReducedMotion.current
    val target = remember(curve) {
        responseSamples(curve, SAMPLES)
    }
    // Some published presets reach past the usual range; widen the axis rather than cut them off.
    val fitted = maxOf(rangeDb, ceil(target.maxOf { abs(it) } / 4f) * 4f, 1f)
    val maxDb by animateFloatAsState(
        targetValue = fitted,
        animationSpec = tween(if (reducedMotion) 0 else 360),
        label = "eq-range",
    )
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (to.contentEquals(target)) return@LaunchedEffect
        if (live) {
            from = target
            to = target
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        val t = progress.value
        from = FloatArray(SAMPLES + 1) { from[it] + (to[it] - from[it]) * t }
        to = target
        progress.snapTo(if (reducedMotion) 1f else 0f)
        progress.animateTo(1f, tween(360))
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(modifier = Modifier.fillMaxWidth().height(height)) {
            val width = size.width
            val full = size.height
            val midY = full / 2f
            val span = full / 2f - 6.dp.toPx()
            val t = progress.value

            fun xOf(hz: Double): Float =
                ((log10(hz.coerceIn(MIN_HZ, MAX_HZ) / MIN_HZ) / log10(MAX_HZ / MIN_HZ)) * width).toFloat()

            fun yOf(db: Float): Float = midY - (db / maxDb).coerceIn(-1f, 1f) * span

            fun shown(index: Int): Float = from[index] + (to[index] - from[index]) * t

            if (axis) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx()))
                for (hz in listOf(100.0, 1_000.0, 10_000.0)) {
                    drawLine(colors.outline, Offset(xOf(hz), 0f), Offset(xOf(hz), full), 1f, pathEffect = dash)
                }
                for (part in listOf(-0.5f, 0.5f)) {
                    val y = yOf(maxDb * part)
                    drawLine(colors.outline, Offset(0f, y), Offset(width, y), 1f, pathEffect = dash)
                }
            }
            drawLine(colors.outline, Offset(0f, midY), Offset(width, midY), 1.dp.toPx())

            val line = Path()
            for (i in 0..SAMPLES) {
                val x = width * i / SAMPLES
                val y = yOf(shown(i))
                if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
            }
            val fill = Path().apply {
                addPath(line)
                lineTo(width, midY)
                lineTo(0f, midY)
                close()
            }
            // Strongest away from the zero line, so a boost and a cut both read as an amount.
            drawPath(
                fill,
                Brush.verticalGradient(
                    0f to lineColor.copy(alpha = 0.42f),
                    0.5f to lineColor.copy(alpha = 0.04f),
                    1f to lineColor.copy(alpha = 0.42f),
                ),
            )
            drawPath(
                line,
                color = lineColor,
                style = Stroke(
                    width = (if (axis) 2.5.dp else 2.dp).toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            if (axis) {
                for (band in curve.bands) {
                    val x = xOf(band.frequencyHz.toDouble())
                    val index = (x / width * SAMPLES).toInt().coerceIn(0, SAMPLES)
                    val center = Offset(x, yOf(shown(index)))
                    drawCircle(card, radius = 4.5.dp.toPx(), center = center)
                    drawCircle(lineColor, radius = 3.dp.toPx(), center = center)
                }
            }
        }
        if (axis) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (label in listOf("20 Hz", "1 kHz", "20 kHz")) {
                    Text(text = label, color = colors.contentMuted, fontSize = 11.sp)
                }
            }
        }
    }
}

/** [EqCurveChart] with the padding it needs as the content of a card, and a line saying what it is. */
@Composable
internal fun EqCurveCard(drawn: DrawnCurve, caption: String) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)) {
        Text(
            text = caption,
            color = ZeroTheme.colors.contentMuted,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 14.dp),
        )
        EqCurveChart(curve = drawn.curve, rangeDb = drawn.rangeDb)
    }
}
