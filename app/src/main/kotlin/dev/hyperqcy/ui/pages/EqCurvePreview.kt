package dev.hyperqcy.ui.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.protocol.EqCurveBand
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.log10
import kotlin.math.pow

/**
 * Response-curve chart for an equaliser preset or a headset-reported curve.
 *
 * A preset's shape is stored by the headset, not read back while it is selected (the SDK
 * equaliser answers with filler gains), so the app draws the curve the vendor panel
 * publishes in its `sys_eq` table. The axis is logarithmic from 20 Hz to 20 kHz, the way
 * the stock Equalizer page lays it out, and the dots are the band centres the curve is
 * sampled at.
 */
@Composable
internal fun EqCurveChart(
    caption: String,
    bands: List<EqCurveBand>,
    responseDb: (Double) -> Double,
    rangeDb: Float,
    modifier: Modifier = Modifier,
) {
    val lineColor = MiuixTheme.colorScheme.primary
    val gridColor = MiuixTheme.colorScheme.dividerLine
    val labelColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(text = caption, color = labelColor)
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp),
        ) {
            val width = size.width
            val height = size.height
            val midY = height / 2f
            val span = height / 2f - 4f
            val maxDb = rangeDb.coerceAtLeast(1f).toDouble()
            val minHz = 20.0
            val maxHz = 20_000.0
            val logMin = log10(minHz)
            val logSpan = log10(maxHz) - logMin

            fun xOf(hz: Double): Float =
                (((log10(hz.coerceIn(minHz, maxHz)) - logMin) / logSpan) * width).toFloat()

            fun yOf(db: Double): Float =
                (midY - (db / maxDb).coerceIn(-1.0, 1.0) * span).toFloat()

            drawLine(gridColor, Offset(0f, midY), Offset(width, midY), strokeWidth = 1.5f)
            drawLine(
                gridColor.copy(alpha = 0.14f),
                Offset(xOf(1_000.0), 0f),
                Offset(xOf(1_000.0), height),
                strokeWidth = 1f,
            )

            val line = Path()
            val fill = Path()
            val samples = 96
            for (i in 0..samples) {
                val hz = minHz * (maxHz / minHz).pow(i / samples.toDouble())
                val x = xOf(hz)
                val y = yOf(responseDb(hz))
                if (i == 0) {
                    line.moveTo(x, y)
                    fill.moveTo(x, midY)
                    fill.lineTo(x, y)
                } else {
                    line.lineTo(x, y)
                    fill.lineTo(x, y)
                }
            }
            fill.lineTo(width, midY)
            fill.close()
            drawPath(fill, color = lineColor.copy(alpha = 0.14f))
            drawPath(line, color = lineColor, style = Stroke(width = 2.5f))

            for (band in bands) {
                val center = Offset(
                    xOf(band.frequencyHz.toDouble()),
                    yOf(responseDb(band.frequencyHz.toDouble())),
                )
                drawCircle(lineColor.copy(alpha = 0.85f), radius = 2.5f, center = center)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = "20 Hz", color = labelColor)
            Text(text = "1 kHz", color = labelColor)
            Text(text = "20 kHz", color = labelColor)
        }
    }
}
