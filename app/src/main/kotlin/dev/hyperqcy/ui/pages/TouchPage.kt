package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.FeatureEmblem
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.protocol.TouchAction
import dev.hyperqcy.protocol.TouchGesture
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

/** What each tap or button does, one row for every control the headset really has. */
fun LazyListScope.SettingsTouchPage(
    settings: TouchSettings?,
    useButtonIds: Boolean,
    deviceName: String? = null,
    onAction: (Int, TouchAction) -> Unit,
    onOpenTouchCheck: () -> Unit,
    onReload: () -> Unit,
    available: Boolean = false,
    touchEnabled: Boolean? = null,
    onTouchEnabled: (Boolean) -> Unit = {},
) {
    if (touchEnabled != null) {
        item(key = "touch-emblem") { FeatureEmblem(HqIcons.Touch, on = touchEnabled) }
        SettingsGroup(key = "touch-enable") {
            SwitchPreference(
                title = "Touch controls",
                summary = "Turn the headset's touch gestures on or off",
                icon = HqIcons.Touch,
                checked = touchEnabled,
                onCheckedChange = onTouchEnabled,
            )
        }
    }
    val actions = settings?.actions
    if (!actions.isNullOrEmpty()) {
        touchKeys(actions, useButtonIds, deviceName, onAction)
    } else if (available && !useButtonIds) {
        unreadGestures(deviceName, onAction, onReload)
    } else {
        PageItem(key = "touch-empty") {
            if (useButtonIds) {
                // Physical buttons are named and numbered by the headset's panel data. Without
                // that read there is nothing truthful to list, so say so rather than showing the
                // earbud gesture table.
                Note("Physical buttons are only listed once the headset reports them")
            } else {
                NotReportedRow()
            }
            ReadAgainButton(onReload)
        }
    }

    // The APK's `TouchCheckActivity` test screen. It needs only cmd 13, so it is offered
    // even when the headset never reported a touch map.
    SettingsGroup(key = "touch-diagnostics", title = "Diagnostics") {
        ArrowPreference(
            title = "Touch check",
            summary = "Check that every gesture is registering",
            icon = HqIcons.Check,
            onClick = onOpenTouchCheck,
        )
    }
}

@Composable
private fun ReadAgainButton(onReload: () -> Unit) {
    ActionButton(
        text = "Read buttons again",
        onClick = onReload,
        modifier = Modifier.fillMaxWidth(),
        icon = HqIcons.Refresh,
    )
}

/** One row for each control in the reported map. */
private fun LazyListScope.touchKeys(
    actions: Map<Int, Int>,
    useButtonIds: Boolean,
    deviceName: String?,
    onAction: (Int, TouchAction) -> Unit,
) {
    SettingsGroup(key = "touch-gestures", title = if (useButtonIds) "Buttons" else "Gestures") {
        val panelActions = remember(deviceName) { TouchAction.panelActions(deviceName) }
        val visibleActions = remember(actions, deviceName, useButtonIds) {
            actions.filterKeys { keyId -> isVisibleTouchKey(keyId, deviceName, useButtonIds) }.toSortedMap()
        }
        for ((keyId, wireAction) in visibleActions) {
            val current = TouchAction.fromWire(wireAction) ?: TouchAction.NONE
            // The panel's list, plus whatever the headset actually reported even if the
            // panel does not offer it — the reported state must stay selectable.
            val choices = remember(deviceName, current) {
                if (current in panelActions) panelActions else panelActions + current
            }
            val actionLabels = remember(deviceName, current) { choices.map { it.pickerLabelFor(deviceName) } }
            OverlayDropdownPreference(
                items = actionLabels,
                selectedIndex = choices.indexOf(current),
                title = touchKeyLabel(keyId, useButtonIds, deviceName),
                onSelectedIndexChange = { index -> choices.getOrNull(index)?.let { onAction(keyId, it) } },
            )
        }
    }
}

/**
 * The standard gestures of a pair of earbuds whose map is still unknown.
 *
 * The first answer is regularly lost on connection setup, but the headset still accepts a write
 * for one gesture at a time, so a gesture can be assigned without waiting for the map.
 *
 * Only for earbuds: over-ear models have physical buttons whose ids and names come from the
 * vendor panel data, and this table uses ear ids that are not those buttons. Listing them would
 * invite writes for keys the headset lacks.
 */
