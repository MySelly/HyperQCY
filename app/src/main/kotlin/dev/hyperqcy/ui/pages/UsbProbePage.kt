package dev.hyperqcy.ui.pages

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.widget.Toast
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Button
import dev.hyperqcy.designsystem.Card
import dev.hyperqcy.designsystem.SmallTitle
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.diagnostics.buildUsbProbeReport
import dev.hyperqcy.diagnostics.writeUsbProbeReport
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * USB probe: lists the descriptors of every USB device attached to the phone.
 *
 * Plugging an H3 or H3S into the phone with a USB-C cable presents its USB audio DAC
 * (and sometimes HID) interfaces. This screen only reads what the system reports about
 * those devices — interface classes, endpoints and packet sizes — and never writes a
 * byte to them, so it is safe to run with any headset or adapter.
 */
fun LazyListScope.SettingsUsbProbePage() {
    item(key = "usb-probe") {
        UsbProbeContent()
    }
}

@Composable
private fun UsbProbeContent() {
    val context = LocalContext.current
    val usbManager = remember(context) {
        runCatching { context.getSystemService(UsbManager::class.java) }.getOrNull()
    }
    val permissionAction = remember(context) { "${context.packageName}.USB_PERMISSION" }
    val scope = rememberCoroutineScope()
    var generating by remember { mutableStateOf(false) }
    var tick by remember { mutableStateOf(0) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var reportText by remember { mutableStateOf<String?>(null) }
    var reportPath by remember { mutableStateOf<String?>(null) }
    val devices = remember(tick) {
        runCatching {
            usbManager?.deviceList?.values?.sortedBy { it.deviceName }.orEmpty()
        }.getOrElse {
            statusMessage = "Could not read USB devices"
            emptyList()
        }
    }
    val granted = remember(tick, devices) {
        devices.filter { device ->
            runCatching { usbManager?.hasPermission(device) == true }.getOrDefault(false)
        }.map { it.deviceName }.toSet()
    }
    val pendingIntent = remember(context, permissionAction) {
        runCatching {
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(permissionAction).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
        }.getOrNull()
    }

    DisposableEffect(context, permissionAction) {
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(permissionAction)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                tick++
                if (intent?.action == permissionAction) {
                    val device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    val ok = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    statusMessage = when {
                        ok && device != null -> "Access granted for ${device.deviceName}"
                        ok -> "Access granted"
                        else -> "Access request was denied"
                    }
                }
            }
        }
        val registered = runCatching {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        onDispose {
            if (registered) runCatching { context.unregisterReceiver(receiver) }
        }
    }

    Column(modifier = Modifier.padding(bottom = 12.dp)) {
        SmallTitle(text = "USB connectivity")
        Card(insideMargin = PaddingValues(0.dp)) {
            ArrowPreference(
                title = "Plug the headset in with a USB-C cable",
                summary = "This screen only reads USB descriptors; it never sends data. " +
                    "Interfaces such as USB Audio or HID belong to wired audio, not to the " +
                    "Bluetooth control protocol.",
                onClick = null,
                enabled = false,
            )
            if (statusMessage != null) {
                Text(
                    text = statusMessage.orEmpty(),
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }

    Column(modifier = Modifier.padding(bottom = 12.dp)) {
        SmallTitle(text = "Probe report")
        Card(insideMargin = PaddingValues(0.dp)) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                ArrowPreference(
                    title = "USB probe report",
                    summary = "Lists every attached USB device with its configurations, " +
                        "interfaces and endpoints — saved to Download/HyperQCY",
                    onClick = null,
                    enabled = false,
                )
                Button(
                    onClick = {
                        if (generating) return@Button
                        generating = true
                        Toast.makeText(
                            context,
                            "Listening 4 s for HID input — press headset buttons now",
                            Toast.LENGTH_LONG,
                        ).show()
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                val now = Date()
                                val text = buildUsbProbeReport(context, usbManager, now)
                                val file = writeUsbProbeReport(context, text, now)
                                text to file?.displayPath
                            }
                            reportText = result.first
                            reportPath = result.second
                            generating = false
                            Toast.makeText(
                                context,
                                if (result.second != null) {
                                    "USB report saved"
                                } else {
                                    "Could not save USB report"
                                },
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    enabled = !generating,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(text = if (generating) "Generating…" else "Generate report")
                }
                val text = reportText
                if (text != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("HyperQCY USB probe", text),
                                )
                                Toast.makeText(context, "Report copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = "Copy")
                        }
                        Button(
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "HyperQCY USB probe")
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(send, "Share USB probe report"),
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = "Share")
                        }
                    }
                    if (reportPath != null) {
                        ArrowPreference(
                            title = "Saved to",
                            summary = reportPath.orEmpty(),
                            onClick = null,
                            enabled = false,
                        )
                    }
                }
            }
        }
    }

    if (devices.isEmpty()) {
        Column(modifier = Modifier.padding(bottom = 12.dp)) {
            SmallTitle(text = "USB devices")
            Card(insideMargin = PaddingValues(0.dp)) {
                ArrowPreference(
                    title = "No USB devices detected",
                    summary = "Connect the headset or another USB device, then it appears here",
                    onClick = null,
                    enabled = false,
                )
            }
        }
        return
    }

    for (device in devices) {
        Column(modifier = Modifier.padding(bottom = 12.dp)) {
            SmallTitle(text = "USB devices")
            Card(insideMargin = PaddingValues(0.dp)) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    DescriptorRow(
                        label = "Device",
                        value = "${hex4(device.vendorId)}:${hex4(device.productId)} · ${device.deviceName}",
                    )
                    DescriptorRow("Manufacturer", device.safeName("manufacturerName"))
                    DescriptorRow("Product", device.safeName("productName"))
                    DescriptorRow("Serial", device.safeName("serialNumber"))
                    DescriptorRow(
                        "Device class",
                        "${usbClassLabel(device.deviceClass)} (${hex2(device.deviceClass)})",
                    )
                    DescriptorRow("USB version", device.version)
                    DescriptorRow(
                        "Access",
                        if (device.deviceName in granted) "Granted" else "Not granted",
                    )
                    DescriptorRow(
                        "Interfaces",
                        runCatching { device.interfaceCount }.getOrDefault(0).toString(),
                    )
                    if (device.deviceName !in granted) {
                        Button(
                            onClick = {
                                val intent = pendingIntent
                                if (usbManager == null || intent == null) {
                                    statusMessage = "USB access request is unavailable"
                                } else {
                                    val result = runCatching {
                                        usbManager.requestPermission(device, intent)
                                    }
                                    if (result.isFailure) {
                                        statusMessage = "USB access request failed"
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(text = "Request USB access")
                        }
                    }
                    val interfaceCount = runCatching { device.interfaceCount }
                        .getOrDefault(0)
                        .coerceAtLeast(0)
                    repeat(interfaceCount) { interfaceIndex ->
                        val usbInterface = runCatching { device.getInterface(interfaceIndex) }
                            .getOrNull()
                        if (usbInterface != null) {
                            InterfaceSection(usbInterface)
                        } else {
                            DescriptorRow("Interface $interfaceIndex", "Unavailable")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DescriptorRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = ZeroTheme.typography.caption,
            color = ZeroTheme.colors.contentMuted,
        )
        Text(
            text = value,
            style = ZeroTheme.typography.body,
            color = ZeroTheme.colors.content,
        )
    }
}

@Composable
private fun InterfaceSection(usbInterface: UsbInterface) {
    Text(
        text = "Interface ${usbInterface.id} · ${usbClassLabel(usbInterface.interfaceClass)} " +
            "(${hex2(usbInterface.interfaceClass)}/${hex2(usbInterface.interfaceSubclass)}/" +
            "${hex2(usbInterface.interfaceProtocol)})",
        style = ZeroTheme.typography.body,
        color = ZeroTheme.colors.content,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
    )
    val endpointCount = runCatching { usbInterface.endpointCount }
        .getOrDefault(0)
        .coerceAtLeast(0)
    if (endpointCount == 0) {
        Text(
            text = "No endpoints",
            style = ZeroTheme.typography.caption,
            color = ZeroTheme.colors.contentMuted,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
    repeat(endpointCount) { endpointIndex ->
        val endpoint = runCatching { usbInterface.getEndpoint(endpointIndex) }.getOrNull()
        Text(
            text = endpoint?.let(::endpointDescription) ?: "Endpoint unavailable",
            style = ZeroTheme.typography.caption.copy(fontFamily = FontFamily.Monospace),
            color = ZeroTheme.colors.contentMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
        )
    }
    Spacer(modifier = Modifier.height(2.dp))
}

private fun endpointDescription(endpoint: UsbEndpoint): String {
    val direction = when (endpoint.direction) {
        UsbConstants.USB_DIR_IN -> "IN"
        UsbConstants.USB_DIR_OUT -> "OUT"
        else -> "dir ${endpoint.direction}"
    }
    val type = when (endpoint.type) {
        UsbConstants.USB_ENDPOINT_XFER_CONTROL -> "control"
        UsbConstants.USB_ENDPOINT_XFER_ISOC -> "isochronous"
        UsbConstants.USB_ENDPOINT_XFER_BULK -> "bulk"
        UsbConstants.USB_ENDPOINT_XFER_INT -> "interrupt"
        else -> "type ${endpoint.type}"
    }
    return "${hex2(endpoint.address)} · $direction · $type · max packet ${endpoint.maxPacketSize}" +
        (if (endpoint.interval > 0) " · interval ${endpoint.interval}" else "")
}

private fun UsbDevice.safeName(field: String): String =
    runCatching {
        when (field) {
            "manufacturerName" -> manufacturerName
            "productName" -> productName
            else -> serialNumber
        }
    }.getOrNull() ?: "—"

private fun hex2(value: Int): String = "%02X".format(value and 0xFF)
private fun hex4(value: Int): String = "%04X".format(value and 0xFFFF)

private fun usbClassLabel(usbClass: Int): String = when (usbClass) {
    0x00 -> "Defined at interface"
    0x01 -> "Audio"
    0x02 -> "Communications"
    0x03 -> "HID"
    0x05 -> "Physical"
    0x06 -> "Image"
    0x07 -> "Printer"
    0x08 -> "Mass storage"
    0x09 -> "Hub"
    0x0A -> "CDC data"
    0x0B -> "Smart card"
    0x0D -> "Content security"
    0x0E -> "Video"
    0x0F -> "Personal healthcare"
    0x10 -> "Audio/Video"
    0x11 -> "Billboard"
    0x12 -> "USB Type-C bridge"
    0xDC -> "Diagnostic"
    0xE0 -> "Wireless controller"
    0xEF -> "Miscellaneous"
    0xFE -> "Application specific"
    0xFF -> "Vendor specific"
    else -> "Class ${hex2(usbClass)}"
}
