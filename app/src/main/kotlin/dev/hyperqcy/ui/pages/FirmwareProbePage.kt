package dev.hyperqcy.ui.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import dev.hyperqcy.diagnostics.ProbeDiff
import dev.hyperqcy.diagnostics.ProbeDiffRow
import dev.hyperqcy.diagnostics.ProbeEntry
import dev.hyperqcy.diagnostics.ProbeRun
import dev.hyperqcy.diagnostics.SavedProbeReport
import dev.hyperqcy.diagnostics.buildProbeDiffText
import dev.hyperqcy.ui.SettingsGroup
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Button
import dev.hyperqcy.designsystem.Card
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SmallTitle
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.designsystem.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Firmware probe: ask the connected headset about every known command id and dump what it
 * answers, with the exact frames.
 *
 * Read-only by construction — the probe sends the same state reads the official app does
 * and never a write — so it is safe to run on any model, including ids no page exposes.
 */
fun LazyListScope.SettingsFirmwareProbePage(
    run: ProbeRun,
    thorough: Boolean,
    diff: ProbeDiff?,
    savedReports: List<SavedProbeReport>,
    onThoroughChange: (Boolean) -> Unit,
    onStart: (Boolean) -> Unit,
    onStop: () -> Unit,
    onCompare: (String, String) -> Unit,
    onRefreshReports: () -> Unit,
) {
    SettingsGroup(key = "probe-run", title = "Read-only probe") {
        ArrowPreference(
            title = if (run.running) "Probing…" else "Not running",
            summary = when {
                run.running -> "${run.processed} / ${run.total} · ${run.answered} with data · " +
                    "${run.acknowledged} ack only"
                run.hasReport -> "${run.answered} with data, ${run.acknowledged} ack only of " +
                    "${run.total} · tap Start probe to run again"
                else -> "Asks the headset which command ids it answers"
            },
            onClick = null,
            enabled = false,
        )
        SwitchPreference(
            title = "Thorough sweep",
            summary = "Sweep every id 1–127, not just the documented ones",
            checked = thorough,
            onCheckedChange = { if (!run.running) onThoroughChange(it) },
        )
        ArrowPreference(
            title = "How it works",
            summary = "Sends one read request per id, waits for the answer, and records both " +
                "frames. Nothing is written to the headset.",
            onClick = null,
            enabled = false,
        )
    }

    item(key = "probe-actions") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (run.running) {
                Button(onClick = onStop, modifier = Modifier.weight(1f)) {
                    Text(text = "Stop", style = MiuixTheme.textStyles.button)
                }
            } else {
                Button(onClick = { onStart(thorough) }, modifier = Modifier.weight(1f)) {
                    Text(text = "Start probe", style = MiuixTheme.textStyles.button)
                }
            }
        }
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
                onClick = null,
                enabled = false,
            )
        }
    }

    if (unanswered.isNotEmpty()) {
        SettingsGroup(key = "probe-silent", title = "No reply") {
            ArrowPreference(
                title = "${unanswered.size} ids stayed silent",
                summary = unanswered.joinToString(", "),
                onClick = null,
                enabled = false,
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
                onClick = null,
                enabled = false,
            )
            for (push in run.pushes) {
                ArrowPreference(
                    title = "Opcode 0x%02X · ${push.count}×".format(push.opcode) +
                        (if (push.decoded != null) " · decoded" else ""),
                    summary = listOfNotNull(push.frameHex, push.decoded).joinToString("\n"),
                    onClick = null,
                    enabled = false,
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

    item(key = "probe-compare") {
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
        onClick = null,
        enabled = false,
    )
    if (!diff.hasDifferences) {
        ArrowPreference(
            title = "No changes between the two runs",
            summary = "${diff.unchanged}",
            onClick = null,
            enabled = false,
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
        onClick = null,
        enabled = false,
    )
}

@Composable
private fun ProbeCompareSection(
    reports: List<SavedProbeReport>,
    onCompare: (String, String) -> Unit,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        SmallTitle(text = "Compare runs")
        Card(insideMargin = PaddingValues(0.dp)) {
            if (reports.size < 2) {
                ArrowPreference(
                    title = "No saved reports to compare yet",
                    summary = "At least two saved reports are needed. Run the probe, change " +
                        "one setting on the headset, then run it again.",
                    onClick = null,
                    enabled = false,
                )
                ArrowPreference(title = "Reload the list", onClick = onRefresh)
            } else {
                val names = reports.map { it.name }
                var beforeIndex by remember { mutableStateOf(0) }
                var afterIndex by remember { mutableStateOf(1) }
                ArrowPreference(
                    title = "How comparisons work",
                    summary = "Run the probe, change one setting on the headset, then run it " +
                        "again. Anything that moved between the two reports is where that " +
                        "setting lives.",
                    onClick = null,
                    enabled = false,
                )
                OverlayDropdownPreference(
                    items = names,
                    selectedIndex = beforeIndex,
                    title = "Before",
                    summary = names.getOrNull(beforeIndex) ?: "",
                    onSelectedIndexChange = { beforeIndex = it },
                )
                OverlayDropdownPreference(
                    items = names,
                    selectedIndex = afterIndex,
                    title = "After",
                    summary = names.getOrNull(afterIndex) ?: "",
                    onSelectedIndexChange = { afterIndex = it },
                )
                ArrowPreference(
                    title = "Compare",
                    summary = "Show what differs between these two runs",
                    onClick = {
                        val before = reports.getOrNull(beforeIndex) ?: return@ArrowPreference
                        val after = reports.getOrNull(afterIndex) ?: return@ArrowPreference
                        onCompare(before.path, after.path)
                    },
                )
                ArrowPreference(title = "Reload the list", onClick = onRefresh)
            }
        }
    }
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
        onClick = null,
        enabled = false,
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
        Button(
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                    as? ClipboardManager
                clipboard?.setPrimaryClip(
                    ClipData.newPlainText("HyperQCY firmware probe", report),
                )
                Toast.makeText(context, "Report copied", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.weight(1f),
        ) {
            Text(text = "Copy", style = MiuixTheme.textStyles.button)
        }
        Button(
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
        ) {
            Text(text = "Share", style = MiuixTheme.textStyles.button)
        }
    }
    if (path != null) {
        ArrowPreference(
            title = "Saved to",
            summary = path,
            onClick = null,
            enabled = false,
        )
    }
}