private fun LazyListScope.unreadGestures(
    deviceName: String?,
    onAction: (Int, TouchAction) -> Unit,
    onReload: () -> Unit,
) {
    PageItem(key = "touch-unread") {
        Note("The headset has not reported its gestures yet. You can still choose one below.")
        ReadAgainButton(onReload)
    }
    SettingsGroup(key = "touch-gestures", title = "Gestures") {
        // Only the functions this model's vendor panel offers; unknown models keep the full table.
        val choices = remember(deviceName) { TouchAction.panelActions(deviceName) }
        val actionLabels = remember(deviceName) { choices.map { it.pickerLabelFor(deviceName) } }
        for (gesture in TouchGesture.entries) {
            OverlayDropdownPreference(
                items = actionLabels,
                // Nothing is known to be selected, so nothing is shown as selected.
                selectedIndex = -1,
                title = gesture.label,
                onSelectedIndexChange = { index ->
                    choices.getOrNull(index)?.let { onAction(gesture.wireId, it) }
                },
            )
        }
    }
}

/**
 * Label for a reported key id.
 *
 * Earbuds use the standard gesture ids 1..10. Over-ear models (the H3 among them) expose
 * real buttons instead; their panel eventIDs are packed as `(side << 8) | key`, so the low
 * byte is the button position on that side. [useButtonIds] forces button labels for models
 * known to be over-ear even if a firmware reuses the small ids.
 */
private fun touchKeyLabel(keyId: Int, useButtonIds: Boolean, deviceName: String?): String {
    if (!useButtonIds) {
        TouchGesture.entries.firstOrNull { it.wireId == keyId }?.let { return it.label }
    }
    if (useButtonIds && isH3S(deviceName)) {
        when (keyId) {
            769 -> return "Volume down"
            1281 -> return "Volume up"
            1793 -> return "Multi-function · Single tap"
            1794 -> return "Multi-function · Double tap"
            1795 -> return "Multi-function · Triple tap"
            1796 -> return "Multi-function · Quadruple tap"
        }
    }
    val side = (keyId shr 8) and 0xFF
    val key = keyId and 0xFF
    // The H3 reports four sides (3, 5, 7 and 9) with gesture slots 1-5 and 0x81-0x85. Side 3
    // is the one this app has a name for; the others are shown by their raw side and key
    // rather than as a decimal key id, which hid which physical control they belong to.
    return when (side) {
        0 -> "Button $keyId"
        1 -> "Left button $key"
        2 -> "Right button $key"
        3 -> "Headphone button $key"
        else -> if (key >= 0x80) {
            "Button (side $side, key 0x%02X)".format(key)
        } else {
            "Button (side $side, key $key)"
        }
    }
}

/**
 * The physical button and gesture slots the connected model actually has.
 *
 * Both the H3 family and the older JieLi firmware report placeholder entries in the button
 * map for slots that have no physical control (and earbud maps can carry ids outside the
 * standard gesture table). Showing every raw map entry invented buttons the headset does
 * not have, so the page filters to the model's real controls:
 *
 * * H3S: the panel lists three physical controls — Volume + (1281), Volume − (769) and the
 *   multi-function button (1793 single, 1794 double, 1795 triple, 1796 quadruple).
 * * Other over-ear H3 firmware: only the side ids the H3 panel uses (3, 5, 7, 9).
 * * Earbuds: the standard gesture ids the app has labels for.
 */
private fun isVisibleTouchKey(keyId: Int, deviceName: String?, useButtonIds: Boolean): Boolean {
    if (!useButtonIds) {
        return TouchGesture.entries.any { it.wireId == keyId }
    }
    if (isH3S(deviceName)) {
        return keyId == 769 || keyId == 1281 || keyId in 1793..1796
    }
    val side = (keyId shr 8) and 0xFF
    val key = keyId and 0xFF
    if (side !in setOf(3, 5, 7, 9)) return false
    return key in 1..5 || key in 0x81..0x85
}
