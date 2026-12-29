package dev.hyperqcy.diagnostics

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import dev.hyperqcy.bluetooth.CommandProbe
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One probed command id and the frames the headset exchanged for it.
 *
 * [requestHex] and [responseHex] are whole wire frames, so a report can be compared
 * byte-for-byte with a BLE HCI/ATT log captured on the same phone. [payloadHex] is the
 * state the headset returned, without transport framing.
 *
 * An acknowledgement is not an answer: the H3 returns an empty `status, sequence` frame for
 * every custom read, so [answered] requires data in the response.
 */
data class ProbeEntry(
    val command: Int,
    val label: String,
    val requestHex: String,
    val responseHex: String?,
    val payloadHex: String?,
    val elapsedMs: Long,
) {
    val acknowledged: Boolean get() = responseHex != null
    val answered: Boolean get() = payloadHex != null
}

/**
 * One probed ADV attribute type.
 *
 * ADV-era JieLi firmware keeps most of its state in typed attributes rather than in answers
 * to `FE 01` reads. The sweep asks for each type with a `GET_ADV_INFO` mask that names only
 * that type, so what answers is what the firmware actually carries.
 */
data class AdvProbeEntry(
    val type: Int,
    val requestHex: String,
    val responseHex: String?,
    val payloadHex: String?,
    val elapsedMs: Long,
) {
    val acknowledged: Boolean get() = responseHex != null
    val answered: Boolean get() = payloadHex != null
}

/** Labels for the ADV attribute types seen so far; the rest are reported by number. */
fun advTypeLabel(type: Int): String = when (type) {
    0 -> "Battery"
    1 -> "Device name"
    2 -> "Button / touch map"
    11 -> "Noise mode"
    12 -> "Balance"
    else -> "Attribute $type"
}

/**
 * Types swept by a thorough probe. The mask is a 32-bit field, so 0..31 is the whole space.
 *
 * A default sweep also asks for balance (12): the H3S answers custom command 22 with
 * nothing and keeps the value in ADV info type 12 instead.
 */
fun advProbeTypes(thorough: Boolean): List<Int> =
    if (thorough) (0..31).toList() else listOf(0, 1, 2, 11, 12)

fun advProbeEntry(probe: dev.hyperqcy.bluetooth.AdvProbe): AdvProbeEntry = AdvProbeEntry(
    type = probe.type,
    requestHex = probe.requestHex,
    responseHex = probe.responseHex,
    payloadHex = probe.payloadHex,
    elapsedMs = probe.elapsedMs,
)

/**
 * A frame the headset pushed while the probe ran — never an answer to a probe request, since
 * those are recorded per id. The probe re-sends the read-only status handshake at start, so
 * these are the headset's reply to it.
 *
 * On H3-class firmware this is the interesting half: battery, button map and ANC state are
 * pushed as status (`C1`) reports instead of being readable with the custom read command.
 * Identical frames are counted rather than repeated.
 */
data class ProbePush(
    val opcode: Int,
    val frameHex: String,
    val count: Int = 1,
    /** What the payload decodes to (battery, noise, button map), when known. */
    val decoded: String? = null,
)

/**
 * State of the read-only Firmware probe.
 *
 * The probe only ever sends the same state reads the official app performs (`FE 01 <cmd>`
 * or the A001 read request). It writes nothing to the headset, so it is safe to run on any
 * connected model, including ids the UI never exposes.
 */
data class ProbeRun(
    val running: Boolean = false,
    val scope: ProbeScope = ProbeScope.KNOWN,
    val processed: Int = 0,
    val total: Int = 0,
    val answered: Int = 0,
    val acknowledged: Int = 0,
    val transport: String? = null,
    val entries: List<ProbeEntry> = emptyList(),
    val advEntries: List<AdvProbeEntry> = emptyList(),
    val pushes: List<ProbePush> = emptyList(),
    val reportPath: String? = null,
    val reportText: String? = null,
) {
    val hasReport: Boolean get() = reportText != null

    val progress: Float
        get() = if (total <= 0) 0f else processed.toFloat() / total
}

