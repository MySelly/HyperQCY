package dev.hyperqcy.ui.pages

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hyperqcy.battery.BatteryInsight
import dev.hyperqcy.battery.BatterySample
import dev.hyperqcy.battery.LevelPoint
import dev.hyperqcy.battery.levelLines
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.i18n.LocalUiLanguage
import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.designsystem.cardFill
import dev.hyperqcy.designsystem.i18n.tr
import dev.hyperqcy.monitor.durationText
import dev.hyperqcy.ui.SettingsGroup
import com.zeroui.kit.theme.ZeroTheme
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.abs

internal const val DAY_MINUTES = 24 * 60L

/** What the app learned about the battery while it was connected. */
fun LazyListScope.SettingsBatteryPage(
    samples: List<BatterySample>,
    insight: BatteryInsight,
    nowMinute: Long,
    onClear: () -> Unit,
) {
    SettingsGroup(key = "battery-now", title = "Estimate") {
        ArrowPreference(
            title = "Time left",
            icon = HqIcons.Battery,
            value = insight.remainingMinutes?.let(::roundedDuration) ?: "Not known yet",
        )
        ArrowPreference(
            title = "Full charge lasts",
            icon = HqIcons.Alarm,
            value = insight.fullChargeMinutes?.let(::roundedDuration) ?: "Not known yet",
        )
        if (insight.fullChargeMinutes == null) {
            Note("The estimate needs half an hour of listening.")
        }
    }

    val lines = levelLines(samples, since = nowMinute - DAY_MINUTES)
    SettingsGroup(key = "battery-day", title = "Last 24 hours") {
        if (lines.isEmpty()) {
            Note("Levels appear here while the headset is connected.")
        } else {
            LevelChart(lines, nowMinute)
        }
    }

    SettingsGroup(key = "battery-months", title = "Full charge by month") {
        if (insight.months.isEmpty()) {
            Note("A month appears here after two hours of listening.")
        } else {
            MonthRows(insight)
        }
        insight.changePercent?.let { Note(wearText(it)) }
    }

    SettingsGroup(key = "battery-clear") {
        ConfirmPreferenceRow(
            title = "Clear battery history",
            summary = "Forgets every level recorded for this headset",
            confirmTitle = "Clear battery history?",
            confirmBody = "The estimate and the months start from nothing again.",
            icon = HqIcons.Trash,
            confirmLabel = "Clear",
            onConfirm = onClear,
        )
    }
}

/** Whole ten minutes: the headset reports steps of several percent, so more would be made up. */
private fun roundedDuration(minutes: Int): String = durationText((minutes / 10 * 10).coerceAtLeast(10))

internal fun wearText(changePercent: Int): String = when {
    changePercent <= -5 -> "A charge lasts ${-changePercent}% shorter than in the first month"
    changePercent >= 5 -> "A charge lasts $changePercent% longer than in the first month"
    else -> "A charge lasts as long as in the first month"
}

/**
 * Level of the emptier earbud over the last day. The line breaks where the headset was away.
 * A finger on the chart moves a marker and reads out the nearest report.
 */
@Composable
private fun LevelChart(lines: List<List<LevelPoint>>, nowMinute: Long) {
    val colors = ZeroTheme.colors
    val card = cardFill
    val context = LocalContext.current
    val from = nowMinute - DAY_MINUTES
    val points = lines.flatten()
    var picked by remember { mutableStateOf<LevelPoint?>(null) }
    val timeFormat = remember(context) { DateFormat.getTimeFormat(context) }
    fun time(minute: Long): String = timeFormat.format(Date(minute * 60_000))

    val shown = picked ?: points.last()
    val description = tr("Battery at ${shown.level}%") + ", " + time(shown.minute)
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Emptier earbud", color = colors.contentMuted, fontSize = 13.sp)
            Text("${shown.level}% · ${time(shown.minute)}", fontSize = 13.sp)
        }
        Spacer(Modifier.height(14.dp))
        Row {
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(148.dp)
                    .semantics { contentDescription = description }
                    .pointerInput(points, from) {
                        fun pick(x: Float) {
                            val minute = from + (x / size.width * DAY_MINUTES).toLong()
                            picked = points.minBy { abs(it.minute - minute) }
                        }
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            pick(down.position.x)
                            // Only a sideways drag is ours; up and down keeps scrolling the page.
                            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                                change.consume()
                            }
                            if (drag != null) {
                                horizontalDrag(drag.id) {
                                    pick(it.position.x)
                                    it.consume()
                                }
                                picked = null
                            }
                        }
                    },
            ) {
                fun position(point: LevelPoint) = Offset(
                    x = (point.minute - from).toFloat() / DAY_MINUTES * size.width,
                    y = size.height * (1f - point.level / 100f),
                )
                for (level in listOf(0f, 0.5f, 1f)) {
                    val y = size.height * level
                    drawLine(colors.outline, Offset(0f, y), Offset(size.width, y), 1f)
                }
                for (line in lines) {
                    if (line.size == 1) {
                        drawCircle(colors.accent, radius = 2.dp.toPx(), center = position(line.first()))
                        continue
                    }
                    val path = Path()
                    line.forEachIndexed { index, point ->
                        val at = position(point)
                        if (index == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
                    }
                    drawPath(
                        path,
                        color = colors.accent,
                        style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                val at = position(shown)
                if (picked != null) {
                    drawLine(colors.contentMuted, Offset(at.x, 0f), Offset(at.x, size.height), 1f)
                }
                drawCircle(card, radius = 6.dp.toPx(), center = at)
                drawCircle(colors.accent, radius = 4.dp.toPx(), center = at)
            }
            Column(
                modifier = Modifier.height(148.dp).padding(start = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                for (label in listOf("100%", "50%", "0%")) {
                    Text(label, color = colors.contentMuted, fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().padding(end = 36.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            for (label in listOf(time(from), time(from + DAY_MINUTES / 2), "Now")) {
                Text(label, color = colors.contentMuted, fontSize = 11.sp)
            }
        }
    }
}

/** One bar for each month, all on the scale of the longest. */
@Composable
private fun MonthRows(insight: BatteryInsight) {
    val colors = ZeroTheme.colors
    val longest = insight.months.maxOf { it.fullChargeMinutes }.coerceAtLeast(1)
    val locale = when (LocalUiLanguage.current) {
        UiLanguage.Turkish -> Locale.forLanguageTag("tr")
        UiLanguage.English -> Locale.ENGLISH
        UiLanguage.System -> LocalLocale.current.platformLocale.takeIf { it.language == "tr" } ?: Locale.ENGLISH
    }
    val format = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale) }
    Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        for (month in insight.months.takeLast(12)) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(format.format(month.month), fontSize = 14.sp)
                    Text(roundedDuration(month.fullChargeMinutes), color = colors.contentMuted, fontSize = 14.sp)
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth(month.fullChargeMinutes.toFloat() / longest)
                        .height(8.dp)
                        .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                        .background(colors.accent),
                )
            }
        }
    }
}
