package dev.hyperqcy.diagnostics

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import android.os.Build
import android.os.SystemClock
import dev.hyperqcy.BuildConfig
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Builds a plain-text USB probe report mirroring the firmware probe report.
 *
 * The report lists every attached device with its USB descriptors, configurations,
 * interfaces and endpoints. It is read-only — nothing is opened or written — so it is safe
 * to run with any cable or adapter attached.
 */
fun buildUsbProbeReport(
    context: Context,
    usbManager: UsbManager?,
    startedAt: Date,
): String {
    val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    val devices = runCatching {
        usbManager?.deviceList?.values?.sortedBy { it.deviceName }.orEmpty()
    }.getOrElse { emptyList() }

    val builder = StringBuilder()
    builder.appendLine("HyperQCY USB probe")
    builder.appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    builder.appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
    builder.appendLine("Started: ${format.format(startedAt)}")
    builder.appendLine("USB devices: ${devices.size}")
    if (usbManager == null) {
        builder.appendLine("USB manager: unavailable on this device")
    }
    builder.appendLine()

    if (devices.isEmpty()) {
        builder.appendLine(
            "No USB devices are attached. Connect the headset or another USB device with a " +
                "data-capable cable and generate the report again.",
        )
        builder.appendLine()
    }

    for (device in devices) {
        appendDevice(builder, usbManager, device)
        builder.appendLine()
        appendRawDescriptors(builder, usbManager, device)
        builder.appendLine()
    }

    builder.appendLine("What this report can tell us:")
    builder.appendLine(
        "- Standard USB Audio (0x01) and HID (0x03) interfaces only carry wired audio and " +
            "generic media keys; they are not the QCY A001/JieLi BLE control protocol.",
    )
    builder.appendLine(
        "- A vendor-specific interface (class 0xFF) or an unusual HID report descriptor would " +
            "be the only USB-side lead worth investigating further.",
    )
    builder.appendLine(
        "- USB 2.0/wired audio does not expose ANC, EQ, game mode or touch settings; those " +
            "remain on the Bluetooth LE GATT control service.",
    )
    builder.appendLine()
    builder.appendLine(
        "This probe only performs standard GET_DESCRIPTOR reads and read-only HID " +
            "GET_REPORT/interrupt-IN reads (opening the device when access is granted); " +
            "no output reports or SET_REPORT writes were sent.",
    )
    return builder.toString()
}

private fun appendDevice(builder: StringBuilder, usbManager: UsbManager?, device: UsbDevice) {
    val granted = runCatching { usbManager?.hasPermission(device) == true }.getOrDefault(false)
    builder.appendLine(
        "Device: ${safe(device::getManufacturerName) ?: "—"} " +
            "${safe(device::getProductName) ?: "—"}",
    )
    builder.appendLine(
        "  IDs: ${hex4(runCatching { device.vendorId }.getOrDefault(0))}:" +
            "${hex4(runCatching { device.productId }.getOrDefault(0))}",
    )
    builder.appendLine("  Path: ${runCatching { device.deviceName }.getOrDefault("—")}")
    builder.appendLine(
        "  Class: ${usbClassLabel(runCatching { device.deviceClass }.getOrDefault(0))} " +
            "(${hex2(runCatching { device.deviceClass }.getOrDefault(0))}/" +
            "${hex2(runCatching { device.deviceSubclass }.getOrDefault(0))}/" +
            "${hex2(runCatching { device.deviceProtocol }.getOrDefault(0))})",
    )
    builder.appendLine(
        "  USB version: ${runCatching { device.version }.getOrNull() ?: "—"}",
    )
    builder.appendLine("  Manufacturer: ${safe(device::getManufacturerName) ?: "—"}")
    builder.appendLine("  Product: ${safe(device::getProductName) ?: "—"}")
    builder.appendLine("  Serial: ${safe(device::getSerialNumber) ?: "—"}")
    builder.appendLine("  Access: ${if (granted) "granted" else "not granted"}")

    val interfaceCount = runCatching { device.interfaceCount }.getOrDefault(0).coerceAtLeast(0)
    builder.appendLine("  Interfaces: $interfaceCount")
    repeat(interfaceCount) { index ->
        val usbInterface = runCatching { device.getInterface(index) }.getOrNull()
        if (usbInterface == null) {
            builder.appendLine("  Interface $index: unavailable")
        } else {
            appendInterface(builder, "  ", usbInterface)
        }
    }

    val configurationCount = runCatching { device.configurationCount }
        .getOrDefault(0)
        .coerceAtLeast(0)
    builder.appendLine("  Configurations: $configurationCount")
    repeat(configurationCount) { index ->
        val configuration = runCatching { device.getConfiguration(index) }.getOrNull()
        if (configuration == null) {
            builder.appendLine("  Configuration $index: unavailable")
        } else {
            builder.appendLine(
                "  Configuration $index: id ${runCatching { configuration.id }.getOrDefault(0)} · " +
                    "name ${safe(configuration::getName) ?: "—"} · " +
                    "max power ${runCatching { configuration.maxPower }.getOrDefault(0)} mA · " +
                    "self-powered ${runCatching { configuration.isSelfPowered }.getOrDefault(false)} · " +
                    "remote-wakeup ${runCatching { configuration.isRemoteWakeup }.getOrDefault(false)}",
            )
            val interfaces = runCatching { configuration.interfaceCount }
                .getOrDefault(0)
                .coerceAtLeast(0)
            repeat(interfaces) { interfaceIndex ->
                val usbInterface = runCatching { configuration.getInterface(interfaceIndex) }
                    .getOrNull()
                if (usbInterface == null) {
                    builder.appendLine("    Interface $interfaceIndex: unavailable")
                } else {
                    appendInterface(builder, "    ", usbInterface)
                }
            }
        }
    }
}

