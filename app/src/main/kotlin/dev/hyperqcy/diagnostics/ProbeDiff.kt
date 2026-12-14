package dev.hyperqcy.diagnostics

import java.io.File

/** One probed item as it appears in a saved report. */
data class ReportValue(
    /** `data`, `ack` or `none`. */
    val state: String,
    /** The value bytes; null for an acknowledgement without data. */
    val payloadHex: String?,
) {
    /** Compact form used by the diff rows. */
    val describe: String
        get() = payloadHex?.let { "$state $it" } ?: state
}

/**
 * A saved probe report, parsed back into comparable form.
 *
 * The parser reads HyperQCY's own report text (the format `buildProbeReport` writes), so it
 * also accepts reports produced before the ADV sweep existed: the missing sections simply
 * come back empty.
 */
data class ReportSnapshot(
    val entries: Map<Int, ReportValue> = emptyMap(),
    val adv: Map<Int, ReportValue> = emptyMap(),
    /** Raw pushed frame to how many times it was seen. */
    val pushes: Map<String, Int> = emptyMap(),
)

data class ProbeDiffRow(
    /** Stable key for the UI list, e.g. `cmd 23`, `adv 11`, `push`. */
    val key: String,
    val label: String,
    val before: String?,
    val after: String?,
)

/**
 * Differences between two probe runs.
 *
 * The usual workflow is: run the probe, change exactly one setting on the headset, run it
 * again. Whatever moved is the attribute or command that setting lives in — which is the only
 * reliable way to name an attribute type the stock control panel never exposes.
 */
data class ProbeDiff(
    val beforeName: String,
    val afterName: String,
    val changed: List<ProbeDiffRow>,
    val onlyBefore: List<ProbeDiffRow>,
    val onlyAfter: List<ProbeDiffRow>,
    val unchanged: Int,
    val countsChanged: Boolean,
) {
    val hasDifferences: Boolean
        get() = changed.isNotEmpty() || onlyBefore.isNotEmpty() || onlyAfter.isNotEmpty() ||
            countsChanged
}

/** A report file on disk, for the compare pickers. */
data class SavedProbeReport(
    val path: String,
    val name: String,
    val modifiedMillis: Long,
)

private val COMMAND_LINE = Regex("""^#(\d+)\s+(data|ack|none)\s+\d+\s+\S+\s+\S+""")
private val ADV_LINE = Regex("""^(\d+)\s+(data|ack|none)\s+\d+\s+\S+\s+\S+""")
private val DATA_LINE = Regex("""^\s+data:\s+(\S.*)$""")
private val PUSH_LINE = Regex("""^opcode 0x([0-9A-Fa-f]{2})\s+x(\d+)\s+(.+)$""")

/** Parses [text]; null when it is not a HyperQCY probe report. */
fun parseProbeReport(text: String): ReportSnapshot? {
    if (!text.contains("HyperQCY firmware probe")) return null
    val entries = LinkedHashMap<Int, ReportValue>()
    val adv = LinkedHashMap<Int, ReportValue>()
    val pushes = LinkedHashMap<String, Int>()
    var section = Section.COMMANDS
    var lastCommand: Int? = null
    var lastAdv: Int? = null
    for (line in text.lineSequence()) {
        when {
            line.startsWith("ADV attribute sweep:") -> {
                section = Section.ADV
                lastCommand = null
            }
            line.startsWith("Device-initiated reports:") -> {
                section = Section.PUSHES
            }
        }
        PUSH_LINE.matchEntire(line)?.let { match ->
            if (section == Section.PUSHES) {
                pushes[match.groupValues[3].trim()] = match.groupValues[2].toInt()
                return@let
            }
        }
        when (section) {
            Section.COMMANDS -> {
                COMMAND_LINE.find(line)?.let { match ->
                    val id = match.groupValues[1].toInt()
                    entries[id] = ReportValue(match.groupValues[2], null)
                    lastCommand = id
                    return@let
                }
                DATA_LINE.find(line)?.let { match ->
                    lastCommand?.let { id ->
                        entries[id] = entries.getValue(id).copy(payloadHex = match.groupValues[1].trim())
                    }
                }
            }

            Section.ADV -> {
                ADV_LINE.find(line)?.let { match ->
                    val type = match.groupValues[1].toInt()
                    // The command section can precede this one in old reports; ignore ids that
                    // cannot be ADV types.
                    if (type in 0..31) {
                        adv[type] = ReportValue(match.groupValues[2], null)
                        lastAdv = type
                        return@let
                    }
                }
                DATA_LINE.find(line)?.let { match ->
                    lastAdv?.let { type ->
                        adv[type] = adv.getValue(type).copy(payloadHex = match.groupValues[1].trim())
                    }
                }
            }

            Section.PUSHES -> Unit
        }
    }
    return ReportSnapshot(entries, adv, pushes)
}

