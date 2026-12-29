package dev.hyperqcy.ui.pages

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import dev.hyperqcy.BuildConfig
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

/** The headset's own name, and the three resets; each reset asks first. */
fun LazyListScope.SettingsMorePage(
    pairName: String?,
    firmwareLeft: String?,
    firmwareRight: String?,
    onPairName: (String) -> Unit,
    onResetDefault: () -> Unit,
    onClearPairing: () -> Unit,
    onFactoryReset: () -> Unit,
) {
    SettingsGroup(key = "more-identity", title = "Identity") {
        PairNameEditorRow(currentName = pairName, onCommit = onPairName, icon = HqIcons.Edit)
        ArrowPreference(
            title = "Firmware",
            icon = HqIcons.Chip,
            value = listOfNotNull(firmwareLeft, firmwareRight).joinToString(" · ").ifBlank { "Not reported" },
        )
    }

    SettingsGroup(key = "more-reset", title = "Reset") {
        ConfirmPreferenceRow(
            title = "Reset settings",
            summary = "Restore the headset's default settings",
            icon = HqIcons.Reset,
            confirmTitle = "Reset settings?",
            confirmBody = "Every setting on the headset goes back to its default. Audio keeps playing.",
            confirmLabel = "Reset settings",
            onConfirm = onResetDefault,
        )
        ConfirmPreferenceRow(
            title = "Clear pairing",
            summary = "Forget the devices this headset remembers",
            icon = HqIcons.Link,
            confirmTitle = "Clear pairing?",
            confirmBody = "The headset forgets every paired phone and computer. You will need to pair again.",
            confirmLabel = "Clear pairing",
            onConfirm = onClearPairing,
        )
        ConfirmPreferenceRow(
            title = "Factory reset",
            summary = "Erase everything and restart the headset",
            icon = HqIcons.Trash,
            confirmTitle = "Factory reset?",
            confirmBody = "All settings and pairings are erased. The headset restarts as if it were new.",
            confirmLabel = "Factory reset",
            onConfirm = onFactoryReset,
        )
    }
}

/**
 * Facts about the connected headset: identity, firmware and protocol.
 *
 * These are the headset's own values, so they live on their own page instead of sharing
 * "About" with the app's version and licence information.
 */
fun LazyListScope.SettingsDeviceInfoPage(
    deviceName: String,
    address: String,
    firmwareLeft: String?,
    firmwareRight: String?,
    transport: String?,
) {
    SettingsGroup(key = "deviceinfo-main") {
        ArrowPreference(title = "Name", value = deviceName, icon = HqIcons.Headset)
        ArrowPreference(title = "Address", value = address, icon = HqIcons.Bluetooth)
        if (transport != null) ArrowPreference(title = "Protocol", value = transport, icon = HqIcons.Code)
        ArrowPreference(
            // An over-ear headset answers with one version; only a pair has a left and a right.
            title = if (firmwareRight != null) "Left firmware" else "Firmware",
            value = firmwareLeft ?: "Not reported",
            icon = HqIcons.Chip,
        )
        if (firmwareRight != null) {
            ArrowPreference(title = "Right firmware", value = firmwareRight, icon = HqIcons.Chip)
        }
    }
}

/**
 * About HyperQCY itself: version, licence and the credits.
 *
 * Headset-specific facts stay on [SettingsDeviceInfoPage], so this page reads the same for
 * every device.
 */
fun LazyListScope.SettingsAboutPage(
    uiLanguage: UiLanguage,
    onUiLanguageChange: (UiLanguage) -> Unit,
    onAppearance: () -> Unit,
) {
    SettingsGroup(key = "about-appearance") {
        // Look and feel lives on its own page now; it is app-wide, not device-specific,
        // so About keeps the entry point.
        ArrowPreference(
            title = "Appearance",
            summary = "Theme, colour, layout and motion",
            icon = HqIcons.Palette,
            onClick = onAppearance,
        )
        OverlayDropdownPreference(
            items = LanguageChoices.map { it.second },
            selectedIndex = LanguageChoices.indexOfFirst { it.first == uiLanguage },
            title = "Language",
            icon = HqIcons.Globe,
            onSelectedIndexChange = { index -> LanguageChoices.getOrNull(index)?.first?.let(onUiLanguageChange) },
        )
    }

    SettingsGroup(key = "about-app", title = "HyperQCY") {
        ArrowPreference(title = "App version", value = BuildConfig.VERSION_NAME, icon = HqIcons.Info)
        ArrowPreference(title = "Licence", value = "GPL-3.0-or-later", icon = HqIcons.Code)
    }

    SettingsGroup(key = "about-links", title = "Community") {
        LinkPreference(title = "Maintainer", handle = "mysellysenpai")
        LinkPreference(title = "Help chat", handle = "mysellyschat")
    }

    SettingsGroup(key = "about-credits", title = "Credits") {
        ArrowPreference(title = "Miuix", summary = "HyperOS-style components by yukonga · Apache-2.0")
        ArrowPreference(title = "ZeroUI", summary = "Miuix and Material 3 component kit · Apache-2.0")
        ArrowPreference(title = "OpenQCY Desktop", summary = "Protocol research · MIT")
        ArrowPreference(title = "AutoEq", summary = "Correction curve data by jaakkopasanen · MIT")
    }

    PageItem(key = "about-legal") {
        Note(
            "HyperQCY is an unofficial companion for QCY earbuds and is not " +
                "affiliated with QCY or Xiaomi. Use at your own risk.",
        )
        Note(
            "Firmware updates, stores, accounts and shopping are deliberately " +
                "out of scope.",
            icon = null,
        )
    }
}

/** Language choices, in the order the dropdown shows them. */
private val LanguageChoices = listOf(
    UiLanguage.System to "System",
    UiLanguage.English to "English",
    UiLanguage.Turkish to "Türkçe",
)

/** Opens a Telegram [handle] in the browser, or in Telegram when it is installed. */
@Composable
private fun LinkPreference(title: String, handle: String) {
    val uriHandler = LocalUriHandler.current
    ArrowPreference(
        title = title,
        value = "@$handle",
        icon = HqIcons.Link,
        onClick = { runCatching { uriHandler.openUri("https://t.me/$handle") } },
    )
}