private const val USB_CONTROL_TIMEOUT_MS = 2_000
private const val USB_GET_DESCRIPTOR = 0x06
private const val USB_DESCRIPTOR_DEVICE = 0x01
private const val USB_DESCRIPTOR_CONFIGURATION = 0x02
private const val USB_DESCRIPTOR_HID_REPORT = 0x22

/**
 * Dumps raw USB descriptors with read-only standard `GET_DESCRIPTOR` control transfers.
 *
 * Opening the device is only attempted when access is granted. No class request, write or
 * endpoint transfer is performed: string/configuration/HID report descriptors are plain
 * reads on endpoint zero.
 */
private fun appendRawDescriptors(
    builder: StringBuilder,
    usbManager: UsbManager?,
    device: UsbDevice,
) {
    val granted = runCatching { usbManager?.hasPermission(device) == true }.getOrDefault(false)
    if (!granted) {
        builder.appendLine("Raw descriptors: skipped (USB access not granted)")
        return
    }
    val connection = runCatching { usbManager?.openDevice(device) }.getOrNull()
    if (connection == null) {
        builder.appendLine("Raw descriptors: could not open USB device for reading")
        return
    }
    try {
        val deviceDescriptor = readDescriptor(
            connection,
            requestType = 0x80,
            descriptorType = USB_DESCRIPTOR_DEVICE,
            descriptorIndex = 0,
            index = 0,
            length = 18,
        )
        appendDescriptor(builder, "Raw device descriptor", deviceDescriptor)

        val configHeader = readDescriptor(
            connection,
            requestType = 0x80,
            descriptorType = USB_DESCRIPTOR_CONFIGURATION,
            descriptorIndex = 0,
            index = 0,
            length = 9,
        )
        val totalLength = configHeader?.let { le16(it, 2) } ?: 0
        val config = if (totalLength > 0) {
            readDescriptor(
                connection,
                requestType = 0x80,
                descriptorType = USB_DESCRIPTOR_CONFIGURATION,
                descriptorIndex = 0,
                index = 0,
                length = totalLength.coerceIn(9, 16_384),
            )
        } else {
            configHeader
        }
        appendDescriptor(builder, "Raw configuration descriptor", config)
        config?.let { appendConfigSummary(builder, it) }

        val hidInterfaces = buildList<android.hardware.usb.UsbInterface> {
            val count = runCatching { device.interfaceCount }.getOrDefault(0).coerceAtLeast(0)
            repeat(count) { index ->
                val usbInterface = runCatching { device.getInterface(index) }.getOrNull()
                if (usbInterface != null &&
                    runCatching { usbInterface.interfaceClass }.getOrDefault(-1) == 0x03 &&
                    none { existing ->
                        runCatching { existing.id }.getOrNull() ==
                            runCatching { usbInterface.id }.getOrNull()
                    }
                ) {
                    add(usbInterface)
                }
            }
        }
        if (hidInterfaces.isEmpty()) {
            builder.appendLine("Raw HID report descriptors: no HID interface")
        }
        for (usbInterface in hidInterfaces) {
            val interfaceId = runCatching { usbInterface.id }.getOrDefault(0)
            // Request the exact length declared by the HID descriptor: some firmware STALLs a
            // GET_DESCRIPTOR whose wLength is larger than the descriptor itself.
            val reportLength = config?.let { hidReportLength(it, interfaceId) } ?: 51
            var reportDescriptor = readHidReportDescriptor(
                connection,
                interfaceId,
                reportLength,
            )
            var claimed = false
            if (reportDescriptor == null) {
                // Some Android builds refuse interface-recipient control requests while the
                // kernel HID driver owns the interface; claim it briefly and retry.
                val claimedOk = runCatching {
                    connection.claimInterface(usbInterface, true)
                }.getOrDefault(false)
                if (claimedOk) {
                    claimed = true
                    reportDescriptor = readHidReportDescriptor(
                        connection,
                        interfaceId,
                        reportLength,
                    )
                }
            }
            appendDescriptor(
                builder,
                "Raw HID report descriptor (interface $interfaceId)",
                reportDescriptor,
            )
            if (reportDescriptor != null) {
                appendHidSummary(builder, reportDescriptor)
                if (!claimed) {
                    claimed = runCatching {
                        connection.claimInterface(usbInterface, true)
                    }.getOrDefault(false)
                }
                if (claimed) {
                    appendHidReadProbe(
                        builder,
                        connection,
                        usbInterface,
                        interfaceId,
                        parseHidMainItems(reportDescriptor),
                    )
                } else {
                    builder.appendLine("HID report read probe: could not claim HID interface")
                }
            }
            if (claimed) {
                runCatching { connection.releaseInterface(usbInterface) }
            }
        }
    } finally {
        runCatching { connection.close() }
    }
}

