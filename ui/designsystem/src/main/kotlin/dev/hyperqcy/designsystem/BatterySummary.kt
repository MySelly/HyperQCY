package dev.hyperqcy.designsystem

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * One battery slot in the hero card: an earbud or the charging case.
 *
 * @param label short caption under the bar ("Left", "Right", "Case", "Battery")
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
 * HyperOS-style battery hero for the device home page.
 *
 * Mirrors the MIUI Bluetooth device card: device name over a row of thin rounded
 * battery bars, each with its percentage and a charging bolt. [cells] of size one
 * render as a single centred bar (aggregate headsets); three cells render side by side.
 */
@Composable
fun BatterySummary(
    deviceName: String,
    cells: List<BatteryCell>,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = deviceName,
            style = MiuixTheme.textStyles.title1,
            color = MiuixTheme.colorScheme.onBackground,
            fontWeight = FontWeight.SemiBold,
        )
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        if (cells.isEmpty()) {
            Text(
                text = "Connecting…",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        } else if (cells.size == 1) {
            BatteryCellBar(cell = cells.first())
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            ) {
                for (cell in cells) {
                    BatteryCellBar(cell = cell)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun BatteryCellBar(cell: BatteryCell) {
    val clamped = cell.percent.coerceIn(0, 100)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MiuixTheme.colorScheme.surfaceContainerHighest),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped / 100f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        if (cell.charging) {
                            Color(0xFF78A9FF)
                        } else {
                            MiuixTheme.colorScheme.primary
                        },
                    ),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        // Both lines share the bar's width and are centred inside it. Without the explicit
        // width the shorter caption (the percentage) centres on its own intrinsic width while
        // the longer label starts at the left edge, so "Battery" sat down and to the left of
        // the number above it.
        Text(
            text = if (cell.charging) "$clamped% ⚡" else "$clamped%",
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(72.dp),
        )
        Text(
            text = cell.label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(72.dp),
        )
    }
}