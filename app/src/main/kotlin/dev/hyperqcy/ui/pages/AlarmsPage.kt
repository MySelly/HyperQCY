package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.OverlayDialog
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.Switch
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.protocol.Alarm
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

/**
 * Earphone alarms (cmd 63, APK panel type 109).
 *
 * List rows mirror `EarphoneAlarmListAdapter`: tap opens the editor, the end switch
 * flips enable over the same EDIT opcode the APK uses. Add is hidden at
 * [Alarm.MAX_COUNT], matching the APK's title-bar "+" behaviour.
 */
fun LazyListScope.SettingsAlarmsPage(
    alarms: List<Alarm>?,
    onAdd: (hour: Int, minute: Int, cycle: Int) -> Unit,
    onEdit: (Alarm) -> Unit,
    onToggle: (Int, Boolean) -> Unit,
    onDelete: (Int) -> Unit,
) {
    if (alarms == null) {
        PageItem(key = "alarms") {
            NotReportedRow()
        }
        return
    }

    SettingsGroup(key = "alarms-list", title = "Alarms") {
        if (alarms.isEmpty()) {
            ArrowPreference(
                title = "No alarms",
                icon = HqIcons.Alarm,
                summary = "The headset can store up to ${Alarm.MAX_COUNT}",
            )
        }
        for (alarm in alarms.sortedBy { it.id }) {
            AlarmRow(
                alarm = alarm,
                onEdit = onEdit,
                onToggle = { onToggle(alarm.id, it) },
                onDelete = { onDelete(alarm.id) },
            )
        }
        if (alarms.size < Alarm.MAX_COUNT) {
            AddAlarmRow(onAdd = onAdd)
        }
    }
}

@Composable
private fun AlarmRow(
    alarm: Alarm,
    onEdit: (Alarm) -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var showEditor by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    ArrowPreference(
        title = alarm.timeLabel(),
        summary = repeatLabel(alarm),
        icon = HqIcons.Alarm,
        onClick = { showEditor = true },
        endActions = {
            Switch(
                checked = alarm.enabled,
                onCheckedChange = onToggle,
            )
        },
    )

    if (showEditor) {
        AlarmEditorDialog(
            title = "Edit alarm",
            initialHour = alarm.hour,
            initialMinute = alarm.minute,
            initialCycle = alarm.cycle,
            onDismiss = { showEditor = false },
            onCommit = { hour, minute, cycle ->
                showEditor = false
                onEdit(alarm.copy(hour = hour, minute = minute, cycle = cycle))
            },
            onDelete = {
                showEditor = false
                showDelete = true
            },
        )
    }

    if (showDelete) {
        OverlayDialog(
            show = true,
            title = "Delete alarm?",
            summary = "This alarm is removed from the headset.",
            onDismissRequest = { showDelete = false },
        ) {
            DialogActions(
                confirmLabel = "Delete",
                onConfirm = {
                    showDelete = false
                    onDelete()
                },
                onDismiss = { showDelete = false },
                danger = true,
            )
        }
    }
}

@Composable
private fun AddAlarmRow(onAdd: (hour: Int, minute: Int, cycle: Int) -> Unit) {
    var showEditor by remember { mutableStateOf(false) }

    ArrowPreference(
        title = "Add alarm",
        icon = HqIcons.Plus,
        summary = "Up to ${Alarm.MAX_COUNT} alarms on the headset",
        onClick = { showEditor = true },
    )

    if (showEditor) {
        AlarmEditorDialog(
            title = "Add alarm",
            initialHour = 7,
            initialMinute = 0,
            initialCycle = Alarm.CYCLE_ONCE,
            onDismiss = { showEditor = false },
            onCommit = { hour, minute, cycle ->
                showEditor = false
                onAdd(hour, minute, cycle)
            },
            onDelete = null,
        )
    }
}

/**
 * Hour / minute / repeat editor. The APK's `EarphoneAddEditAlarmActivity` uses
 * cyclic wheels and a day multi-select whose summary collapses to
 * "Only once" / "Weekday" / "Every day"; the dropdown + day switches below do the
 * same job with the components miuix publishes.
 */
@Composable
private fun AlarmEditorDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    initialCycle: Int,
    onDismiss: () -> Unit,
    onCommit: (hour: Int, minute: Int, cycle: Int) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var hour by remember { mutableStateOf(initialHour.coerceIn(0, 23)) }
    var minute by remember { mutableStateOf(initialMinute.coerceIn(0, 59)) }
    var cycle by remember { mutableStateOf(initialCycle and 0x7F) }
    var customDays by remember {
        mutableStateOf(
            cycle != Alarm.CYCLE_ONCE &&
                cycle != Alarm.CYCLE_WEEKDAY &&
                cycle != Alarm.CYCLE_EVERY_DAY,
        )
    }

    val hourItems = remember { (0..23).map { h -> h.toString().padStart(2, '0') } }
    val minuteItems = remember { (0..59).map { m -> m.toString().padStart(2, '0') } }
    val repeatItems = remember {
        listOf("Only once", "Weekday", "Every day", "Custom days")
    }
    val repeatIndex = when {
        customDays -> 3
        cycle == Alarm.CYCLE_ONCE -> 0
        cycle == Alarm.CYCLE_WEEKDAY -> 1
        cycle == Alarm.CYCLE_EVERY_DAY -> 2
        else -> 3
    }

    OverlayDialog(
        show = true,
        title = title,
        summary = Alarm.cycleLabel(cycle),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OverlayDropdownPreference(
                items = hourItems,
                selectedIndex = hour,
                title = "Hour",
                onSelectedIndexChange = { hour = it },
            )
            OverlayDropdownPreference(
                items = minuteItems,
                selectedIndex = minute,
                title = "Minute",
                onSelectedIndexChange = { minute = it },
            )
            OverlayDropdownPreference(
                items = repeatItems,
                selectedIndex = repeatIndex,
                title = "Repeat",
                onSelectedIndexChange = { index ->
                    when (index) {
                        0 -> {
                            customDays = false
                            cycle = Alarm.CYCLE_ONCE
                        }
                        1 -> {
                            customDays = false
                            cycle = Alarm.CYCLE_WEEKDAY
                        }
                        2 -> {
                            customDays = false
                            cycle = Alarm.CYCLE_EVERY_DAY
                        }
                        else -> customDays = true
                    }
                },
            )
            if (customDays || repeatIndex == 3) {
                for (day in 0..6) {
                    SwitchPreference(
                        title = Alarm.DAY_NAMES[day],
                        checked = (cycle shr day) and 1 == 1,
                        onCheckedChange = { enabled ->
                            val bit = 1 shl day
                            cycle = if (enabled) cycle or bit else cycle and bit.inv()
                        },
                    )
                }
            }
            DialogActions(
                confirmLabel = "OK",
                onConfirm = { onCommit(hour, minute, cycle and 0x7F) },
                onDismiss = onDismiss,
            )
            if (onDelete != null) {
                ActionButton(
                    text = "Delete alarm",
                    icon = HqIcons.Trash,
                    style = ActionStyle.Danger,
                    onClick = onDelete,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Chosen days are joined as separate parts, so each day name is translated by itself. */
private fun repeatLabel(alarm: Alarm): String {
    val label = alarm.cycleLabel()
    val days = label.split(' ')
    return if (days.all { it.length == 3 }) days.joinToString(" · ") else label
}
