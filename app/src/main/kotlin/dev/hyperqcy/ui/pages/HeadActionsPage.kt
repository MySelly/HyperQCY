package dev.hyperqcy.ui.pages

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.FeatureEmblem
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.protocol.HeadActionCatalog
import dev.hyperqcy.protocol.HeadActionEvent
import dev.hyperqcy.protocol.TouchAction
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

/**
 * Head-gesture action config (cmds 80/81, APK panel type 114
 * `HeadActionConfigActivity`).
 *
 * Layout mirrors the APK screen: a master switch (cmd 80, a single value) that gates
 * the gesture list, then one row per event offering the panel's function list. Each
 * pick writes a single `[eventID, funCmd]` pair on cmd 81 — never the whole map — and
 * the session re-pulls 81 so the device's own map is authoritative, which is exactly
 * what `HeadActionFuncListPopup` does.
 *
 * Event names and per-event function lists come from panel JSON in the official app
 * (`ActionConfigData` / `EventItemData` / `FunItemData`), which is server-defined per
 * device model and not baked into the APK. HyperQCY therefore takes a [catalog] when
 * one is available and otherwise labels whatever event ids the headset reported with
 * honest fallbacks ([HeadActionEvent.fallbackName]) instead of inventing ids.
 */
fun LazyListScope.SettingsHeadActionsPage(
    enabled: Boolean?,
    actions: TouchSettings?,
    catalog: HeadActionCatalog = HeadActionCatalog.EMPTY,
    onEnabled: (Boolean) -> Unit,
    onAssign: (eventId: Int, funCmd: Int) -> Unit,
) {
    if (enabled == null && actions == null) {
        PageItem(key = "head-actions") {
            NotReportedRow()
        }
        return
    }

    item(key = "head-actions-emblem") { FeatureEmblem(HqIcons.Nod, on = enabled != false) }
    SettingsGroup(key = "head-actions-master") {
        HeadActionsMasterRow(enabled = enabled, onEnabled = onEnabled)
    }

    // The APK hides the gesture list while the master switch is off
    // (`contentRecycler` visibility). A device that only answers cmd 81 still gets
    // its list.
    val listVisible = enabled == true || (enabled == null && actions != null)
    if (!listVisible) return

    SettingsGroup(key = "head-actions-list", title = "Gestures") {
        val reported = actions?.actions.orEmpty()
        val events = remember(catalog, reported.keys) {
            val covered = catalog.covering(reported.keys).events
            if (covered.isNotEmpty()) {
                covered
            } else {
                reported.keys.sorted().map { HeadActionEvent.fromReportedId(it) }
            }
        }
        if (events.isEmpty()) {
            GestureEmptyRow()
        }
        for (event in events) {
            GestureRow(
                event = event,
                catalog = catalog,
                reported = reported,
                onAssign = onAssign,
            )
        }
    }
}

@Composable
private fun HeadActionsMasterRow(
    enabled: Boolean?,
    onEnabled: (Boolean) -> Unit,
) {
    SwitchPreference(
        title = "Head controls",
        icon = HqIcons.Nod,
        summary = when (enabled) {
            true -> "Answer calls and control playback with head movements"
            false -> "Off — head movements do nothing"
            null -> "This headset has not reported the switch yet"
        },
        checked = enabled == true,
        onCheckedChange = onEnabled,
        enabled = enabled != null,
    )
}

@Composable
private fun GestureEmptyRow() {
    ArrowPreference(
        title = "No gestures",
        summary = "The headset has not listed any head gestures",
    )
}

@Composable
private fun GestureRow(
    event: HeadActionEvent,
    catalog: HeadActionCatalog,
    reported: Map<Int, Int>,
    onAssign: (Int, Int) -> Unit,
) {
    val functions = event.functions
    val resolved = catalog.resolvedFun(event.eventId, reported)
    val selectedIndex = functions.indexOfFirst { it.cmd == resolved }.coerceAtLeast(0)
    val summary = functions.getOrNull(selectedIndex)?.name
        ?: TouchAction.fromWire(resolved)?.pickerLabel
        ?: "Function $resolved"

    OverlayDropdownPreference(
        items = remember(functions) { functions.map { it.name } },
        selectedIndex = selectedIndex,
        title = event.title,
        summary = summary,
        onSelectedIndexChange = { index ->
            functions.getOrNull(index)?.let { onAssign(event.eventId, it.cmd) }
        },
    )
}