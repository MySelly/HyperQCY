package dev.hyperqcy.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeroui.kit.glass.LocalLiquidIntensity
import com.zeroui.kit.glass.isLiquidEnabled
import com.zeroui.kit.glass.liquidGlass
import com.zeroui.kit.glass.liquidSource
import com.zeroui.kit.glass.rememberLiquidBackdrop
import com.zeroui.kit.theme.ZeroTheme
import kotlin.math.roundToInt

/** True when the vertical equaliser slider should use the liquid-glass look. */
@Composable
fun isLiquidVerticalSliderEnabled(): Boolean = isLiquidEnabled()

/**
 * Vertical equaliser slider with the same liquid-glass knob as [LiquidSlider], drawn over
 * its own track so it works on every page without needing a card backdrop.
 *
 * @param value Current gain in dB.
 * @param valueRange Allowed gain range in dB.
 * @param step Snap increment in dB; 0 keeps the drag continuous.
 * @param onValueChange Called while dragging with the snapped value.
 * @param onCommit Called once when the finger lifts.
 */
@Composable
fun VerticalLiquidSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float,
    onValueChange: (Float) -> Unit,
    onCommit: (Float) -> Unit,
    onCancel: () -> Unit = {},
    modifier: Modifier = Modifier,
    knobWidth: Dp = 18.dp,
    knobHeight: Dp = 30.dp,
) {
    val colors = ZeroTheme.colors
    val backdrop = rememberLiquidBackdrop()
    val intensity = LocalLiquidIntensity.current
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnCommit by rememberUpdatedState(onCommit)
    val currentOnCancel by rememberUpdatedState(onCancel)
    var pressed by remember { mutableStateOf(false) }
    val pressProgress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 800f),
        label = "eq-slider-press",
    )
    val shown = value.coerceIn(valueRange.start, valueRange.endInclusive)

    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier) {
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val knobRadiusPx = with(density) { (knobHeight / 2f).toPx() }
        val usableTop = knobRadiusPx + with(density) { 1.dp.toPx() }
        val usableBottom = heightPx - usableTop
        val usableHeight = (usableBottom - usableTop).coerceAtLeast(1f)
        val midY = usableTop + usableHeight / 2f
        val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.001f)

        fun valueAt(y: Float): Float {
            val fraction = ((usableBottom - y) / usableHeight).coerceIn(0f, 1f)
            val raw = valueRange.start + fraction * span
            val snapped = if (step > 0f) (raw / step).roundToInt() * step else raw
            return snapped.coerceIn(valueRange.start, valueRange.endInclusive)
        }

        fun yOf(db: Float): Float {
            val fraction = ((db - valueRange.start) / span).coerceIn(0f, 1f)
            return usableBottom - fraction * usableHeight
        }

        val knobY = yOf(shown)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(valueRange, step, heightPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        pressed = true
                        val startValue = valueAt(down.position.y)
                        currentOnValueChange(startValue)
                        down.consume()
                        var finished = startValue
                        val completed = drag(down.id) { change ->
                            finished = valueAt(change.position.y)
                            currentOnValueChange(finished)
                            change.consume()
                        }
                        pressed = false
                        if (completed) currentOnCommit(finished) else currentOnCancel()
                    }
                },
        ) {
            // Track layer: the glass knob refracts what is drawn here.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidSource(backdrop),
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val trackWidth = 5.dp.toPx()
                    val centreX = size.width / 2f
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
                    val fillTop = minOf(midY, knobY)
                    val fillBottom = maxOf(midY, knobY)
                    if (fillBottom - fillTop > 0.5f) {
                        drawRoundRect(
                            color = colors.accent,
                            topLeft = Offset(centreX - trackWidth / 2f, fillTop),
                            size = Size(trackWidth, fillBottom - fillTop),
                            cornerRadius = CornerRadius(trackWidth / 2f),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        translationY = knobY - knobHeight.toPx() / 2f
                        val scale = 1f + 0.25f * pressProgress
                        scaleX = scale
                        scaleY = scale
                    }
                    .size(knobWidth, knobHeight)
                    .liquidGlass(
                        backdrop = backdrop,
                        shape = { RoundedCornerShape(percent = 50) },
                        tint = Color.White.copy(alpha = 1f - pressProgress),
                        blurRadius = 8.dp,
                        refractionHeight = 10.dp,
                        refractionAmount = 14.dp,
                        intensity = intensity,
                    ),
            )
        }
    }
}