private enum class Section { COMMANDS, ADV, PUSHES }

/**
 * Compares [before] and [after].
 *
 * Command ids and ADV types are compared by their payload, not their latency: a value that
 * moved is what matters. Pushed frames are compared by identity and count.
 */
fun diffProbeReports(
    before: ReportSnapshot,
    after: ReportSnapshot,
    beforeName: String,
    afterName: String,
): ProbeDiff {
    val changed = mutableListOf<ProbeDiffRow>()
    val onlyBefore = mutableListOf<ProbeDiffRow>()
    val onlyAfter = mutableListOf<ProbeDiffRow>()
    var unchanged = 0

    fun compare(
        prefix: String,
        label: (Int) -> String,
        a: Map<Int, ReportValue>,
        b: Map<Int, ReportValue>,
    ) {
        for (id in (a.keys + b.keys).sorted()) {
            val first = a[id]
            val second = b[id]
            val key = "$prefix $id"
            when {
                first == null && second != null ->
                    onlyAfter += ProbeDiffRow(key, label(id), null, second.describe)
                first != null && second == null ->
                    onlyBefore += ProbeDiffRow(key, label(id), first.describe, null)
                first != null && second != null && first != second ->
                    changed += ProbeDiffRow(key, label(id), first.describe, second.describe)
                else -> unchanged++
            }
        }
    }

    compare("cmd", ::commandLabel, before.entries, after.entries)
    compare("adv", ::advTypeLabel, before.adv, after.adv)

    var countsChanged = false
    for (frame in (before.pushes.keys + after.pushes.keys).sorted()) {
        val first = before.pushes[frame]
        val second = after.pushes[frame]
        if (first == second) {
            unchanged++
            continue
        }
        countsChanged = true
        when {
            first == null && second != null ->
                onlyAfter += ProbeDiffRow("push", frame, null, "${second}×")
            first != null && second == null ->
                onlyBefore += ProbeDiffRow("push", frame, "${first}×", null)
            else ->
                changed += ProbeDiffRow("push", frame, "${first}×", "${second}×")
        }
    }

    return ProbeDiff(
        beforeName = beforeName,
        afterName = afterName,
        changed = changed,
        onlyBefore = onlyBefore,
        onlyAfter = onlyAfter,
        unchanged = unchanged,
        countsChanged = countsChanged,
    )
}

/** Plain-text rendering of [diff], for sharing straight from the app. */
fun buildProbeDiffText(diff: ProbeDiff): String {
    val builder = StringBuilder()
    builder.appendLine("HyperQCY probe diff")
    builder.appendLine("Before: ${diff.beforeName}")
    builder.appendLine("After:  ${diff.afterName}")
    builder.appendLine("Changed: ${diff.changed.size} · only before: ${diff.onlyBefore.size} · " +
        "only after: ${diff.onlyAfter.size} · unchanged: ${diff.unchanged}")
    builder.appendLine()
    if (!diff.hasDifferences) {
        builder.appendLine("The two runs report identical state.")
        return builder.toString()
    }
    fun section(title: String, rows: List<ProbeDiffRow>) {
        if (rows.isEmpty()) return
        builder.appendLine("== $title ==")
        for (row in rows) {
            builder.appendLine("${row.key}  ${row.label}")
            builder.appendLine("  before: ${row.before ?: "(absent)"}")
            builder.appendLine("  after:  ${row.after ?: "(absent)"}")
        }
        builder.appendLine()
    }
    section("Changed", diff.changed)
    section("Only in the first run", diff.onlyBefore)
    section("Only in the second run", diff.onlyAfter)
    return builder.toString()
}

/** Report files written by [writeProbeReport], newest first. */
fun listProbeReports(dir: File, limit: Int = 20): List<SavedProbeReport> = runCatching {
    dir.listFiles()
        .orEmpty()
        .filter { it.isFile && it.name.startsWith("firmware-probe-") && it.name.endsWith(".txt") }
        .sortedByDescending { it.lastModified() }
        .take(limit)
        .map { SavedProbeReport(it.absolutePath, it.name, it.lastModified()) }
}.getOrDefault(emptyList())
