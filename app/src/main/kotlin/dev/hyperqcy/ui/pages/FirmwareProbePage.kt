package dev.hyperqcy.ui.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqCardInset
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.diagnostics.ProbeDiff
import dev.hyperqcy.diagnostics.ProbeDiffRow
import dev.hyperqcy.diagnostics.ProbeEntry
import dev.hyperqcy.diagnostics.ProbeRun
import dev.hyperqcy.diagnostics.ProbeScope
import dev.hyperqcy.diagnostics.SavedProbeReport
import dev.hyperqcy.diagnostics.buildProbeDiffText
import dev.hyperqcy.ui.SettingsGroup

private val SCOPE_LABELS = linkedMapOf(
    ProbeScope.KNOWN to "Documented ids",
    ProbeScope.UNUSED to "Unused features",
    ProbeScope.ALL to "Every id",
)

private val SCOPE_SUMMARIES = mapOf(
    ProbeScope.KNOWN to "Every command the app knows by name",
    ProbeScope.UNUSED to "Adaptive EQ, ANC calibration, wear state, music info and the sensor tests: " +
        "QCY names them, but what their values mean is unknown",
    ProbeScope.ALL to "Ids 1–127, documented or not",
)

/**
 * Firmware probe: ask the connected headset about every known command id and dump what it
 * answers, with the exact frames.
 *
 * Read-only by construction — the probe sends the same state reads the official app does
 * and never a write — so it is safe to run on any model, including ids no page exposes.
 */
fun LazyListScope.SettingsFirmwareProbePage(
    run: ProbeRun,
    scope: ProbeScope,
    diff: ProbeDiff?,
    savedReports: List<SavedProbeReport>,
    onScope: (ProbeScope) -> Unit,
    onStart: (ProbeScope) -> Unit,
    onStop: () -> Unit,
    onCompare: (String, String) -> Unit,
    onRefreshReports: () -> Unit,
) {
    SettingsGroup(key = "probe-run", title = "Read-only probe") {
        ArrowPreference(
            title = if (run.running) "Probing…" else "Not running",
            icon = HqIcons.Chip,
            value = if (run.running) "${run.processed} / ${run.total}" else null,
            summary = when {
                run.running || run.hasReport -> "${run.answered} with data · ${run.acknowledged} ack only"
                else -> "Asks the headset which command ids it answers"
            },
        )
        OverlayDropdownPreference(
            title = "What to ask",
            summary = SCOPE_SUMMARIES.getValue(scope),
            items = SCOPE_LABELS.values.toList(),
            selectedIndex = SCOPE_LABELS.keys.indexOf(scope),
            enabled = !run.running,
            onSelectedIndexChange = { onScope(SCOPE_LABELS.keys.elementAt(it)) },
        )
        Note(
            "Sends one read request per id, waits for the answer, and records both " +
                "frames. Nothing is written to the headset.",
        )
        ActionButton(
            text = if (run.running) "Stop" else "Start probe",
            style = if (run.running) ActionStyle.Quiet else ActionStyle.Primary,
            onClick = { if (run.running) onStop() else onStart(scope) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HqCardInset, vertical = 8.dp),
        )
    }

    val answered = run.entries.filter { it.answered }.sortedBy { it.command }
    val acknowledgedOnly = run.entries.filter { it.acknowledged && !it.answered }.map { it.command }
    val unanswered = run.entries.filterNot { it.acknowledged }.map { it.command }

    if (answered.isNotEmpty()) {
        SettingsGroup(key = "probe-answered", title = "Reported with data") {
            for (entry in answered) {
                ProbeEntryRow(entry)
            }
        }
    }

    if (acknowledgedOnly.isNotEmpty()) {
        SettingsGroup(key = "probe-ack", title = "Acknowledged, no data") {
            ArrowPreference(
                title = "${acknowledgedOnly.size} ids answered empty",
                summary = "The headset ACKs these reads but has no value for them: " +
                    acknowledgedOnly.joinToString(", "),
            )
        }
    }

    if (unanswered.isNotEmpty()) {
        SettingsGroup(key = "probe-silent", title = "No reply") {
            ArrowPreference(
                title = "${unanswered.size} ids stayed silent",
                summary = unanswered.joinToString(", "),
            )
        }
    }

    if (run.pushes.isNotEmpty()) {
        SettingsGroup(key = "probe-pushes", title = "Device-initiated reports") {
            ArrowPreference(
                title = "${run.pushes.size} distinct frames",
                summary = "Status frames the headset sent during the run in reply to the " +
                    "handshake the probe sends at start — on H3-class firmware this is where " +
                    "battery, button map and ANC state arrive",
            )
            for (push in run.pushes) {
                ArrowPreference(
                    title = "Opcode 0x%02X · ${push.count}×".format(push.opcode) +
                        (if (push.decoded != null) " · decoded" else ""),
                    summary = listOfNotNull(push.frameHex, push.decoded).joinToString("\n"),
                )
            }
        }
    }

    val report = run.reportText
    if (report != null) {
        SettingsGroup(key = "probe-report", title = "Report") {
            ReportActions(report = report, path = run.reportPath)
        }
    }

    if (diff != null) {
        SettingsGroup(key = "probe-diff", title = "Probe differences") {
            ProbeDiffRows(diff)
        }
    }

    SettingsGroup(key = "probe-compare", title = "Compare runs") {
        ProbeCompareSection(
            reports = savedReports,
            onCompare = onCompare,
            onRefresh = onRefreshReports,
        )
    }
}

