package dev.hyperqcy.ui.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.VerticalLiquidSlider
import dev.hyperqcy.designsystem.isLiquidVerticalSliderEnabled
import kotlin.math.abs
import kotlin.math.roundToInt

/** One column of the equaliser board. */
internal data class EqBandValue(val frequencyHz: Int, val gainDb: Float)

/**
 * HyperOS/Dolby-style equaliser board: every band is a vertical slider laid out side by
 * side, with its current gain above and its frequency below. The curve in the middle is
 * filled from 0 dB outwards, so boosts and cuts read at a glance.
 *
 * @param step Snap increment in dB; 0 keeps the drag continuous.
 * @param onMove Called while a finger is down with the value under it, and with null when it lifts.
 * @param onCommit Called once when the finger lifts, with the snapped value.
 */
@Composable
internal fun EqBandsBoard(
    bands: List<EqBandValue>,
    range: ClosedFloatingPointRange<Float>,
    onCommit: (index: Int, gainDb: Float) -> Unit,
    modifier: Modifier = Modifier,
    step: Float = 0f,
    onMove: (index: Int, gainDb: Float?) -> Unit = { _, _ -> },
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        bands.forEachIndexed { index, band ->
            key(band.frequencyHz) {
                EqBandColumn(
                    label = formatFrequency(band.frequencyHz),
                    gainDb = band.gainDb,
                    range = range,
                    step = step,
                    onMove = { onMove(index, it) },
                    onCommit = { onCommit(index, it) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun EqBandColumn(
    label: String,
    gainDb: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onMove: (Float?) -> Unit,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draggingValue by remember { mutableStateOf<Float?>(null) }
    // pointerInput outlives recompositions, so read the latest callback from a state
    // instead of capturing the one from the composition that started the gesture.
    val currentOnCommit by rememberUpdatedState(onCommit)
    val currentOnMove by rememberUpdatedState(onMove)
    fun drag(value: Float?) {
        draggingValue = value
        currentOnMove(value)
    }
    val shown = (draggingValue ?: gainDb).coerceIn(range.start, range.endInclusive)
    val colors = ZeroTheme.colors
    val active = abs(shown) > 0.05f

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = formatDb(shown),
            style = ZeroTheme.typography.caption,
            color = if (active) colors.accent else colors.contentMuted,
            fontSize = 10.sp,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        if (isLiquidVerticalSliderEnabled()) {
            VerticalLiquidSlider(
                value = shown,
                valueRange = range,
                step = step,
                onValueChange = { drag(it) },
                onCommit = {
                    drag(null)
                    currentOnCommit(it)
                },
                onCancel = { drag(null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .pointerInput(range, step) {
                        fun valueAt(y: Float): Float {
                            val height = size.height.toFloat().coerceAtLeast(1f)
                            val fraction = (1f - y / height).coerceIn(0f, 1f)
                            val raw = range.start + fraction * (range.endInclusive - range.start)
                            val snapped = if (step > 0f) {
                                (raw / step).roundToInt() * step
                            } else {
                                raw
                            }
                            return snapped.coerceIn(range.start, range.endInclusive)
                        }
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            drag(valueAt(down.position.y))
                            down.consume()
                            val completed = drag(down.id) { change ->
                                drag(valueAt(change.position.y))
                                change.consume()
                            }
                            val finished = draggingValue
                            drag(null)
                            if (completed && finished != null) currentOnCommit(finished)
                        }
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val trackWidth = 5.dp.toPx()
                    val thumbRadius = 8.dp.toPx()
                    val centreX = size.width / 2f
                    val usableTop = thumbRadius + 1.dp.toPx()
                    val usableBottom = size.height - thumbRadius - 1.dp.toPx()
                    val usableHeight = (usableBottom - usableTop).coerceAtLeast(1f)
                    val midY = usableTop + usableHeight / 2f
                    val span = (range.endInclusive - range.start).coerceAtLeast(0.001f)

                    fun yOf(db: Float): Float {
                        val fraction = ((db - range.start) / span).coerceIn(0f, 1f)
                        return usableBottom - fraction * usableHeight
                    }

                    drawRoundRect(
                        color = colors.outline.copy(alpha = 0.40f),
                        topLeft = Offset(centreX - trackWidth / 2f, usableTop),
                        size = Size(trackWidth, usableHeight),
                        cornerRadius = CornerRadius(trackWidth / 2f),
                    )
                    drawRoundRect(
                        color = colors.outline.copy(alpha = 0.65f),
                        topLeft = Offset(centreX - 6.dp.toPx(), midY - 0.75.dp.toPx()),
                        size = Size(12.dp.toPx(), 1.5.dp.toPx()),
                        cornerRadius = CornerRadius(1.dp.toPx()),
                    )

                    val y = yOf(shown)
                    val fillTop = minOf(midY, y)
                    val fillBottom = maxOf(midY, y)
                    if (fillBottom - fillTop > 0.5f) {
                        drawRoundRect(
                            color = colors.accent,
                            topLeft = Offset(centreX - trackWidth / 2f, fillTop),
                            size = Size(trackWidth, fillBottom - fillTop),
                            cornerRadius = CornerRadius(trackWidth / 2f),
                        )
                    }
                    drawCircle(
                        color = colors.page,
                        radius = thumbRadius + 2.dp.toPx(),
                        center = Offset(centreX, y),
                    )
                    drawCircle(
                        color = colors.accent,
                        radius = thumbRadius,
                        center = Offset(centreX, y),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = ZeroTheme.typography.caption,
            color = colors.contentMuted,
            fontSize = 10.sp,
            maxLines = 1,
        )
    }
}

private fun formatDb(db: Float): String =
    if (abs(db) < 0.05f) "0" else String.format("%+.1f", db)

private fun formatFrequency(hz: Int): String {
    if (hz < 1000) return "$hz"
    val k = hz / 1000f
    return if (abs(k - k.roundToInt()) < 0.05f) {
        "${k.roundToInt()}k"
    } else {
        String.format("%.1fk", k)
    }
}