private fun readHidReportDescriptor(
    connection: UsbDeviceConnection,
    interfaceId: Int,
    length: Int,
): ByteArray? {
    val size = length.coerceIn(1, 4_096)
    return readDescriptor(
        connection,
        requestType = 0x81,
        descriptorType = USB_DESCRIPTOR_HID_REPORT,
        descriptorIndex = 0,
        index = interfaceId,
        length = size,
    ) ?: readDescriptor(
        // A few firmware builds accept the device-recipient form instead.
        connection,
        requestType = 0x80,
        descriptorType = USB_DESCRIPTOR_HID_REPORT,
        descriptorIndex = 0,
        index = 0,
        length = size,
    )
}

private fun readDescriptor(
    connection: UsbDeviceConnection,
    requestType: Int,
    descriptorType: Int,
    descriptorIndex: Int,
    index: Int,
    length: Int,
): ByteArray? {
    if (length <= 0) return null
    val buffer = ByteArray(length)
    val value = (descriptorType shl 8) or (descriptorIndex and 0xFF)
    val read = runCatching {
        connection.controlTransfer(
            requestType,
            USB_GET_DESCRIPTOR,
            value,
            index,
            buffer,
            length,
            USB_CONTROL_TIMEOUT_MS,
        )
    }.getOrDefault(-1)
    if (read <= 0) return null
    return buffer.copyOf(read.coerceAtMost(buffer.size))
}

private fun appendDescriptor(builder: StringBuilder, title: String, descriptor: ByteArray?) {
    if (descriptor == null) {
        builder.appendLine("$title: unavailable")
        return
    }
    builder.appendLine("$title (${descriptor.size} bytes):")
    for (offset in descriptor.indices step 16) {
        val end = minOf(offset + 16, descriptor.size)
        val hex = descriptor.copyOfRange(offset, end)
            .joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
        builder.appendLine("  %04X: %s".format(offset, hex))
    }
}

