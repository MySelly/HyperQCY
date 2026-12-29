package dev.hyperqcy.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.hyperqcy.R
import dev.hyperqcy.bluetooth.DiscoveredDevice
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Card
import dev.hyperqcy.designsystem.PageScaffold
import dev.hyperqcy.designsystem.SmallTitle
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.designsystem.IconButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Settings

/**
 * The paired-device picker, laid out like the MIUI Bluetooth device list:
 * a collapsible title, a scan switch, then bonded devices first and nearby QCY
 * advertisements after. There is no search field: HyperOS keeps the device list
 * short enough to scan by eye, and the list refreshes as advertisements arrive.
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
) {
    val bonded = devices.filter { it.isBonded }
    val nearby = devices.filterNot { it.isBonded }

    PageScaffold(
        title = "Bluetooth",
        subtitle = when {
            scanning -> "Searching for devices…"
            reconnecting -> "Reconnecting to the last headset…"
            connecting -> "Connecting to the headset…"
            else -> "${devices.size} devices"
        },
        actions = {
            IconButton(onClick = onOpenAppearance) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Settings.toImageVector(),
                    contentDescription = "Appearance",
                )
            }
        },
        bottomInset = 24.dp,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding(),
            ),
        ) {
            if (!permissionsGranted) {
                item(key = "permissions") {
                    SmallTitle(text = "Permissions")
                }
                item(key = "permissions-card") {
                    Card(insideMargin = PaddingValues(0.dp)) {
                        ArrowPreference(
                            title = "Allow nearby devices",
                            summary = "HyperQCY needs Bluetooth access to find your headset",
                            onClick = onRequestPermissions,
                        )
                    }
                }
            }

            if (connecting) {
                item(key = "connecting-title") {
                    SmallTitle(text = "Connection")
                }
                item(key = "connecting-card") {
                    Card(insideMargin = PaddingValues(0.dp)) {
                        ArrowPreference(
                            title = "Cancel connection",
                            summary = "A headset that does not answer can take a minute",
                            onClick = onCancelConnect,
                        )
                    }
                }
            }

            item(key = "demo-title") {
                SmallTitle(text = "Preview")
            }
            item(key = "demo-card") {
                Card(insideMargin = PaddingValues(0.dp)) {
                    ArrowPreference(
                        title = "Demo mode",
                        summary = "Explore the interface with sample data, no headset needed",
                        onClick = onOpenDemo,
                    )
                }
            }

            item(key = "usb-title") {
                SmallTitle(text = "Diagnostics")
            }
            item(key = "usb-card") {
                Card(insideMargin = PaddingValues(0.dp)) {
                    ArrowPreference(
                        title = "USB probe",
                        summary = "Inspect USB interfaces of a cabled headset",
                        onClick = onOpenUsbProbe,
                    )
                }
            }

            item(key = "scan-title") {
                SmallTitle(text = "Scan")
            }
            item(key = "scan-card") {
                Card(insideMargin = PaddingValues(0.dp)) {
                    SwitchPreference(
                        title = "Search for devices",
                        checked = scanning,
                        onCheckedChange = { onToggleScan() },
                        enabled = !busy,
                    )
                }
            }

            if (error != null) {
                item(key = "error-title") {
                    SmallTitle(text = "Status")
                }
                item(key = "error-card") {
                    Card(insideMargin = PaddingValues(0.dp)) {
                        ArrowPreference(
                            title = error,
                            summary = "Tap to dismiss",
                            onClick = onDismissError,
                        )
                    }
                }
            }

            if (bonded.isNotEmpty()) {
                item(key = "bonded-title") {
                    SmallTitle(text = "Paired devices")
                }
                items(bonded, key = { "bonded-${it.address}" }) { device ->
                    DeviceRow(
                        device = device,
                        devices = devices,
                        busy = busy,
                        onConnect = onConnect,
                    )
                }
            }

            if (nearby.isNotEmpty()) {
                item(key = "nearby-title") {
                    SmallTitle(text = "Available devices")
                }
                items(nearby, key = { "nearby-${it.address}" }) { device ->
                    DeviceRow(
                        device = device,
                        devices = devices,
                        busy = busy,
                        onConnect = onConnect,
                    )
                }
            }

            if (devices.isEmpty() && permissionsGranted) {
                item(key = "empty") {
                    SmallTitle(
                        text = if (scanning) {
                            "Looking for QCY headsets…"
                        } else {
                            "Turn on scan to find your headset"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(
    device: DiscoveredDevice,
    devices: List<DiscoveredDevice>,
    busy: Boolean,
    onConnect: (DiscoveredDevice) -> Unit,
) {
    val role = roleFor(device, devices)
    val title = device.name?.trim()?.takeIf { it.isNotEmpty() } ?: device.displayName
    Card(insideMargin = PaddingValues(0.dp)) {
        ArrowPreference(
            title = title,
            summary = listOfNotNull(
                role,
                device.address.takeIf { it.isNotBlank() },
                "RSSI ${device.rssi}".takeIf { device.rssi > Int.MIN_VALUE },
            ).joinToString(" · "),
            startAction = {
                Icon(
                    painter = painterResource(R.drawable.ic_stat_headset),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            },
            enabled = !busy,
            onClick = { onConnect(device) },
        )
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