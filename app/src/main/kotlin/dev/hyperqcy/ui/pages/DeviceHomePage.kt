package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.BatteryCell
import dev.hyperqcy.designsystem.BatterySummary
import dev.hyperqcy.protocol.BatteryStatus
import dev.hyperqcy.protocol.FirmwareVersion
import dev.hyperqcy.ui.SettingsDestination
import dev.hyperqcy.ui.SettingsGroup
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Button
import dev.hyperqcy.designsystem.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Device home: battery hero card at the top, then the grouped sub-page entries
 * MIUI Bluetooth settings uses.
 *
 * Navigation rows appear only when the headset has reported at least one feature
 * in that group; identity rows (more, about) and the disconnect / forget footer
 * are always available.
 */
fun LazyListScope.deviceHomeContent(
    deviceName: String,
    address: String,
    battery: BatteryStatus?,
    firmware: FirmwareVersion?,
    transportLabel: String?,
    noiseSummary: String?,
    soundSummary: String?,
    touchSummary: String?,
    headActionsSummary: String?,
    wearSummary: String?,
    inEarSummary: String?,
    gameSummary: String?,
    sleepSummary: String?,
    qualitySummary: String?,
    pairedPhonesSummary: String?,
    powerSummary: String?,
    ledSummary: String?,
    alarmsSummary: String?,
    advancedSummary: String?,
    automationSummary: String?,
    onOpen: (SettingsDestination) -> Unit,
    onDisconnect: () -> Unit,
    onForget: () -> Unit,
) {
    item(key = "hero") {
        BatterySummary(
            deviceName = deviceName,
            subtitle = listOfNotNull(
                transportLabel,
                firmware?.leftString,
            ).joinToString(" · ").ifBlank { null },
            cells = batteryCells(battery),
        )
    }

    val featureRows = listOfNotNull(
        Triple(SettingsDestination.NOISE, "Noise cancellation", noiseSummary),
        Triple(SettingsDestination.SOUND, "Sound", soundSummary),
        Triple(SettingsDestination.TOUCH, "Touch controls", touchSummary),
        Triple(SettingsDestination.HEAD_ACTIONS, "Head controls", headActionsSummary),
        Triple(SettingsDestination.WEAR, "Wear detection", wearSummary),
        Triple(SettingsDestination.IN_EAR, "In-ear detection", inEarSummary),
        Triple(SettingsDestination.GAME, "Game mode", gameSummary),
        Triple(SettingsDestination.SLEEP, "Sleep mode", sleepSummary),
        Triple(SettingsDestination.QUALITY, "Sound quality", qualitySummary),
        Triple(SettingsDestination.PAIRED, "Paired phones", pairedPhonesSummary),
        Triple(SettingsDestination.POWER, "Power", powerSummary),
        Triple(SettingsDestination.LED, "LED & case", ledSummary),
        Triple(SettingsDestination.ALARMS, "Alarms", alarmsSummary),
    ).filter { it.third != null }

    if (featureRows.isNotEmpty()) {
        SettingsGroup(key = "home-features") {
            for ((destination, title, summary) in featureRows) {
                ArrowPreference(
                    title = title,
                    summary = summary,
                    onClick = { onOpen(destination) },
                )
            }
        }
    }

    if (advancedSummary != null) {
        SettingsGroup(key = "home-advanced") {
            ArrowPreference(
                title = "Advanced",
                summary = advancedSummary,
                onClick = { onOpen(SettingsDestination.ADVANCED) },
            )
        }
    }

    // Phone-side automation needs nothing from the headset, so this row is always offered.
    SettingsGroup(key = "home-phone-features", title = "Phone features") {
        ArrowPreference(
            title = "Automation & alerts",
            summary = automationSummary ?: "Sleep timer, noise schedule, alerts, profile",
            onClick = { onOpen(SettingsDestination.AUTOMATION) },
        )
    }

    SettingsGroup(key = "home-app", title = "This app") {
        ArrowPreference(
            title = "Appearance",
            summary = "Theme, colour, layout and motion",
            onClick = { onOpen(SettingsDestination.APPEARANCE) },
        )
    }

    SettingsGroup(key = "home-device", title = "Device") {
        ArrowPreference(
            title = "Device info",
            summary = listOfNotNull(
                address.takeIf { it.isNotBlank() },
                firmware?.leftString,
                firmware?.rightString,
                transportLabel,
            ).joinToString(" · ").ifBlank { "Address and firmware" },
            onClick = { onOpen(SettingsDestination.DEVICE_INFO) },
        )
        ArrowPreference(
            title = "More settings",
            summary = "Name, clock, reset",
            onClick = { onOpen(SettingsDestination.MORE) },
        )
        ArrowPreference(
            title = "Firmware probe",
            summary = "Ask the headset which commands it answers",
            onClick = { onOpen(SettingsDestination.FIRMWARE) },
        )
        ArrowPreference(
            title = "USB probe",
            summary = "Inspect USB interfaces of a cabled headset",
            onClick = { onOpen(SettingsDestination.USB_PROBE) },
        )
        ArrowPreference(
            title = "About",
            summary = "Version, licence, credits",
            onClick = { onOpen(SettingsDestination.ABOUT) },
        )
    }

    item(key = "home-footer") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onDisconnect,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "Disconnect", style = MiuixTheme.textStyles.button)
            }
            Button(
                onClick = onForget,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "Forget device", style = MiuixTheme.textStyles.button)
            }
        }
    }
}

@Composable
private fun batteryCells(battery: BatteryStatus?): List<BatteryCell> {
    if (battery == null) return emptyList()
    return if (battery.isAggregate) {
        listOf(
            BatteryCell(
                label = "Battery",
                percent = battery.leftPercent,
                charging = battery.leftCharging,
            ),
        )
    } else {
        buildList {
            add(BatteryCell("Left", battery.leftPercent, battery.leftCharging))
            add(BatteryCell("Right", battery.rightPercent, battery.rightCharging))
            // Devices without a charging case (or whose case does not report) send 0, which
            // is not a real level; omitting the cell beats showing a permanent 0 %.
            if (battery.hasCase) {
                add(BatteryCell("Case", battery.casePercent, battery.caseCharging))
            }
        }
    }
}