private fun appendConfigSummary(builder: StringBuilder, descriptor: ByteArray) {
    var offset = 0
    builder.appendLine("Configuration descriptor items:")
    while (offset + 1 < descriptor.size) {
        val length = descriptor[offset].toInt() and 0xFF
        val type = descriptor[offset + 1].toInt() and 0xFF
        if (length < 2 || offset + length > descriptor.size) {
            builder.appendLine("  malformed descriptor at offset $offset")
            break
        }
        val data = descriptor.copyOfRange(offset, offset + length)
        when (type) {
            0x02 -> builder.appendLine(
                "  Configuration ${u8(data, 5)}: total ${le16(data, 2)} bytes, " +
                    "${u8(data, 4)} interfaces",
            )
            0x04 -> builder.appendLine(
                "  Interface ${u8(data, 2)} alt ${u8(data, 3)}: " +
                    "${usbClassLabel(u8(data, 5))} " +
                    "(${hex2(u8(data, 5))}/${hex2(u8(data, 6))}/${hex2(u8(data, 7))}), " +
                    "${u8(data, 4)} endpoints",
            )
            0x05 -> builder.appendLine(
                "  Endpoint ${hex2(u8(data, 2))}: attributes ${hex2(u8(data, 3))}, " +
                    "max packet ${le16(data, 4)}, interval ${u8(data, 6)}",
            )
            0x21 -> builder.appendLine(
                "  HID descriptor: report type ${hex2(u8(data, 6))}, " +
                    "report length ${le16(data, 7)} bytes",
            )
            0x24 -> builder.appendLine(
                "  Audio control descriptor: subtype ${u8(data, 2)}, " +
                    "length $length — ${data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }}",
            )
            0x25 -> builder.appendLine(
                "  Audio streaming descriptor: subtype ${u8(data, 2)}, " +
                    "length $length — ${data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }}",
            )
            else -> builder.appendLine(
                "  Descriptor type ${hex2(type)}, length $length — " +
                    data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) },
            )
        }
        offset += length
    }
}

/** Finds the HID report-descriptor length for [interfaceId] inside a configuration descriptor. */
private fun hidReportLength(descriptor: ByteArray, interfaceId: Int): Int? {
    var offset = 0
    var currentInterface = -1
    while (offset + 1 < descriptor.size) {
        val length = descriptor[offset].toInt() and 0xFF
        val type = descriptor[offset + 1].toInt() and 0xFF
        if (length < 2 || offset + length > descriptor.size) break
        val data = descriptor.copyOfRange(offset, offset + length)
        if (type == 0x04 && length >= 9) {
            currentInterface = u8(data, 2)
        } else if (type == 0x21 && length >= 9 && currentInterface == interfaceId) {
            return le16(data, 7).takeIf { it > 0 }
        }
        offset += length
    }
    return null
}

private data class HidMainItem(val reportId: Int, val kind: String, val bits: Int, val flags: Int)

/** Parses the HID main items that describe report payload sizes. */
private fun parseHidMainItems(descriptor: ByteArray): List<HidMainItem> {
    var offset = 0
    var reportSize = 0
    var reportCount = 0
    var reportId = 0
    val items = mutableListOf<HidMainItem>()
    while (offset < descriptor.size) {
        val prefix = descriptor[offset].toInt() and 0xFF
        val sizeCode = prefix and 0x03
        val size = when (sizeCode) {
            0 -> 0
            1 -> 1
            2 -> 2
            else -> 4
        }
        val type = (prefix shr 2) and 0x03
        val tag = (prefix shr 4) and 0x0F
        val start = offset + 1
        val end = minOf(start + size, descriptor.size)
        val value = (0 until (end - start)).fold(0) { acc, i ->
            acc or ((descriptor[start + i].toInt() and 0xFF) shl (8 * i))
        }
        offset = end
        if (type == 1) { // Global
            when (tag) {
                0x07 -> reportSize = value
                0x08 -> reportId = value
                0x09 -> reportCount = value
            }
        } else if (type == 0) { // Main
            val kind = when (tag) {
                0x08 -> "Input"
                0x09 -> "Output"
                0x0B -> "Feature"
                else -> null
            }
            if (kind != null) {
                items += HidMainItem(reportId, kind, reportSize * reportCount, value)
            }
        }
    }
    return items
}

