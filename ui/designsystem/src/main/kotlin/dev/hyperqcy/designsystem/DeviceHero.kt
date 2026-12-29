package dev.hyperqcy.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.LocalIsDark
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.i18n.tr
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** What the headset does with the sound around the wearer. */
enum class Ambience {
    /** Noise cancelling: outside sound stops at the cups. */
    Quiet,

    /** Transparency: outside sound passes through. */
    Open,

    /** Neither, or not reported. */
    Neutral,
}

/** Shape of the headset in the illustration. */
enum class HeadsetShape { Headphones, Earbuds }

/** Colour of the home page while [ambience] is active; the user's accent drives the main one. */
@Composable
fun ambienceTint(ambience: Ambience): Color {
    val colors = ZeroTheme.colors
    val teal = if (LocalIsDark.current) Color(0xFF6FD3BC) else Color(0xFF16806B)
    return when (ambience) {
        Ambience.Quiet -> colors.accent
        Ambience.Open -> lerp(teal, colors.accent, 0.15f)
        Ambience.Neutral -> lerp(colors.contentMuted, colors.accent, 0.12f)
    }
}

/**
 * One battery: an earbud, the charging case, or the whole headset.
 *
 * @param label short caption ("Left", "Right", "Case", "Battery")
 * @param percent charge level 0..100
 * @param charging whether the cell is currently charging
 */
@Immutable
data class BatteryCell(
    val label: String,
    val percent: Int,
    val charging: Boolean,
)

/**
 * The top of the home page: the headset itself, the sound around it, and its charge.
 *
 * The waves are the noise mode drawn literally. They die out before the cups while noise
 * cancelling is on, run straight through in transparency, and stay faint otherwise.
 */