private val COMMAND_LABELS: Map<Int, String> = listOf(
    1 to "Reset to defaults",
    2 to "Clear pairing",
    3 to "Factory reset",
    4 to "Music control",
    5 to "Case light",
    6 to "In-ear detection",
    7 to "ANC level",
    8 to "Volume",
    9 to "Game mode",
    10 to "Monitor",
    12 to "Noise mode",
    13 to "Test mode",
    16 to "Sleep mode",
    17 to "Eartip fit test",
    18 to "LED mode",
    20 to "Auto power-off",
    22 to "Balance",
    23 to "ANC setting",
    24 to "Pair name",
    25 to "Voice prompt name",
    29 to "Prompt volume",
    30 to "Take photo",
    31 to "Standby",
    32 to "Equaliser v1",
    34 to "Equaliser v2",
    35 to "LDAC",
    36 to "Multipoint",
    39 to "Adaptive EQ",
    40 to "ANC calibration result",
    41 to "ANC wear state",
    42 to "Wind detection",
    43 to "Button map",
    44 to "Wear detection",
    45 to "Spatial audio",
    46 to "Music mode",
    47 to "Battery",
    48 to "Firmware version",
    50 to "Environment adaptation",
    52 to "TWS",
    53 to "LED switch",
    54 to "LED effect",
    55 to "Play mode",
    57 to "Focus mode",
    58 to "Music state",
    59 to "Music info",
    61 to "Prompt tone",
    62 to "Clock sync",
    63 to "Alarms",
    67 to "AI feature",
    68 to "Max EQ bands",
    69 to "Custom EQ test",
    70 to "Equaliser left",
    71 to "Equaliser right",
    72 to "In-ear sensitivity",
    74 to "Game config",
    77 to "Paired phones",
    79 to "Phone status",
    80 to "Head-gesture enable",
    81 to "Head-gesture map",
    82 to "Sensor test",
    84 to "AI ANC",
    85 to "AI ANC configs",
    86 to "AI ANC configs v2",
    88 to "Hearing health",
    90 to "AI ANC preview",
    91 to "Spatial audio mode",
).toMap()

/** Labels for the documented ids; anything else is reported as a bare id. */
fun commandLabel(command: Int): String =
    COMMAND_LABELS[command] ?: "Command $command"

/**
 * Ids to probe. The normal run covers every documented id; the thorough run sweeps the
 * whole one-byte space so an undocumented/undiscovered answer is still caught.
 *
 * Both are read requests only — [dev.hyperqcy.bluetooth.QcySession.probeCommand] never
 * sends a payload — so no id in either list can change headset state.
 */
fun probeCommands(scope: ProbeScope): List<Int> = when (scope) {
    ProbeScope.KNOWN -> COMMAND_LABELS.keys.sorted()
    ProbeScope.UNUSED -> UNUSED_COMMANDS
    ProbeScope.ALL -> (1..127).toList()
}

/** Which ids a probe asks about, and what the report calls it. */
enum class ProbeScope(internal val reportName: String) {
    KNOWN("documented ids"),
    UNUSED("unused ids"),
    ALL("thorough (ids 1-127)"),
}

/**
 * Ids QCY's app names but this one has no use for yet, because their data format is unknown:
 * adaptive EQ, ANC calibration, ANC wear state, music info, custom EQ test and sensor test.
 */
private val UNUSED_COMMANDS = listOf(39, 40, 41, 59, 69, 82)

fun commandProbeEntry(command: Int, probe: CommandProbe): ProbeEntry = ProbeEntry(
    command = command,
    label = commandLabel(command),
    requestHex = probe.requestHex,
    responseHex = probe.responseHex,
    payloadHex = probe.payloadHex,
    elapsedMs = probe.elapsedMs,
)

