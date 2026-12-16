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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            .padding(horizontal = 4.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Name, connection type and charge readout share one line so the card stays compact.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = deviceName,
                style = MiuixTheme.textStyles.title1,
                color = MiuixTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = if (cells.isEmpty()) "Connecting…" else batterySummaryText(cells),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        if (cells.isNotEmpty()) {
            if (cells.size == 1) {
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
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

/** Compact "78% · 64%" readout for the header row; a bolt marks a charging cell. */
private fun batterySummaryText(cells: List<BatteryCell>): String =
    cells.joinToString(" · ") { cell ->
        val percent = cell.percent.coerceIn(0, 100)
        if (cell.charging) "$percent% ⚡" else "$percent%"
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
        Text(
            text = cell.label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(72.dp),
        )
    }
}