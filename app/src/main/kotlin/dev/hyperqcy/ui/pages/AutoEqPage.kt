package dev.hyperqcy.ui.pages

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.hyperqcy.AutoEqStatus
import dev.hyperqcy.autoEqLimitDbFor
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.protocol.autoeq.AutoEqProfile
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
    SettingsGroup(key = "autoeq-about", title = "AutoEQ") {
        ArrowPreference(
            title = "How it works",
            summary = "AutoEq computes correction curves from published headphone " +
                "measurements. HyperQCY samples the selected curve at the bands this headset " +
                "reports and writes it to the headset's own equaliser.",
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "Data",
            summary = "AutoEq by jaakkopasanen · MIT · measurements by Regan Cipher, DHRME, " +
                "Filk and Harpo",
            onClick = null,
            enabled = false,
        )
    }

    if (profiles.isEmpty()) {
        SettingsGroup(key = "autoeq-empty") {
            ArrowPreference(
                title = "No profiles available",
                summary = "This build was compiled without AutoEq data.",
                onClick = null,
                enabled = false,
            )
        }
        return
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
            summary = active.name,
            onSelectedIndexChange = { index ->
                profiles.getOrNull(index)?.let { selected = profiles.indexOf(it) }
            },
        )
        ArrowPreference(
            title = "Measured by",
            summary = active.source,
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "Curve",
            summary = "${active.filters.size} filters · %+.1f dB preamp".format(active.preampDb),
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "Apply to headset",
            summary = "Writes this curve to the headset equaliser, replacing the current one",
            onClick = { onApply(active) },
        )
        ArrowPreference(
            title = "Saved for this headset",
            summary = savedProfileName ?: "Not set",
            onClick = null,
            enabled = false,
        )
        if (savedProfileName != null) {
            ArrowPreference(
                title = "Remove saved profile",
                summary = "A saved profile is applied again automatically after every " +
                    "reconnect; removing it also stops that",
                onClick = onClearSaved,
            )
        }
    }

    when (status) {
        is AutoEqStatus.Applied -> SettingsGroup(key = "autoeq-status", title = "Status") {
            ArrowPreference(
                title = "Applied to the headset",
                summary = status.profileName + " · " + status.bandCount + " bands" +
                    if (status.classic) {
                        " · graphic equaliser, scaled to ±" + autoEqLimitDbFor(deviceName) + " dB"
                    } else {
                        ""
                    },
                onClick = null,
                enabled = false,
            )
        }

        is AutoEqStatus.Unavailable -> SettingsGroup(key = "autoeq-status", title = "Status") {
            ArrowPreference(
                title = "No equaliser reported",
                summary = "This headset does not report an equaliser, so no AutoEQ profile " +
                    "can be applied.",
                onClick = null,
                enabled = false,
            )
        }

        null -> Unit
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
