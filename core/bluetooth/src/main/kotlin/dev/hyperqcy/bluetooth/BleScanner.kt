package dev.hyperqcy.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import dev.hyperqcy.protocol.QcyAdvertisement
import dev.hyperqcy.protocol.QcyFamily
import dev.hyperqcy.protocol.QcyUuids
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

data class DiscoveredDevice(
    val address: String,
    val name: String?,
    val rssi: Int,
    val serviceUuids: List<UUID>,
    val manufacturerData: Map<Int, ByteArray>,
    val lastSeenMillis: Long,
    val isBonded: Boolean = false,
) {
    /** QCY broadcast, when the advertisement carries one. */
    val advertisement: QcyAdvertisement? = QcyAdvertisement.parse(manufacturerData)

    /** Chipset family deduced from the broadcast; null when unknown. */
    val family: QcyFamily? = advertisement?.family

    /**
     * Whether this is the vendor's companion (control) advertisement, e.g. `H3 app`.
     * Those endpoints accept BLE connections; the classic audio identity often refuses
     * GATT entirely (status 147 on the H3).
     */
    val isCompanion: Boolean
        get() = name?.trim()?.endsWith("app", ignoreCase = true) == true

    /**
     * Name to show in the UI. QCY headsets often advertise a secondary "… app" identity
     * next to their real classic name, so that suffix is dropped here.
     */
    val displayName: String
        get() = name
            ?.trim()
            ?.replace(Regex("(?i)\\s+app$"), "")
            ?.takeIf { it.isNotEmpty() }
            ?: "QCY headset"

    /**
     * Key that identifies the same physical headset across its audio and companion
     * advertisements: lower-case letters/digits with the vendor prefix and the `app`
     * suffix removed (`QCY H3` and `H3 app` both become `h3`).
     */
    val baseKey: String
        get() = BleScanner.baseKeyOf(name)

    /**
     * Protocol that will likely be used once this device is connected. Service discovery
     * after connecting is authoritative; this is only for the scan list.
     */
    val transport: Transport
        get() = if (serviceUuids.contains(QcyUuids.JIELI_SERVICE) || family == QcyFamily.JIELI) {
            Transport.JIELI
        } else {
            Transport.A001
        }
}

/**
 * Emits every advertisement whose name looks like a QCY product. Devices that expose the
 * A001 service are always included, even if their advertised name does not mention QCY
 * (some rebrands).
 *
 * Callers must hold `BLUETOOTH_SCAN` with `neverForLocation`; results never leave the app.
 */
@SuppressLint("MissingPermission")
class BleScanner(private val context: Context) {

    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter

    /** Bonded QCY devices remain selectable even when their BLE control identity is idle. */
    fun bondedQcyDevices(): List<DiscoveredDevice> = runCatching {
        adapter?.bondedDevices.orEmpty()
            .filter { device -> isSupportedQcyName(device.name) }
            .map { device ->
                DiscoveredDevice(
                    address = device.address,
                    name = device.name,
                    rssi = Int.MIN_VALUE,
                    serviceUuids = emptyList(),
                    manufacturerData = emptyMap(),
                    lastSeenMillis = System.currentTimeMillis(),
                    isBonded = true,
                )
            }
    }.getOrDefault(emptyList())

    fun scan(filter: (DiscoveredDevice) -> Boolean = ::looksLikeQcy): Flow<DiscoveredDevice> = callbackFlow {
        val scanner = requireNotNull(adapter?.bluetoothLeScanner) { "Bluetooth LE scanning is unavailable" }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord
                val device = DiscoveredDevice(
                    address = result.device.address,
                    name = record?.deviceName ?: result.device.name,
                    rssi = result.rssi,
                    serviceUuids = record?.serviceUuids?.map { it.uuid }.orEmpty(),
                    manufacturerData = buildMap {
                        record?.manufacturerSpecificData?.let { data ->
                            for (i in 0 until data.size()) {
                                put(data.keyAt(i), data.valueAt(i) ?: ByteArray(0))
                            }
                        }
                    },
                    lastSeenMillis = result.timestampNanos / 1_000_000L,
                )
                if (filter(device)) {
                    trySendBlocking(device)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException("BLE scan failed with code $errorCode"))
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanner.startScan(null, settings, callback)
        awaitClose { runCatching { scanner.stopScan(callback) } }
    }

    /**
     * Finds the advertised companion endpoint (`… app`) for the headset named [name].
     *
     * Some headsets expose their control service only on a second BLE identity while the
     * classic/audio identity refuses GATT. The match is purely by derived name, because
     * advertisements on the companion may not carry the vendor data block.
     */
    suspend fun findCompanion(
        name: String?,
        excludeAddress: String,
        timeoutMs: Long = COMPANION_TIMEOUT_MS,
    ): DiscoveredDevice? {
        val key = baseKeyOf(name)
        if (key.isEmpty()) return null

        // Do not filter by the QCY signature here: the companion identity (e.g. `H3 app`)
        // often advertises neither the vendor name nor the vendor service data.
        return withTimeoutOrNull(timeoutMs) {
            scan { true }.firstOrNull { candidate ->
                candidate.address != excludeAddress &&
                    candidate.isCompanion &&
                    candidate.baseKey == key
            }
        }
    }

    companion object {
        private const val COMPANION_TIMEOUT_MS = 8_000L

        private fun isSupportedQcyName(name: String?): Boolean {
            val normalized = name.orEmpty().lowercase().filter(Char::isLetterOrDigit)
            return normalized.contains("qcy") ||
                normalized.startsWith("h3") ||
                normalized.startsWith("t13")
        }

        /** Normalised identity shared by a headset's audio and companion names. */
        fun baseKeyOf(name: String?): String = (name ?: "")
            .lowercase()
            .filter(Char::isLetterOrDigit)
            .removePrefix("qcy")
            .removeSuffix("app")

        fun looksLikeQcy(device: DiscoveredDevice): Boolean =
            device.name?.contains("QCY", ignoreCase = true) == true ||
                device.serviceUuids.contains(QcyUuids.SERVICE) ||
                device.serviceUuids.contains(QcyUuids.JIELI_SERVICE) ||
                device.advertisement != null
    }
}