/**
 * Plain-text report. Deliberately byte-oriented: the answered-command list is what a
 * firmware analysis needs, and the raw frames make every line verifiable against a log.
 */
fun buildProbeReport(
    deviceName: String,
    address: String,
    firmware: String?,
    transport: String,
    scope: ProbeScope,
    startedAt: Date,
    entries: List<ProbeEntry>,
    advEntries: List<AdvProbeEntry> = emptyList(),
    pushes: List<ProbePush> = emptyList(),
): String {
    val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    val answered = entries.count { it.answered }
    val acknowledged = entries.count { it.acknowledged && !it.answered }
    val silent = entries.count { !it.acknowledged }
    val builder = StringBuilder()
    builder.appendLine("HyperQCY firmware probe")
    builder.appendLine("Device: $deviceName ($address)")
    builder.appendLine("Firmware: ${firmware ?: "not reported"}")
    builder.appendLine("Transport: $transport")
    builder.appendLine("Mode: ${scope.reportName}")
    builder.appendLine("Started: ${format.format(startedAt)}")
    builder.appendLine("Answered with data: $answered / ${entries.size}")
    builder.appendLine("Acknowledged without data: $acknowledged")
    builder.appendLine("No reply: $silent")
    builder.appendLine()
    builder.appendLine(
        "A headset may acknowledge a read it has no answer for; only \"data\" means the id " +
            "is actually reported.",
    )
    builder.appendLine()
    builder.appendLine("cmd    state  ms     request                            response")
    for (entry in entries) {
        val state = when {
            entry.answered -> "data"
            entry.acknowledged -> "ack"
            else -> "none"
        }
        builder.append("#%-5d %-6s %-5d  %-33s  %s".format(
            Locale.US,
            entry.command,
            state,
            entry.elapsedMs,
            entry.requestHex,
            entry.responseHex ?: "-",
        ))
        builder.appendLine()
        entry.payloadHex?.let { builder.appendLine("       data: $it") }
        builder.appendLine("       ${entry.label}")
    }
    if (advEntries.isNotEmpty()) {
        val advAnswered = advEntries.count { it.answered }
        builder.appendLine()
        builder.appendLine("ADV attribute sweep: $advAnswered / ${advEntries.size} answered")
        builder.appendLine("type   state  ms     request                            response")
        for (entry in advEntries) {
            val state = when {
                entry.answered -> "data"
                entry.acknowledged -> "ack"
                else -> "none"
            }
            builder.appendLine(
                "%-6d %-6s %-5d  %-33s  %s".format(
                    Locale.US,
                    entry.type,
                    state,
                    entry.elapsedMs,
                    entry.requestHex,
                    entry.responseHex ?: "-",
                ),
            )
            entry.payloadHex?.let { builder.appendLine("       data: $it") }
            builder.appendLine("       ${advTypeLabel(entry.type)}")
        }
    }
    builder.appendLine()
    builder.appendLine(
        "Device-initiated reports: ${pushes.size} distinct frame(s)",
    )
    for (push in pushes) {
        builder.appendLine("opcode 0x%02X x%-3d %s".format(Locale.US, push.opcode, push.count, push.frameHex))
        push.decoded?.let { builder.appendLine("    decodes to: $it") }
    }
    if (pushes.isEmpty()) {
        builder.appendLine(
            "The headset sent nothing in reply to the status handshake the probe sends at " +
                "start; it does not report state on its own.",
        )
    }
    builder.appendLine()
    builder.appendLine(
        "Every request in this report is a read: FE 01 <id> on JieLi RCSP, or the A001 " +
            "read request. No headset state was modified.",
    )
    return builder.toString()
}

/** Where a probe report was saved: the Downloads-file URI plus a path a person can read. */
data class ProbeReportFile(
    val uri: Uri,
    val name: String,
    val displayPath: String,
)

/** Folder inside Downloads where reports are published. */
const val PROBE_DOWNLOADS_FOLDER = "HyperQCY"

