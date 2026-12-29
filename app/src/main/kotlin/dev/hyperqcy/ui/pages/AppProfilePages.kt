package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import dev.hyperqcy.apps.AppProfile
import dev.hyperqcy.apps.LaunchableApp
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.designsystem.TextField
import dev.hyperqcy.monitor.noiseModeLabel
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

private const val LEAVE_ALONE = "Leave as it is"

/** The apps that have headset settings of their own. */
fun LazyListScope.SettingsAppProfilesPage(
    profiles: List<AppProfile>,
    active: AppProfile?,
    usageAccess: Boolean,
    onRequestUsageAccess: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (AppProfile) -> Unit,
) {
    if (!usageAccess) {
        SettingsGroup(key = "apps-access", title = "Permissions") {
            ArrowPreference(
                title = "Allow usage access",
                summary = "Without it HyperQCY cannot see which app is open, and profiles do nothing",
                icon = HqIcons.Warning,
                onClick = onRequestUsageAccess,
            )
        }
    }
    SettingsGroup(key = "apps-list", title = "Apps") {
        for (profile in profiles) {
            ArrowPreference(
                title = profile.label,
                summary = profile.summary(),
                value = "Active".takeIf { active?.packageName == profile.packageName },
                icon = HqIcons.Apps,
                onClick = { onOpen(profile) },
            )
        }
        ArrowPreference(
            title = "Add an app",
            icon = HqIcons.Plus,
            onClick = onAdd,
        )
    }
    PageItem(key = "apps-note") {
        Note(
            "While one of these apps is on screen, the headset uses its settings. " +
                "The app names stay on this phone.",
        )
    }
}

internal fun AppProfile.summary(): String = listOfNotNull(
    noiseMode?.let(::noiseModeLabel),
    gameMode?.let { if (it) "Game mode on" else "Game mode off" },
    curve,
).joinToString(" · ").ifEmpty { "Changes nothing yet" }

/** Every app of the phone, in one group per first letter so a long list stays smooth. */
fun LazyListScope.SettingsAppPickerPage(
    apps: List<LaunchableApp>?,
    query: String,
    onQuery: (String) -> Unit,
    onPick: (LaunchableApp) -> Unit,
) {
    PageItem(key = "picker-search") {
        TextField(
            value = query,
            onValueChange = onQuery,
            label = "Search",
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (apps == null) {
        PageItem(key = "picker-loading") { Note("Reading the installed apps…") }
        return
    }
    val matches = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
    if (matches.isEmpty()) {
        PageItem(key = "picker-empty") { Note("No app with that name") }
    }
    for ((letter, group) in matches.groupBy { (it.label.trim().firstOrNull() ?: '#').uppercase() }) {
        SettingsGroup(key = "picker-$letter", title = letter) {
            for (app in group) {
                ArrowPreference(title = app.label, onClick = { onPick(app) })
            }
        }
    }
}

/** What the headset does while one app is on screen. */
fun LazyListScope.SettingsAppProfilePage(
    profile: AppProfile,
    curves: List<String>,
    onChange: (AppProfile) -> Unit,
    onDelete: () -> Unit,
) {
    SettingsGroup(key = "profile-settings", title = "While this app is open") {
        val modes = listOf(null, NoiseMode.ANC, NoiseMode.TRANSPARENCY, NoiseMode.OFF)
        OverlayDropdownPreference(
            items = modes.map { mode -> mode?.let(::noiseModeLabel) ?: LEAVE_ALONE },
            selectedIndex = modes.indexOf(profile.noiseMode).coerceAtLeast(0),
            title = "Noise control",
            icon = HqIcons.NoiseCancel,
            onSelectedIndexChange = { onChange(profile.copy(noiseMode = modes[it])) },
        )
        val switches = listOf(null, true, false)
        OverlayDropdownPreference(
            items = listOf(LEAVE_ALONE, "On", "Off"),
            selectedIndex = switches.indexOf(profile.gameMode),
            title = "Game mode",
            icon = HqIcons.Game,
            onSelectedIndexChange = { onChange(profile.copy(gameMode = switches[it])) },
        )
        // A deleted curve stays in the list, so the row says what the profile asks for.
        val names = (listOf(null) + curves + profile.curve).distinct()
        OverlayDropdownPreference(
            items = names.map { it ?: LEAVE_ALONE },
            selectedIndex = names.indexOf(profile.curve),
            title = "Equaliser",
            summary = when {
                profile.curve != null && profile.curve !in curves -> "This curve was deleted"
                names.size == 1 -> "Save a curve on the sound page to choose it here"
                else -> null
            },
            icon = HqIcons.Equalizer,
            enabled = names.size > 1,
            onSelectedIndexChange = { onChange(profile.copy(curve = names[it])) },
        )
    }
    SettingsGroup(key = "profile-after", title = "Afterwards") {
        SwitchPreference(
            title = "Go back when the app is left",
            summary = "Puts back the settings from before",
            icon = HqIcons.Reset,
            checked = profile.restore,
            onCheckedChange = { onChange(profile.copy(restore = it)) },
        )
        ConfirmPreferenceRow(
            title = "Delete this profile",
            summary = "The headset stops reacting to this app",
            confirmTitle = "Delete ${profile.label}?",
            confirmBody = "The app itself stays as it is.",
            icon = HqIcons.Trash,
            confirmLabel = "Delete",
            onConfirm = onDelete,
        )
    }
}