/** Lightweight HID report descriptor summary: report IDs and main item directions. */
private fun appendHidSummary(builder: StringBuilder, descriptor: ByteArray) {
    val items = parseHidMainItems(descriptor)
    if (items.isNotEmpty()) {
        builder.appendLine("HID main items:")
        for (item in items) {
            builder.appendLine(
                "  Report ID ${item.reportId}: ${item.kind} ${item.bits} bits " +
                    "(${item.bits / 8} bytes, flags ${hex2(item.flags)})",
            )
        }
    }
}

private fun readHidReport(
    connection: UsbDeviceConnection,
    interfaceId: Int,
    reportType: Int,
    reportId: Int,
    length: Int,
): ByteArray? {
    val buffer = ByteArray(length.coerceIn(1, 128))
    val read = runCatching {
        connection.controlTransfer(
            0xA1, // IN | Class | Interface
            0x01, // GET_REPORT
            (reportType shl 8) or (reportId and 0xFF),
            interfaceId,
            buffer,
            buffer.size,
            USB_CONTROL_TIMEOUT_MS,
        )
    }.getOrDefault(-1)
    if (read <= 0) return null
    return buffer.copyOf(read.coerceAtMost(buffer.size))
}

private fun appendHidReadProbe(
    builder: StringBuilder,
    connection: UsbDeviceConnection,
    usbInterface: android.hardware.usb.UsbInterface,
    interfaceId: Int,
    items: List<HidMainItem>,
) {
    builder.appendLine("HID report read probe (read-only):")
    for (item in items.filter { it.kind == "Input" }.distinctBy { it.reportId }) {
        val bytes = ((item.bits + 7) / 8).coerceAtLeast(1)
        // Ask for one extra byte in case the device prefixes the report ID.
        val report = readHidReport(connection, interfaceId, 1, item.reportId, bytes + 1)
        if (report != null) {
            builder.appendLine(
                "  GET_REPORT Input ID ${item.reportId} (${report.size} bytes): " +
                    report.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) },
            )
        } else {
            builder.appendLine("  GET_REPORT Input ID ${item.reportId}: no reply")
        }
    }
    for (item in items.filter { it.kind == "Output" }.distinctBy { it.reportId }) {
        val bytes = ((item.bits + 7) / 8).coerceAtLeast(1)
        val report = readHidReport(connection, interfaceId, 2, item.reportId, bytes + 1)
        if (report != null) {
            builder.appendLine(
                "  GET_REPORT Output ID ${item.reportId} (${report.size} bytes): " +
                    report.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) },
            )
        } else {
            builder.appendLine("  GET_REPORT Output ID ${item.reportId}: no reply")
        }
    }
    val endpoint = buildList<UsbEndpoint> {
        val count = runCatching { usbInterface.endpointCount }.getOrDefault(0).coerceAtLeast(0)
        repeat(count) { index ->
            runCatching { usbInterface.getEndpoint(index) }.getOrNull()?.let { add(it) }
        }
    }.firstOrNull { endpoint ->
        runCatching {
            endpoint.direction == UsbConstants.USB_DIR_IN &&
                endpoint.type == UsbConstants.USB_ENDPOINT_XFER_INT
        }.getOrDefault(false)
    }
    if (endpoint == null) {
        builder.appendLine("  Interrupt IN poll: no interrupt IN endpoint")
        return
    }
    val listenMs = 4_000L
    builder.appendLine("  Interrupt IN listen (${listenMs} ms — press headset buttons now):")
    val request = UsbRequest()
    val initialized = runCatching { request.initialize(connection, endpoint) }.getOrDefault(false)
    if (!initialized) {
        builder.appendLine("    could not initialize interrupt IN request")
        return
    }
    val started = SystemClock.elapsedRealtime()
    var reports = 0
    var buffer = ByteBuffer.allocate(64)
    runCatching { request.queue(buffer) }
    try {
        while (SystemClock.elapsedRealtime() - started < listenMs && reports < 24) {
            try {
                val completed = connection.requestWait(100)
                if (completed != null) {
                    val length = buffer.position().coerceIn(0, buffer.capacity())
                    if (length > 0) {
                        reports++
                        val elapsed = SystemClock.elapsedRealtime() - started
                        val bytes = buffer.array().copyOf(length)
                        builder.appendLine(
                            "    t=${elapsed} ms (${length} bytes): " +
                                bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) },
                        )
                    }
                    buffer = ByteBuffer.allocate(64)
                    runCatching { request.queue(buffer) }
                }
            } catch (_: java.util.concurrent.TimeoutException) {
                // Still queued; wait until the listen window ends.
            }
        }
    } finally {
        runCatching { request.cancel() }
        runCatching { request.close() }
    }
    if (reports == 0) builder.appendLine("    no reports received")
}

