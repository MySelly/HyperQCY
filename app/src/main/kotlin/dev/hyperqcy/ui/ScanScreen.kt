package dev.hyperqcy.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.bluetooth.DiscoveredDevice
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.Ambience
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HeadsetIllustration
import dev.hyperqcy.designsystem.HeadsetShape
import dev.hyperqcy.designsystem.HqIcon
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.IconButton
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.ambienceTint
import dev.hyperqcy.location.LastSeen
import dev.hyperqcy.ui.pages.LastSeenRow

/**
 * The first screen: one headset, one line about what is happening, and one thing to do.
 *
 * The illustration's sound waves run while the app is looking for or talking to a headset and
 * fade when it is idle. Paired devices come first, nearby QCY advertisements after; the list
 * refreshes as advertisements arrive.
 */
@Composable
fun ScanScreen(
    devices: List<DiscoveredDevice>,
    scanning: Boolean,
    reconnecting: Boolean,
    connecting: Boolean,
    busy: Boolean,
    error: String?,
    permissionsGranted: Boolean,
    onRequestPermissions: () -> Unit,
    onToggleScan: () -> Unit,
    onConnect: (DiscoveredDevice) -> Unit,
    onCancelConnect: () -> Unit,
    onDismissError: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenDemo: () -> Unit,
    onOpenUsbProbe: () -> Unit,
    lastSeen: LastSeen? = null,
    onOpenPlace: (LastSeen) -> Unit = {},
) {
    val bonded = devices.filter { it.isBonded }
    val nearby = devices.filterNot { it.isBonded }
    val active = scanning || reconnecting || connecting
    val ambience = if (active) Ambience.Quiet else Ambience.Neutral

    SettingsPageScaffold(
        title = "HyperQCY",
        subtitle = when {
            scanning -> "Searching for devices…"
            reconnecting -> "Reconnecting to the last headset…"
            connecting -> "Connecting to the headset…"
            devices.isEmpty() -> ""
            else -> "${devices.size} devices"
        },
        actions = {
            IconButton(onClick = onOpenAppearance) {
                HqIcon(HqIcons.Palette, tint = ZeroTheme.colors.content, contentDescription = "Appearance")
            }
        },
        wash = ambienceTint(ambience),
    ) {
        PageItem(key = "hero") {
            HeadsetIllustration(
                shape = HeadsetShape.Headphones,
                ambience = ambience,
                modifier = Modifier.fillMaxWidth().height(if (devices.isEmpty()) 210.dp else 160.dp),
            )
            if (devices.isEmpty()) {
                EmptyMessage(scanning = active, permissionsGranted = permissionsGranted)
            }
            Spacer(Modifier.height(16.dp))
            when {
                !permissionsGranted -> ActionButton(
                    text = "Allow access",
                    icon = HqIcons.Bluetooth,
                    style = ActionStyle.Primary,
                    onClick = onRequestPermissions,
                    modifier = Modifier.fillMaxWidth(),
                )
                connecting -> ActionButton(
                    text = "Cancel connection",
                    icon = HqIcons.Close,
                    onClick = onCancelConnect,
                    modifier = Modifier.fillMaxWidth(),
                )
                else -> ActionButton(
                    text = if (scanning) "Stop searching" else "Search for devices",
                    icon = if (scanning) HqIcons.Close else HqIcons.Search,
                    style = if (scanning) ActionStyle.Quiet else ActionStyle.Primary,
                    enabled = !busy,
                    onClick = onToggleScan,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (connecting && permissionsGranted) {
                Hint("A headset that does not answer can take a minute")
            }
        }

        if (error != null) ErrorNotice(error, onDismissError)

        if (bonded.isNotEmpty()) {
            SettingsGroup(key = "bonded", title = "Paired devices") {
                for (device in bonded) DeviceRow(device, devices, busy, onConnect)
            }
        }
        if (nearby.isNotEmpty()) {
            SettingsGroup(key = "nearby", title = "Available devices") {
                for (device in nearby) DeviceRow(device, devices, busy, onConnect)
            }
        }

        if (lastSeen != null) {
            SettingsGroup(key = "last-seen", title = "Lost headset") {
                LastSeenRow(lastSeen, onOpen = { onOpenPlace(lastSeen) })
            }
        }

        SettingsGroup(key = "tools", title = "Without a headset") {
            ArrowPreference(
                title = "Demo mode",
                summary = "Explore the interface with sample data, no headset needed",
                icon = HqIcons.Spark,
                onClick = onOpenDemo,
            )
            ArrowPreference(
                title = "USB probe",
                summary = "Inspect USB interfaces of a cabled headset",
                icon = HqIcons.Usb,
                onClick = onOpenUsbProbe,
            )
        }
    }
}

/** What to do next while there is nothing to list. */
@Composable
private fun EmptyMessage(scanning: Boolean, permissionsGranted: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = when {
                !permissionsGranted -> "Bluetooth access needed"
                scanning -> "Looking for QCY headsets…"
                else -> "Find your headset"
            },
            style = ZeroTheme.typography.title,
            textAlign = TextAlign.Center,
        )
        Hint(
            when {
                !permissionsGranted -> "HyperQCY needs Bluetooth access to find your headset"
                scanning -> "Nearby headsets appear here as they answer"
                else -> "Take the headset out of its case or switch it on, then search."
            },
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        color = ZeroTheme.colors.contentMuted,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

@Composable
private fun DeviceRow(
    device: DiscoveredDevice,
    devices: List<DiscoveredDevice>,
    busy: Boolean,
    onConnect: (DiscoveredDevice) -> Unit,
) {
    val hasSignal = device.rssi > Int.MIN_VALUE
    ArrowPreference(
        title = device.name?.trim()?.takeIf { it.isNotEmpty() } ?: device.displayName,
        summary = listOfNotNull(
            roleFor(device, devices),
            device.address.takeIf { it.isNotBlank() },
            "RSSI ${device.rssi}".takeIf { hasSignal },
        ).joinToString(" · "),
        icon = HqIcons.Headset,
        enabled = !busy,
        endActions = { if (hasSignal) SignalBars(device.rssi) },
        onClick = { onConnect(device) },
    )
}

/** Four rising bars; the exact figure is in the row's summary. */
@Composable
private fun SignalBars(rssi: Int) {
    val lit = when {
        rssi >= -55 -> 4
        rssi >= -67 -> 3
        rssi >= -80 -> 2
        else -> 1
    }
    Row(
        modifier = Modifier.padding(end = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        repeat(4) { index ->
            val color = if (index < lit) ZeroTheme.colors.accent else ZeroTheme.colors.outline
            Box(
                Modifier
                    .width(3.dp)
                    .height((5 + index * 3).dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/**
 * Names the two identities of one physical headset apart: the vendor companion endpoint carries
 * the control session, while the classic identity carries the audio profile. Headsets with a
 * single identity get no role label.
 */
private fun roleFor(device: DiscoveredDevice, devices: List<DiscoveredDevice>): String? {
    val key = device.baseKey
    if (key.isEmpty()) return null
    val paired = devices.any { it.address != device.address && it.baseKey == key }
    if (!paired) return null
    return if (device.isCompanion) "App control" else "Media audio"
}
