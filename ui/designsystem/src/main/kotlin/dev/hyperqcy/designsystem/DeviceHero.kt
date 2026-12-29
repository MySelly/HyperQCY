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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.LocalIsDark
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.i18n.tr
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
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
 * The charge is a gauge around the headset, and the gauge is also the wall the waves meet: they
 * die out before it while noise cancelling is on, run straight through in transparency, and stay
 * faint otherwise. Earbuds charge apart, so each of them and the case get a gauge of their own.
 */
@Composable
fun DeviceHero(
    shape: HeadsetShape,
    ambience: Ambience,
    cells: List<BatteryCell>,
    modifier: Modifier = Modifier,
) {
    val single = cells.singleOrNull()
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.TopCenter) {
            GaugedHeadset(shape, ambience, single, whole = cells.size > 1)
            if (cells.size <= 1) GaugeReading(single, Modifier.align(Alignment.BottomCenter))
        }
        if (cells.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                cells.forEach { SmallGauge(it) }
            }
        }
    }
}

@Composable
private fun batteryColor(cell: BatteryCell, calm: Color): Color = when {
    cell.charging -> ZeroTheme.colors.success
    cell.percent <= 15 -> ZeroTheme.colors.danger
    else -> calm
}

/** The reading of a one-battery headset, standing in the opening of its gauge. */
@Composable
private fun GaugeReading(cell: BatteryCell?, modifier: Modifier) {
    val colors = ZeroTheme.colors
    if (cell == null) {
        Text("Battery not reported yet", modifier, color = colors.contentMuted, fontSize = 13.sp)
        return
    }
    val label = tr(cell.label)
    Column(
        modifier.clearAndSetSemantics { contentDescription = "$label ${cell.percent}%" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row {
            Text(
                text = cell.percent.coerceIn(0, 100).toString(),
                color = colors.content,
                fontSize = boundedSp(50.dp, most = 1f),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.alignByBaseline(),
            )
            Text(
                text = "%",
                color = colors.contentMuted,
                fontSize = boundedSp(22.dp, most = 1f),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.alignByBaseline().padding(start = 2.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (cell.charging) HqIcon(HqIcons.Bolt, tint = colors.success, size = 16.dp)
            Text(
                text = if (cell.charging) "Charging" else cell.label,
                color = if (cell.charging) colors.success else colors.contentMuted,
                fontSize = boundedSp(13.dp, most = 1.3f),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** An earbud's or the case's charge: a ring with the figure inside and its name below. */
@Composable
private fun SmallGauge(cell: BatteryCell) {
    val colors = ZeroTheme.colors
    val label = tr(cell.label)
    val fraction by animateFloatAsState(cell.percent.coerceIn(0, 100) / 100f, tween(900), label = "charge")
    val color = batteryColor(cell, colors.accent)
    Column(
        Modifier.clearAndSetSemantics { contentDescription = "$label ${cell.percent}%" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                val stroke = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
                drawArc(color.copy(alpha = 0.16f), 0f, 360f, false, style = stroke)
                if (fraction > 0f) drawArc(color, -90f, 360f * fraction, false, style = stroke)
            }
            Text(
                text = cell.percent.coerceIn(0, 100).toString(),
                color = colors.content,
                fontSize = boundedSp(23.dp),
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (cell.charging) HqIcon(HqIcons.Bolt, tint = colors.success, size = 15.dp)
            Text(
                text = cell.label,
                color = colors.contentMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

private val RingRadius = 116.dp

/** Degrees the gauge covers; the rest is left open at the bottom for the reading. */
private const val GAUGE_SWEEP = 264f
private const val GAUGE_START = 90f + (360f - GAUGE_SWEEP) / 2f

@Composable
private fun GaugedHeadset(shape: HeadsetShape, ambience: Ambience, cell: BatteryCell?, whole: Boolean) {
    val look = headsetLook(ambience)
    val phase = rememberWavePhase()
    val dark = LocalIsDark.current
    val wave = remember { Path() }
    val fraction by animateFloatAsState((cell?.percent ?: 0).coerceIn(0, 100) / 100f, tween(1_100), label = "charge")
    val color by animateColorAsState(if (cell == null) look.tint else batteryColor(cell, look.tint), tween(600), label = "gauge")
    val track = ZeroTheme.colors.content.copy(alpha = if (dark) 0.10f else 0.08f)
    // Earbuds carry their charge below, so their ring closes and only frames them.
    Canvas(Modifier.fillMaxWidth().height(if (whole) 262.dp else 282.dp)) {
        val center = Offset(size.width / 2f, 130.dp.toPx())
        val radius = RingRadius.toPx()
        val unit = 1.dp.toPx()
        drawCircle(
            Brush.radialGradient(
                listOf(look.tint.copy(alpha = if (dark) 0.26f else 0.16f), look.tint.copy(alpha = 0.05f), Color.Transparent),
                center,
                radius * 1.35f,
            ),
            radius * 1.35f,
            center,
        )
        drawWaves(wave, center, radius + 6.dp.toPx(), unit, look, phase.value)
        val box = Size(radius * 2, radius * 2)
        val corner = center - Offset(radius, radius)
        if (whole) {
            drawCircle(track, radius, center, style = Stroke(2.dp.toPx()))
        } else {
            val width = 11.dp.toPx()
            drawArc(track, GAUGE_START, GAUGE_SWEEP, false, corner, box, style = Stroke(width, cap = StrokeCap.Round))
            if (cell != null && fraction > 0f) {
                val sweep = GAUGE_SWEEP * fraction
                // Two wide, faint strokes under the arc read as light coming off it.
                for ((spread, alpha) in listOf(2.9f to 0.07f, 1.9f to 0.12f)) {
                    drawArc(color.copy(alpha = alpha), GAUGE_START, sweep, false, corner, box, style = Stroke(width * spread, cap = StrokeCap.Round))
                }
                rotate(90f, center) {
                    val deep = lerp(color, if (dark) Color(0xFF0C1016) else Color.White, 0.45f)
                    val start = (GAUGE_START - 90f) / 360f
                    drawArc(
                        Brush.sweepGradient(0f to deep, start to deep, start + sweep / 360f to color, 1f to color, center = center),
                        GAUGE_START - 90f,
                        sweep,
                        false,
                        corner,
                        box,
                        style = Stroke(width, cap = StrokeCap.Round),
                    )
                }
                val end = Math.toRadians((GAUGE_START + sweep).toDouble())
                drawCircle(
                    lerp(color, Color.White, 0.75f),
                    2.6.dp.toPx(),
                    center + Offset((radius * cos(end)).toFloat(), (radius * sin(end)).toFloat()),
                )
            }
        }
        val at = center + Offset(0f, (if (whole) 2.dp else (-4).dp).toPx())
        drawHeadset(shape, at, unit * 0.80f, look)
    }
}

/** Colours and animated state shared by both drawings of the headset. */
private class HeadsetLook(
    val tint: Color,
    val through: Float,
    val strength: Float,
    val shell: Color,
    val shade: Color,
    val light: Color,
)

@Composable
private fun headsetLook(ambience: Ambience): HeadsetLook {
    val dark = LocalIsDark.current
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
    return HeadsetLook(
        tint = tint,
        through = through,
        strength = strength,
        shell = if (dark) Color(0xFF474D57) else Color(0xFFF4F6F9),
        shade = if (dark) Color(0xFF14171C) else Color(0xFFA9B2BD),
        light = if (dark) Color(0xFF9AA4B2) else Color.White,
    )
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
    val look = headsetLook(ambience)
    val phase = rememberWavePhase()
    val wave = remember { Path() }
    Canvas(modifier) {
        val unit = size.height / 200f
        val center = Offset(size.width / 2f, size.height / 2f)
        val half = (if (shape == HeadsetShape.Headphones) 86f else 66f) * unit
        drawCircle(
            Brush.radialGradient(listOf(look.tint.copy(alpha = 0.22f), Color.Transparent), center, size.height * 0.62f),
            size.height * 0.62f,
            center,
        )
        drawWaves(wave, center, half, unit, look, phase.value)
        drawHeadset(shape, center, unit, look)
    }
}

/**
 * The top of a page about one feature: its [icon], lit and with sound around it while the feature is
 * [on], dark and still while it is off. Decorative; the switch below says the same in words.
 */
@Composable
fun FeatureEmblem(icon: ImageVector, on: Boolean, modifier: Modifier = Modifier) {
    val look = headsetLook(if (on) Ambience.Quiet else Ambience.Neutral)
    val phase = if (on) rememberWavePhase() else remember { mutableFloatStateOf(0.18f) }
    val lit by animateFloatAsState(if (on) 1f else 0f, tween(600), label = "emblem")
    val wave = remember { Path() }
    val fill = cardFill
    val rim = ZeroTheme.colors.content.copy(alpha = 0.10f)
    Box(modifier.fillMaxWidth().height(148.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = 44.dp.toPx()
            val glow = size.height * 0.62f
            drawCircle(
                Brush.radialGradient(
                    listOf(look.tint.copy(alpha = 0.08f + 0.22f * lit), Color.Transparent),
                    center,
                    glow,
                ),
                glow,
                center,
            )
            // The waves are drawn for the headset's cups, which hang below its middle.
            drawWaves(wave, center - Offset(0f, 22f * 0.8.dp.toPx()), radius + 8.dp.toPx(), 0.8.dp.toPx(), look, phase.value)
            drawCircle(fill, radius, center)
            drawCircle(look.tint.copy(alpha = 0.18f * lit), radius, center)
            drawCircle(lerp(rim, look.tint, lit), radius, center, style = Stroke(1.5.dp.toPx()))
        }
        HqIcon(icon, tint = look.tint, size = 38.dp)
    }
}

private fun DrawScope.drawHeadset(shape: HeadsetShape, center: Offset, unit: Float, look: HeadsetLook) {
    when (shape) {
        HeadsetShape.Headphones -> drawHeadphones(center, unit, look)
        HeadsetShape.Earbuds -> drawEarbuds(center, unit, look)
    }
}

private fun DrawScope.drawWaves(
    path: Path,
    center: Offset,
    half: Float,
    unit: Float,
    look: HeadsetLook,
    phase: Float,
) {
    val tint = look.tint
    val through = look.through
    val strength = look.strength
    val step = 3f * unit
    val reach = size.width / 2f
    val y0 = center.y + 22f * unit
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

private fun DrawScope.drawHeadphones(c: Offset, u: Float, look: HeadsetLook) {
    fun p(x: Float, y: Float) = Offset(c.x + x * u, c.y + y * u)
    val shell = look.shell
    val shade = look.shade
    val light = look.light
    fun arch(half: Float, foot: Float, top: Float) = Path().apply {
        val a = p(-half, foot)
        val crown = p(0f, top)
        val b = p(half, foot)
        val l1 = p(-half * 1.06f, foot - (foot - top) * 0.62f)
        val l2 = p(-half * 0.62f, top)
        val r1 = p(half * 0.62f, top)
        val r2 = p(half * 1.06f, foot - (foot - top) * 0.62f)
        moveTo(a.x, a.y)
        cubicTo(l1.x, l1.y, l2.x, l2.y, crown.x, crown.y)
        cubicTo(r1.x, r1.y, r2.x, r2.y, b.x, b.y)
    }
    // Slider arms first, then the padded band that covers their upper ends.
    val across = Brush.horizontalGradient(
        0f to shade,
        0.22f to lerp(shell, light, 0.35f),
        0.5f to lerp(shell, light, 0.65f),
        0.78f to lerp(shell, light, 0.35f),
        1f to shade,
        startX = p(-80f, 0f).x,
        endX = p(80f, 0f).x,
    )
    drawPath(arch(67f, 6f, -88f), across, style = Stroke(6f * u, cap = StrokeCap.Round))
    val padded = arch(63f, -34f, -85f)
    drawPath(padded, shade, style = Stroke(19f * u, cap = StrokeCap.Round))
    drawPath(arch(64f, -36f, -88f), across, style = Stroke(11f * u, cap = StrokeCap.Round))
    drawPath(arch(65f, -38f, -91.5f), light.copy(alpha = 0.35f), style = Stroke(1.4f * u, cap = StrokeCap.Round))

    for (side in listOf(-1f, 1f)) {
        rotate(side * -6f, p(side * 66f, 30f)) {
            // Cushion, facing the wearer: two soft rolls.
            val cushion = p(side * 47f - 13f, -14f)
            val cushionSize = Size(26f * u, 92f * u)
            drawRoundRect(
                Brush.horizontalGradient(
                    if (side < 0) listOf(lerp(shell, shade, 0.55f), shade) else listOf(shade, lerp(shell, shade, 0.55f)),
                    cushion.x,
                    cushion.x + cushionSize.width,
                ),
                cushion,
                cushionSize,
                CornerRadius(13f * u),
            )
            drawLine(
                shade.copy(alpha = 0.7f),
                p(side * 45f, 0f),
                p(side * 45f, 64f),
                1.4f * u,
                StrokeCap.Round,
            )
            // Cup: a rounded drum lit from the upper outside.
            val cup = p(side * 72f - 20f, -20f)
            val cupSize = Size(40f * u, 104f * u)
            val lit = listOf(
                0f to lerp(shell, shade, 0.45f),
                0.22f to lerp(shell, light, 0.45f),
                0.5f to shell,
                1f to lerp(shell, shade, 0.85f),
            )
            val stops = if (side < 0) lit else lit.map { (at, color) -> 1f - at to color }.reversed()
            drawRoundRect(
                Brush.horizontalGradient(*stops.toTypedArray(), startX = cup.x, endX = cup.x + cupSize.width),
                cup,
                cupSize,
                CornerRadius(20f * u),
            )
            drawRoundRect(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.10f),
                    0.35f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.30f),
                    startY = cup.y,
                    endY = cup.y + cupSize.height,
                ),
                cup,
                cupSize,
                CornerRadius(20f * u),
            )
            drawRoundRect(
                Brush.verticalGradient(
                    listOf(light.copy(alpha = 0.55f), light.copy(alpha = 0.06f)),
                    cup.y,
                    cup.y + cupSize.height,
                ),
                cup,
                cupSize,
                CornerRadius(20f * u),
                style = Stroke(1.2f * u),
            )
            // The light on the cup takes the colour of the current mode.
            glowBar(p(side * 80f, 10f), 44f * u, 3.4f * u, look.tint)
        }
    }
}

private fun DrawScope.drawEarbuds(c: Offset, u: Float, look: HeadsetLook) {
    fun p(x: Float, y: Float) = Offset(c.x + x * u, c.y + y * u)
    val shell = look.shell
    val shade = look.shade
    val light = look.light
    for (side in listOf(-1f, 1f)) {
        rotate(side * 9f, p(side * 42f, 0f)) {
            // Silicone tip, facing inwards.
            rotate(side * -24f, p(side * 22f, -22f)) {
                val tip = p(side * 17f - 13f, -41f)
                drawRoundRect(
                    Brush.horizontalGradient(listOf(lerp(shade, shell, 0.35f), shade), tip.x, tip.x + 26f * u),
                    tip,
                    Size(26f * u, 38f * u),
                    CornerRadius(13f * u),
                )
            }
            // Stem, then the body over it.
            val stem = p(side * 54f - 12f, -26f)
            val stemSize = Size(24f * u, 108f * u)
            drawRoundRect(
                Brush.horizontalGradient(
                    0f to lerp(shell, shade, 0.6f),
                    0.35f to lerp(shell, light, 0.45f),
                    1f to lerp(shell, shade, 0.75f),
                    startX = stem.x,
                    endX = stem.x + stemSize.width,
                ),
                stem,
                stemSize,
                CornerRadius(12f * u),
            )
            val body = Rect(p(side * 42f - 30f, -66f), Size(60f * u, 66f * u))
            drawOval(
                brush = Brush.radialGradient(
                    0f to lerp(shell, light, 0.75f),
                    0.4f to shell,
                    1f to lerp(shell, shade, 0.8f),
                    center = Offset(body.left + body.width * 0.36f, body.top + body.height * 0.24f),
                    radius = body.width * 0.88f,
                ),
                topLeft = body.topLeft,
                size = body.size,
            )
            drawOval(
                Brush.verticalGradient(listOf(light.copy(alpha = 0.5f), Color.Transparent), body.top, body.bottom),
                body.topLeft,
                body.size,
                style = Stroke(1.2f * u),
            )
            glowBar(p(side * 54f, 34f), 28f * u, 3.4f * u, look.tint)
        }
    }
}

/** A small upright light: a bright core in a soft halo. */
private fun DrawScope.glowBar(top: Offset, length: Float, width: Float, tint: Color) {
    val end = top + Offset(0f, length)
    drawLine(tint.copy(alpha = 0.10f), top, end, width * 5f, StrokeCap.Round)
    drawLine(tint.copy(alpha = 0.20f), top, end, width * 2.8f, StrokeCap.Round)
    drawLine(lerp(tint, Color.White, 0.25f), top, end, width, StrokeCap.Round)
}