/**
 * Publishes a report under `Download/HyperQCY/` through MediaStore.
 *
 * Android/data is hidden from most file managers and from Windows over USB, which made the
 * reports awkward to reach. A Downloads entry is visible everywhere, needs no permission
 * (the app owns the file it inserted), and is also reachable with `adb pull` from the
 * public storage path. Falls back to the app's external files directory if MediaStore
 * refuses the insert.
 */
fun writeProbeReport(context: Context, text: String, startedAt: Date): ProbeReportFile? =
    writeNamedProbeReport(context, text, startedAt, "firmware-probe")

/** Publishes a USB probe report under `Download/HyperQCY/` with the same naming scheme. */
fun writeUsbProbeReport(context: Context, text: String, startedAt: Date): ProbeReportFile? =
    writeNamedProbeReport(context, text, startedAt, "usb-probe")

private fun writeNamedProbeReport(
    context: Context,
    text: String,
    startedAt: Date,
    prefix: String,
): ProbeReportFile? {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(startedAt)
    val name = "$prefix-$stamp.txt"
    val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$PROBE_DOWNLOADS_FOLDER"
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, "text/plain")
        put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val published = runCatching {
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return@runCatching null
        val wrote = runCatching {
            resolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
        }.getOrDefault(false)
        if (!wrote) {
            runCatching { resolver.delete(uri, null, null) }
            return@runCatching null
        }
        resolver.update(
            uri,
            ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
            null,
            null,
        )
        ProbeReportFile(uri, name, "Download/$PROBE_DOWNLOADS_FOLDER/$name")
    }.getOrNull()
    if (published != null) return published

    val dir = context.getExternalFilesDir(null) ?: context.filesDir
    return runCatching {
        dir.mkdirs()
        val file = File(dir, name).apply { writeText(text) }
        ProbeReportFile(Uri.fromFile(file), name, file.absolutePath)
    }.getOrNull()
}

/** Reads a report saved by [writeProbeReport], from either MediaStore or a plain file path. */
fun readProbeReport(context: Context, path: String): String? = runCatching {
    val uri = Uri.parse(path)
    if (uri.scheme == "content") {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    } else {
        File(uri.path ?: path).readText()
    }
}.getOrNull()

/** File name of a saved report path (content URI or file path). */
fun probeReportName(path: String): String =
    Uri.parse(path).lastPathSegment ?: File(path).name

/**
 * Reports written by [writeProbeReport], newest first.
 *
 * MediaStore owns the published copies; older reports saved by previous versions under the
 * app's external files directory stay listed so they can still be compared.
 */
fun listProbeReports(context: Context, limit: Int = 20): List<SavedProbeReport> {
    val reports = mutableListOf<SavedProbeReport>()
    val projection = arrayOf(
        MediaStore.Downloads._ID,
        MediaStore.Downloads.DISPLAY_NAME,
        MediaStore.Downloads.DATE_MODIFIED,
    )
    val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND " +
        "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
    runCatching {
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            arrayOf("${Environment.DIRECTORY_DOWNLOADS}/$PROBE_DOWNLOADS_FOLDER%", "firmware-probe-%.txt"),
            "${MediaStore.Downloads.DATE_MODIFIED} DESC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val name = cursor.getString(1) ?: continue
                val modified = cursor.getLong(2) * 1_000L
                reports += SavedProbeReport(
                    path = ContentUris.withAppendedId(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        id,
                    ).toString(),
                    name = name,
                    modifiedMillis = modified,
                )
            }
        }
    }
    val legacyDir = context.getExternalFilesDir(null)
    runCatching {
        legacyDir?.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.startsWith("firmware-probe-") && it.name.endsWith(".txt") }
            .forEach {
                reports += SavedProbeReport(it.absolutePath, it.name, it.lastModified())
            }
    }
    return reports
        .sortedByDescending { it.modifiedMillis }
        .distinctBy { it.name }
        .take(limit)
}
