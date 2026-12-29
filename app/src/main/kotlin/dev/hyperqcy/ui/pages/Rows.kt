package dev.hyperqcy.ui.pages

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDialog
import dev.hyperqcy.designsystem.SliderPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.designsystem.TextField
import dev.hyperqcy.location.LastSeen
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Shown when a page has no reported feature at all. */
@Composable
internal fun NotReportedRow() {
    Note("This headset has not reported this feature yet.")
}

/** The two buttons every confirmation dialog ends with. */
@Composable
internal fun DialogActions(
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
    confirmEnabled: Boolean = true,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ActionButton(
            text = confirmLabel,
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth(),
            style = if (danger) ActionStyle.Danger else ActionStyle.Primary,
            enabled = confirmEnabled,
        )
        ActionButton(text = "Cancel", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * A slider that writes to the headset once, when the drag ends.
 *
 * [SliderPreference] reports every dragged pixel through `onValueChange`. Forwarding those
 * straight to the device sent dozens of writes a second, and each one raised and cleared the
 * "Applying…" state, so the whole screen strobed while a value was dragged. This keeps the
 * drag in local state, so the thumb and [valueText] follow the finger, and calls [onCommit]
 * once on release. The committed value is held until the reported one catches up (or for a
 * short grace period, if the headset never echoes it), so the thumb does not jump back while
 * the write is still in flight.
 */
@Composable
internal fun CommitSliderPreference(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onCommit: (Float) -> Unit,
    valueText: (Float) -> String,
    enabled: Boolean = true,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var pending by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(value, pending) {
        val held = pending ?: return@LaunchedEffect
        if (abs(value - held) < 0.001f) {
            pending = null
            return@LaunchedEffect
        }
        delay(700)
        if (pending == held) pending = null
    }
    val shown = drag ?: pending ?: value
    SliderPreference(
        title = title,
        value = shown,
        onValueChange = { drag = it },
        onValueChangeFinished = {
            val committed = drag
            drag = null
            if (committed != null) {
                pending = committed
                onCommit(committed)
            }
        },
        valueRange = valueRange,
        valueText = valueText(shown),
        enabled = enabled,
    )
}

/** A row for an action that cannot be undone; it always asks first. */
@Composable
internal fun ConfirmPreferenceRow(
    title: String,
    summary: String,
    confirmTitle: String,
    confirmBody: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    icon: ImageVector? = null,
) {
    var show by remember { mutableStateOf(false) }
    ArrowPreference(title = title, summary = summary, icon = icon, onClick = { show = true })
    OverlayDialog(
        show = show,
        title = confirmTitle,
        summary = confirmBody,
        onDismissRequest = { show = false },
    ) {
        DialogActions(
            confirmLabel = confirmLabel,
            danger = true,
            onConfirm = {
                show = false
                onConfirm()
            },
            onDismiss = { show = false },
        )
    }
}

/** What else happens when a switch is turned on (or off), to be agreed to first. */
internal class SwitchConflict(
    val warning: String,
    val confirmLabel: String = "Turn on",
    private val onEnable: Boolean = true,
    private val onDisable: Boolean = false,
) {
    fun appliesTo(turningOn: Boolean): Boolean = if (turningOn) onEnable else onDisable
}

internal val MultipointConflict = SwitchConflict(
    "While two devices are connected, LDAC is turned off and the headset uses a standard codec.",
)

internal val SpaceAudioConflict = SwitchConflict(
    "Space audio cannot be used with LDAC. Turning it on restarts the headset and turns LDAC off.",
)

/** Only a conflict while the headset is set to hold two connections. */
internal fun ldacConflict(multipoint: Boolean?): SwitchConflict? = if (multipoint == true) {
    SwitchConflict("Turning on LDAC turns off Multipoint, so only one device stays connected at a time.")
} else {
    null
}

/** The model whose vendor panel differs most from the others: its own scenes, presets and switches. */
internal fun isH3S(deviceName: String?): Boolean = deviceName.orEmpty().contains("h3s", ignoreCase = true)

/** The H3S restarts itself on either change; the older panels do not. */
internal fun gameModeConflict(deviceName: String?): SwitchConflict? = if (isH3S(deviceName)) {
    SwitchConflict(
        warning = "Turning game mode on or off restarts the headset automatically.",
        confirmLabel = "Restart",
        onDisable = true,
    )
} else {
    null
}

@Composable
internal fun ConflictDialog(
    show: Boolean,
    title: String,
    conflict: SwitchConflict?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Dialogs animate out after `show` turns false; keep the last text until then.
    var last by remember { mutableStateOf(title to conflict) }
    if (show && (title to conflict) != last) last = title to conflict
    OverlayDialog(
        show = show,
        title = last.first,
        summary = last.second?.warning,
        onDismissRequest = onDismiss,
    ) {
        DialogActions(
            confirmLabel = last.second?.confirmLabel ?: "Turn on",
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
    }
}

/** Switch row that asks first when the change has a side effect described by [conflict]. */
@Composable
internal fun WarningSwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    conflict: SwitchConflict?,
    summary: String? = null,
    icon: ImageVector? = null,
) {
    // The value that was asked for, not just "a dialog is open": confirming must be able to turn
    // the switch off as well as on.
    var asked by remember { mutableStateOf<Boolean?>(null) }
    SwitchPreference(
        title = title,
        summary = summary,
        checked = checked,
        icon = icon,
        onCheckedChange = { next -> if (conflict?.appliesTo(next) == true) asked = next else onCheckedChange(next) },
    )
    ConflictDialog(
        show = asked != null,
        title = title,
        conflict = conflict,
        onConfirm = {
            val next = asked
            asked = null
            if (next != null) onCheckedChange(next)
        },
        onDismiss = { asked = null },
    )
}

/** The name other devices see while pairing; opens a text dialog. */
@Composable
internal fun PairNameEditorRow(currentName: String?, onCommit: (String) -> Unit, icon: ImageVector? = null) {
    var show by remember { mutableStateOf(false) }
    var draft by remember(currentName) { mutableStateOf(currentName ?: "QCY") }
    ArrowPreference(
        title = "Pair name",
        value = currentName ?: "Not reported",
        icon = icon,
        onClick = { show = true },
        enabled = currentName != null,
    )
    OverlayDialog(
        show = show,
        title = "Rename headset",
        summary = "This is the name other devices see while pairing",
        onDismissRequest = { show = false },
    ) {
        TextField(
            value = draft,
            onValueChange = { draft = it },
            label = "Device name",
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
        DialogActions(
            confirmLabel = "Save",
            onConfirm = {
                show = false
                onCommit(draft.trim().ifEmpty { currentName ?: "QCY" })
            },
            onDismiss = { show = false },
        )
    }
}

/** Where and when a headset was last connected; opens the map. */
@Composable
internal fun LastSeenRow(place: LastSeen, onOpen: () -> Unit) {
    val context = LocalContext.current
    val time = remember(place) {
        DateUtils.formatDateTime(
            context,
            place.timeMillis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
        )
    }
    ArrowPreference(
        title = "Show the last place",
        summary = listOfNotNull(
            place.name,
            time,
            "within ${place.accuracyMeters} m".takeIf { place.accuracyMeters > 0 },
        ).joinToString(" · "),
        icon = HqIcons.Place,
        onClick = onOpen,
    )
}