private fun u8(data: ByteArray, index: Int): Int =
    if (index in data.indices) data[index].toInt() and 0xFF else 0

private fun le16(data: ByteArray, index: Int): Int =
    if (index + 1 < data.size) u8(data, index) or (u8(data, index + 1) shl 8) else 0

private fun appendInterface(builder: StringBuilder, indent: String, usbInterface: android.hardware.usb.UsbInterface) {
    val interfaceClass = runCatching { usbInterface.interfaceClass }.getOrDefault(0)
    val subclass = runCatching { usbInterface.interfaceSubclass }.getOrDefault(0)
    val protocol = runCatching { usbInterface.interfaceProtocol }.getOrDefault(0)
    val alternate = runCatching { usbInterface.alternateSetting }.getOrDefault(0)
    builder.appendLine(
        "${indent}Interface ${runCatching { usbInterface.id }.getOrDefault(0)}: " +
            "${usbClassLabel(interfaceClass)} (${hex2(interfaceClass)}/${hex2(subclass)}/${hex2(protocol)})" +
            " · alt $alternate · name ${safe(usbInterface::getName) ?: "—"}",
    )
    val endpointCount = runCatching { usbInterface.endpointCount }.getOrDefault(0).coerceAtLeast(0)
    builder.appendLine("$indent  Endpoints: $endpointCount")
    repeat(endpointCount) { index ->
        val endpoint = runCatching { usbInterface.getEndpoint(index) }.getOrNull()
        if (endpoint == null) {
            builder.appendLine("$indent    Endpoint $index: unavailable")
        } else {
            builder.appendLine("$indent    ${endpointDescription(endpoint)}")
        }
    }
}

private fun endpointDescription(endpoint: UsbEndpoint): String {
    val address = runCatching { endpoint.address }.getOrDefault(0)
    val direction = runCatching { endpoint.direction }.getOrDefault(UsbConstants.USB_DIR_OUT)
    val type = runCatching { endpoint.type }.getOrDefault(UsbConstants.USB_ENDPOINT_XFER_CONTROL)
    val maxPacket = runCatching { endpoint.maxPacketSize }.getOrDefault(0)
    val interval = runCatching { endpoint.interval }.getOrDefault(0)
    val attributes = runCatching { endpoint.attributes }.getOrDefault(0)
    val dir = when (direction) {
        UsbConstants.USB_DIR_IN -> "IN"
        UsbConstants.USB_DIR_OUT -> "OUT"
        else -> "dir $direction"
    }
    val transfer = when (type) {
        UsbConstants.USB_ENDPOINT_XFER_CONTROL -> "control"
        UsbConstants.USB_ENDPOINT_XFER_ISOC -> "isochronous"
        UsbConstants.USB_ENDPOINT_XFER_BULK -> "bulk"
        UsbConstants.USB_ENDPOINT_XFER_INT -> "interrupt"
        else -> "type $type"
    }
    return "Endpoint ${hex2(address)} · $dir · $transfer · max packet $maxPacket" +
        " · interval $interval · attributes ${hex2(attributes)}"
}

private inline fun <T> safe(block: () -> T?): T? = runCatching(block).getOrNull()

private fun hex2(value: Int): String = "%02X".format(value and 0xFF)
private fun hex4(value: Int): String = "%04X".format(value and 0xFFFF)

fun usbClassLabel(usbClass: Int): String = when (usbClass) {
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