@Composable
fun DeviceHero(
    shape: HeadsetShape,
    ambience: Ambience,
    cells: List<BatteryCell>,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        HeadsetIllustration(shape, ambience, Modifier.fillMaxWidth().height(208.dp))
        Spacer(Modifier.height(14.dp))
        when {
            cells.isEmpty() -> Text(
                text = "Battery not reported yet",
                color = ZeroTheme.colors.contentMuted,
                fontSize = 14.sp,
            )
            cells.size == 1 -> SingleBattery(cells.first())
            else -> Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                cells.forEach { BatteryColumn(it, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun batteryColor(cell: BatteryCell): Color = when {
    cell.charging -> ZeroTheme.colors.success
    cell.percent <= 15 -> ZeroTheme.colors.danger
    else -> ZeroTheme.colors.content
}

@Composable
private fun SingleBattery(cell: BatteryCell) {
    val label = tr(cell.label)
    Column(
        Modifier.clearAndSetSemantics { contentDescription = "$label ${cell.percent}%" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Figure(cell, 60)
        Spacer(Modifier.height(8.dp))
        ChargeBar(cell, Modifier.width(148.dp))
    }
}

@Composable
private fun BatteryColumn(cell: BatteryCell, modifier: Modifier) {
    val label = tr(cell.label)
    Column(modifier.clearAndSetSemantics { contentDescription = "$label ${cell.percent}%" }) {
        Text(text = cell.label, color = ZeroTheme.colors.contentMuted, fontSize = 13.sp, maxLines = 1)
        Figure(cell, 32)
        Spacer(Modifier.height(6.dp))
        ChargeBar(cell, Modifier.fillMaxWidth())
    }
}

/** The number, with its unit set small so the digits carry the reading. */
@Composable
private fun Figure(cell: BatteryCell, size: Int) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = cell.percent.coerceIn(0, 100).toString(),
            fontSize = size.sp,
            fontWeight = FontWeight.Light,
            color = ZeroTheme.colors.content,
            modifier = Modifier.alignByBaseline(),
        )
        Text(
            text = "%",
            fontSize = (size * 0.42f).sp,
            color = ZeroTheme.colors.contentMuted,
            modifier = Modifier.alignByBaseline().padding(start = 3.dp),
        )
        if (cell.charging) {
            HqIcon(
                HqIcons.Bolt,
                tint = ZeroTheme.colors.success,
                size = (size * 0.45f).dp,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
    }
}

@Composable
private fun ChargeBar(cell: BatteryCell, modifier: Modifier) {
    val fraction by animateFloatAsState(cell.percent.coerceIn(0, 100) / 100f, tween(700), label = "charge")
    Box(modifier.height(5.dp).clip(CircleShape).background(ZeroTheme.colors.content.copy(alpha = 0.13f))) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .clip(CircleShape)
                .background(batteryColor(cell).copy(alpha = 0.92f)),
        )
    }
}

/** Slow phase of the waves in turns; fixed when the user asked for less motion. */
@Composable
private fun rememberWavePhase(): State<Float> {
    if (LocalReducedMotion.current) return remember { mutableFloatStateOf(0.18f) }
    return rememberInfiniteTransition(label = "waves").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(7_000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
}

/** The headset and the sound reaching it. Decorative on its own; also used while searching. */
@Composable
fun HeadsetIllustration(shape: HeadsetShape, ambience: Ambience, modifier: Modifier = Modifier) {
    val dark = LocalIsDark.current
    val colors = ZeroTheme.colors
    val tint by animateColorAsState(ambienceTint(ambience), tween(600), label = "hero-tint")
    // 0 = stops at the cups, 1 = passes through.
    val through by animateFloatAsState(
        when (ambience) {
            Ambience.Quiet -> 0f
            Ambience.Open -> 1f
            Ambience.Neutral -> 0.35f
        },
        tween(800),
        label = "through",
    )
    val strength by animateFloatAsState(if (ambience == Ambience.Neutral) 0.45f else 1f, tween(800), label = "strength")
    val phase = rememberWavePhase()
    val shell = if (dark) Color(0xFF3A3F47) else Color(0xFFF6F7F9)
    val shade = if (dark) Color(0xFF15181C) else Color(0xFFB9C0C9)
    val wave = remember { Path() }
    Canvas(modifier) {
        val unit = size.height / 200f
        val center = Offset(size.width / 2f, size.height / 2f)
        val half = (if (shape == HeadsetShape.Headphones) 70f else 60f) * unit
        drawWaves(wave, center, half, unit, tint, through, strength, phase.value)
        when (shape) {
            HeadsetShape.Headphones -> drawHeadphones(center, unit, shell, shade, tint)
            HeadsetShape.Earbuds -> drawEarbuds(center, unit, shell, shade, tint)
        }
    }
}

private fun DrawScope.drawWaves(
    path: Path,
    center: Offset,
    half: Float,
    unit: Float,
    tint: Color,
    through: Float,
    strength: Float,
    phase: Float,
) {
    val step = 3f * unit
    val reach = size.width / 2f
    val y0 = center.y + 26f * unit
    // Three lines whose periods divide the loop evenly, so the animation has no seam.
    val lines = listOf(Triple(17f, 1f, 1), Triple(11f, 0.62f, 2), Triple(6f, 0.38f, -1))
    for ((amplitude, alpha, turns) in lines) {
        path.rewind()
        var x = 0f
        var first = true
        while (x <= size.width) {
            val distance = abs(x - center.x)
            // Outside the headset the sound arrives; it settles over the last stretch.
            val outside = ((distance - half) / (reach - half)).coerceIn(0f, 1f)
            val arrive = outside * outside * (3 - 2 * outside)
            val envelope = through * 0.62f + (1 - through) * arrive
            val angle = (x / size.width * (3.2f + amplitude / 9f) - phase * turns) * 2f * PI.toFloat()
            val ripple = 0.72f + 0.28f * sin(x / size.width * 9f * PI.toFloat())
            val y = y0 + sin(angle) * amplitude * unit * envelope * ripple
            if (first) path.moveTo(x, y) else path.lineTo(x, y)
            first = false
            x += step
        }
        val edge = tint.copy(alpha = 0f)
        val body = tint.copy(alpha = alpha * strength)
        val inner = tint.copy(alpha = alpha * strength * (0.12f + 0.7f * through))
        val cup = (half / size.width).coerceIn(0f, 0.45f)
        drawPath(
            path,
            brush = Brush.horizontalGradient(
                0f to edge,
                0.16f to body,
                (0.5f - cup) to inner,
                (0.5f + cup) to inner,
                0.84f to body,
                1f to edge,
            ),
            style = Stroke(width = 1.8f * unit, cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawHeadphones(c: Offset, u: Float, shell: Color, shade: Color, tint: Color) {
    fun p(x: Float, y: Float) = Offset(c.x + x * u, c.y + y * u)
    val band = Path().apply {
        val a = p(-66f, 14f)
        moveTo(a.x, a.y)
        val c1 = p(-72f, -62f); val c2 = p(-38f, -88f); val top = p(0f, -88f)
        cubicTo(c1.x, c1.y, c2.x, c2.y, top.x, top.y)
        val c3 = p(38f, -88f); val c4 = p(72f, -62f); val b = p(66f, 14f)
        cubicTo(c3.x, c3.y, c4.x, c4.y, b.x, b.y)
    }
    val metal = Brush.verticalGradient(listOf(lerp(shell, Color.White, 0.18f), shade), c.y - 90f * u, c.y + 20f * u)
    drawPath(band, metal, style = Stroke(13f * u, cap = StrokeCap.Round))
    drawPath(band, Color.White.copy(alpha = 0.16f), style = Stroke(2f * u, cap = StrokeCap.Round))
    // Padding under the crown.
    drawArc(
        color = shade,
        startAngle = 222f,
        sweepAngle = 96f,
        useCenter = false,
        topLeft = p(-57f, -78f),
        size = Size(114f * u, 118f * u),
        style = Stroke(9f * u, cap = StrokeCap.Round),
    )
    for (side in listOf(-1f, 1f)) {
        val pivot = p(side * 66f, 34f)
        rotate(side * -5f, pivot) {
            // Cushion, facing the wearer.
            drawRoundRect(
                color = shade,
                topLeft = p(side * 50f - 11f, -8f),
                size = Size(22f * u, 86f * u),
                cornerRadius = CornerRadius(11f * u),
            )
            // Cup.
            val left = p(side * 71f - 17f, -14f)
            val cup = Size(34f * u, 98f * u)
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    if (side < 0) listOf(shell, lerp(shell, shade, 0.55f)) else listOf(lerp(shell, shade, 0.55f), shell),
                    left.x,
                    left.x + cup.width,
                ),
                topLeft = left,
                size = cup,
                cornerRadius = CornerRadius(17f * u),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.14f),
                topLeft = left,
                size = cup,
                cornerRadius = CornerRadius(17f * u),
                style = Stroke(1.2f * u),
            )
            // Light on the outer edge takes the colour of the current mode.
            drawRoundRect(
                color = tint,
                topLeft = p(side * 80f - 1.6f, 12f),
                size = Size(3.2f * u, 46f * u),
                cornerRadius = CornerRadius(1.6f * u),
            )
        }
    }
}

private fun DrawScope.drawEarbuds(c: Offset, u: Float, shell: Color, shade: Color, tint: Color) {
    fun p(x: Float, y: Float) = Offset(c.x + x * u, c.y + y * u)
    for (side in listOf(-1f, 1f)) {
        rotate(side * 9f, p(side * 42f, 0f)) {
            // Silicone tip, facing inwards.
            rotate(side * -24f, p(side * 22f, -22f)) {
                drawRoundRect(shade, p(side * 17f - 12f, -39f), Size(24f * u, 34f * u), CornerRadius(12f * u))
            }
            // Stem, then the body over it.
            val stem = p(side * 52f - 11f, -24f)
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(lerp(shell, shade, 0.2f), lerp(shell, shade, 0.7f)), stem.y, stem.y + 104f * u),
                topLeft = stem,
                size = Size(22f * u, 104f * u),
                cornerRadius = CornerRadius(11f * u),
            )
            val body = Rect(p(side * 42f - 27f, -62f), Size(54f * u, 60f * u))
            drawOval(
                brush = Brush.radialGradient(
                    listOf(lerp(shell, Color.White, 0.2f).compositeOver(shell), lerp(shell, shade, 0.5f)),
                    center = Offset(body.left + body.width * 0.38f, body.top + body.height * 0.28f),
                    radius = body.width * 0.85f,
                ),
                topLeft = body.topLeft,
                size = body.size,
            )
            drawOval(Color.White.copy(alpha = 0.14f), body.topLeft, body.size, style = Stroke(1.2f * u))
            drawRoundRect(tint, p(side * 52f - 1.6f, 34f), Size(3.2f * u, 26f * u), CornerRadius(1.6f * u))
        }
    }
}
