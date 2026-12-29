package dev.hyperqcy.ui.pages

import androidx.compose.foundation.lazy.LazyListScope
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.location.LastSeen
import dev.hyperqcy.ui.SettingsGroup

/** What the app does on the phone itself, outside its own screen. */
data class PhoneState(
    val keepConnected: Boolean = true,
    val linked: Boolean = false,
    val rememberPlace: Boolean = false,
    val placeInBackground: Boolean = false,
    val lastSeen: LastSeen? = null,
)

class PhoneActions(
    val onKeepConnected: (Boolean) -> Unit = {},
    val onLinked: (Boolean) -> Unit = {},
    val onAddTile: () -> Unit = {},
    val onAddWidget: () -> Unit = {},
    val onRememberPlace: (Boolean) -> Unit = {},
    val onPlaceInBackground: () -> Unit = {},
    val onOpenPlace: (LastSeen) -> Unit = {},
)

fun LazyListScope.SettingsPhonePage(state: PhoneState, actions: PhoneActions) {
    SettingsGroup(key = "phone-connection", title = "Connection") {
        SwitchPreference(
            title = "Stay connected in the background",
            summary = "Keeps the notification, automation and app profiles working after the app is closed",
            icon = HqIcons.Bluetooth,
            checked = state.keepConnected,
            onCheckedChange = actions.onKeepConnected,
        )
        SwitchPreference(
            title = "Connect by itself",
            summary = "The phone starts HyperQCY when the headset is switched on",
            icon = HqIcons.Headset,
            checked = state.linked,
            onCheckedChange = actions.onLinked,
        )
        Note(
            "HyperOS also needs autostart and no battery limit for HyperQCY, " +
                "otherwise it closes the app in the background.",
        )
    }
    SettingsGroup(key = "phone-shortcuts", title = "Shortcuts") {
        ArrowPreference(
            title = "Add the Quick Settings tile",
            summary = "Changes the noise mode from the notification shade",
            icon = HqIcons.NoiseCancel,
            onClick = actions.onAddTile,
        )
        ArrowPreference(
            title = "Add the home screen widget",
            summary = "Battery and noise mode",
            icon = HqIcons.Widget,
            onClick = actions.onAddWidget,
        )
    }
    SettingsGroup(key = "phone-place", title = "Lost headset") {
        SwitchPreference(
            title = "Remember the last place",
            summary = "Saves where the phone was when the connection ended. It stays on this phone.",
            icon = HqIcons.Place,
            checked = state.rememberPlace,
            onCheckedChange = actions.onRememberPlace,
        )
        if (state.rememberPlace && !state.placeInBackground) {
            ArrowPreference(
                title = "Allow location all the time",
                summary = "Without it the place is only saved while the app is open",
                icon = HqIcons.Warning,
                onClick = actions.onPlaceInBackground,
            )
        }
        val place = state.lastSeen
        if (state.rememberPlace && place != null) {
            LastSeenRow(place, onOpen = { actions.onOpenPlace(place) })
        }
    }
}
