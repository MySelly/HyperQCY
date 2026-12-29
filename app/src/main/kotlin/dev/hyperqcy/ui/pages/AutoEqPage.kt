package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.AutoEqStatus
import dev.hyperqcy.autoEqLimitDbFor
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.protocol.autoeq.AutoEqProfile
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

/**
 * AutoEQ: fit a measured correction curve onto the equaliser the headset reports.
 *
 * The profiles are AutoEq's published parametric curves for QCY models. The app evaluates
 * the biquad chain at the headset's own band frequencies, so the same profile works on both
 * the ten-band SDK equaliser and a parametric EQ with different band spacing.
 */
fun LazyListScope.SettingsAutoEqPage(
    deviceName: String?,
    profiles: List<AutoEqProfile>,
    status: AutoEqStatus?,
    savedProfileName: String?,
    onApply: (AutoEqProfile) -> Unit,
    onClearSaved: () -> Unit,
) {
    if (profiles.isEmpty()) {
        PageItem(key = "autoeq-empty") {
            Note("No profiles available. This build was compiled without AutoEq data.")
        }
        return
    }

    when (status) {
        is AutoEqStatus.Applied -> SettingsGroup(key = "autoeq-status") {
            ArrowPreference(
                title = "Applied to the headset",
                summary = status.profileName + " · " + status.bandCount + " bands" +
                    if (status.classic) {
                        " · graphic equaliser, scaled to ±" + autoEqLimitDbFor(deviceName) + " dB"
                    } else {
                        ""
                    },
                icon = HqIcons.Check,
            )
        }

        is AutoEqStatus.Unavailable -> PageItem(key = "autoeq-status") {
            Note(
                "This headset does not report an equaliser, so no AutoEQ profile can be applied.",
                icon = HqIcons.Warning,
            )
        }

        null -> Unit
    }

    // The remembered device names its model, so a matching profile is preselected. ANC
    // variants win when both exist: the measured ANC-on curve is the one AutoEq publishes
    // for listening with noise cancellation active.
    SettingsGroup(key = "autoeq-profile", title = "Profile") {
        val suggested = remember(deviceName, profiles) {
            suggestedAutoEqIndex(deviceName, profiles)
        }
        var selected by remember(deviceName) { mutableStateOf(suggested) }
        val active = profiles.getOrNull(selected) ?: profiles.first()
        OverlayDropdownPreference(
            items = profiles.map { it.name },
            selectedIndex = profiles.indexOf(active).coerceAtLeast(0),
            title = "Correction profile",
            icon = HqIcons.Headset,
            onSelectedIndexChange = { index ->
                if (index in profiles.indices) selected = index
            },
        )
        ArrowPreference(title = "Measured by", value = active.source)
        ArrowPreference(
            title = "Curve",
            value = "${active.filters.size} filters · %+.1f dB preamp".format(active.preampDb),
        )
        ActionButton(
            text = "Apply to headset",
            onClick = { onApply(active) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }

    SettingsGroup(key = "autoeq-saved") {
        ArrowPreference(
            title = "Saved for this headset",
            summary = "A saved profile is applied again automatically after every reconnect",
            value = savedProfileName ?: "Not set",
            icon = HqIcons.Link,
        )
        if (savedProfileName != null) {
            ArrowPreference(
                title = "Remove saved profile",
                icon = HqIcons.Trash,
                titleColor = ZeroTheme.colors.danger,
                onClick = onClearSaved,
            )
        }
    }

    PageItem(key = "autoeq-about") {
        Note(
            "AutoEq computes correction curves from published headphone measurements. HyperQCY " +
                "samples the selected curve at the bands this headset reports and writes it to " +
                "the headset's own equaliser, replacing the current one.",
        )
        Note(
            "Data: AutoEq by jaakkopasanen · MIT · measurements by Regan Cipher, DHRME, Filk " +
                "and Harpo",
            icon = null,
        )
    }
}

/**
 * Index of the profile that matches the connected model, preferring its ANC-on variant.
 * Falls back to the first profile when nothing matches.
 */
internal fun suggestedAutoEqIndex(deviceName: String?, profiles: List<AutoEqProfile>): Int {
    if (profiles.isEmpty()) return 0
    val key = autoEqModelKey(deviceName)
    if (key.isEmpty()) return 0
    val matches = profiles.indices.filter { profiles[it].modelKey == key }
    if (matches.isEmpty()) return 0
    return matches.firstOrNull { profiles[it].name.contains("(ANC on)", ignoreCase = true) }
        ?: matches.first()
}

/** `QCY H3 app` → `h3`; the same normalisation [AutoEqProfile.modelKey] applies to profiles. */
internal fun autoEqModelKey(deviceName: String?): String = deviceName
    .orEmpty()
    .lowercase()
    .replace(Regex("[^a-z0-9]+"), " ")
    .trim()
    .removePrefix("qcy ")
    .removeSuffix(" app")
    .trim()