@Composable
private fun ProbeDiffRows(diff: ProbeDiff) {
    ArrowPreference(
        title = "Comparing",
        summary = "${diff.beforeName} → ${diff.afterName}",
    )
    if (!diff.hasDifferences) {
        ArrowPreference(
            title = "No changes between the two runs",
            summary = "${diff.unchanged}",
        )
        return
    }
    for (row in diff.changed.take(MAX_DIFF_ROWS)) {
        DiffRow(row, "Changed")
    }
    for (row in diff.onlyBefore.take(MAX_DIFF_ROWS)) {
        DiffRow(row, "Only in the first run")
    }
    for (row in diff.onlyAfter.take(MAX_DIFF_ROWS)) {
        DiffRow(row, "Only in the second run")
    }
    val context = LocalContext.current
    ArrowPreference(
        title = "Copy diff",
        summary = "Copy the differences as text",
        onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                as? ClipboardManager
            clipboard?.setPrimaryClip(
                ClipData.newPlainText("HyperQCY probe diff", buildProbeDiffText(diff)),
            )
            Toast.makeText(context, "Diff copied", Toast.LENGTH_SHORT).show()
        },
    )
}

@Composable
private fun DiffRow(row: ProbeDiffRow, state: String) {
    ArrowPreference(
        title = "${row.key} · ${row.label}",
        summary = "$state\n${row.before ?: "(absent)"} → ${row.after ?: "(absent)"}",
    )
}

@Composable
private fun ProbeCompareSection(
    reports: List<SavedProbeReport>,
    onCompare: (String, String) -> Unit,
    onRefresh: () -> Unit,
) {
    if (reports.size < 2) {
        Note(
            "At least two saved reports are needed. Run the probe, change " +
                "one setting on the headset, then run it again.",
        )
    } else {
        val names = reports.map { it.name }
        var beforeIndex by remember { mutableStateOf(0) }
        var afterIndex by remember { mutableStateOf(1) }
        Note(
            "Run the probe, change one setting on the headset, then run it " +
                "again. Anything that moved between the two reports is where that " +
                "setting lives.",
        )
        ReportPicker("Before", names, beforeIndex) { beforeIndex = it }
        ReportPicker("After", names, afterIndex) { afterIndex = it }
        ArrowPreference(
            title = "Compare",
            summary = "Show what differs between these two runs",
            onClick = {
                val before = reports.getOrNull(beforeIndex) ?: return@ArrowPreference
                val after = reports.getOrNull(afterIndex) ?: return@ArrowPreference
                onCompare(before.path, after.path)
            },
        )
    }
    ArrowPreference(title = "Reload the list", icon = HqIcons.Refresh, onClick = onRefresh)
}

@Composable
private fun ReportPicker(title: String, names: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    OverlayDropdownPreference(
        items = names,
        selectedIndex = selected,
        title = title,
        onSelectedIndexChange = onSelect,
    )
}

private const val MAX_DIFF_ROWS = 40

@Composable
private fun ProbeEntryRow(entry: ProbeEntry) {
    ArrowPreference(
        title = "${entry.command} · ${entry.label}",
        summary = buildString {
            append("${entry.elapsedMs} ms")
            entry.payloadHex?.let { append("\n$it") }
        },
    )
}

@Composable
private fun ReportActions(report: String, path: String?) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ActionButton(
            text = "Copy",
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                    as? ClipboardManager
                clipboard?.setPrimaryClip(
                    ClipData.newPlainText("HyperQCY firmware probe", report),
                )
                Toast.makeText(context, "Report copied", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.weight(1f),
        )
        ActionButton(
            text = "Share",
            icon = HqIcons.Share,
            onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "HyperQCY firmware probe")
                    putExtra(Intent.EXTRA_TEXT, report)
                }
                context.startActivity(
                    Intent.createChooser(send, "Share probe report"),
                )
            },
            modifier = Modifier.weight(1f),
        )
    }
    if (path != null) {
        ArrowPreference(
            title = "Saved to",
            summary = path,
        )
    }
}
