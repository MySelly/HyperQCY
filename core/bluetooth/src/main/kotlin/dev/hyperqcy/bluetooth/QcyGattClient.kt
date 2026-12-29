package dev.hyperqcy.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Minimal coroutine wrapper around [BluetoothGatt].
 *
 * Callers must hold `BLUETOOTH_CONNECT` (and `BLUETOOTH_SCAN` while scanning); the class
 * deliberately does not model the permission flow. All operations are serialised because
 * Android's GATT stack only reliably handles one outstanding request per connection.
 */
@SuppressLint("MissingPermission")
class QcyGattClient(private val context: Context) : GattLink {

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _notifications = MutableSharedFlow<GattNotification>(
        extraBufferCapacity = 64,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    override val notifications: SharedFlow<GattNotification> = _notifications.asSharedFlow()

    /** Services discovered on the connected device; empty until [connect] finishes. */
    private val _services = MutableStateFlow<Set<UUID>>(emptySet())
    val services: StateFlow<Set<UUID>> = _services.asStateFlow()

    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val ops = Mutex()

    /**
     * Guards [gatt], the pending awaits, [generation] and the state changes that go with them.
     * GATT callbacks arrive on binder threads while [close] is called from the UI, so they must
     * not see a half-updated connection.
     */
    private val lock = Any()

    /**
     * Identifies the current [connect] call. [close] and a newer [connect] advance it, which is
     * how a running connect notices that it must stop instead of trying its next fallback.
     */
    private var generation = 0

    /** True while [connect] works through its attempts; single failures stay internal then. */
    private var connecting = false

    @Volatile
    private var gatt: BluetoothGatt? = null

    @Volatile
    private var maxWriteSize = DEFAULT_MTU - 3

    private var connectAwait: CompletableDeferred<Unit>? = null
    private var discoverAwait: CompletableDeferred<Unit>? = null
    private var mtuAwait: CompletableDeferred<Int>? = null
    private var readAwait: CompletableDeferred<ByteArray>? = null
    private var writeAwait: CompletableDeferred<Unit>? = null
    private var descriptorAwait: CompletableDeferred<Unit>? = null

    val isConnected: Boolean
        get() = _state.value is ConnectionState.Connected

    /**
     * Connects, negotiates a larger MTU (best effort) and discovers services.
     *
     * A refused or unanswered attempt moves on to the next way of opening the link. Calling
     * [close] (or [connect] again) meanwhile ends this call with a [CancellationException].
     */
    override suspend fun connect(address: String) {
        close()
        val adapter = adapter ?: throw IllegalStateException("Bluetooth is not available")
        val device = adapter.getRemoteDevice(address)
        val attempts = listOf<(BluetoothDevice) -> BluetoothGatt?>(
            { target ->
                target.connectGatt(
                    context,
                    false,
                    callback,
                    BluetoothDevice.TRANSPORT_LE,
                    BluetoothDevice.PHY_LE_1M_MASK or BluetoothDevice.PHY_LE_2M_MASK,
                )
            },
            // Some Android Bluetooth stacks fail the PHY-selecting overload when a
            // classic audio profile is already active. Retry with the regular LE API.
            { target -> target.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) },
            // Last resort: let the controller finish the LE link while the paired audio
            // connection remains active, instead of asking the user to disconnect it.
            { target -> target.connectGatt(context, true, callback, BluetoothDevice.TRANSPORT_LE) },
        )

        val attempt = synchronized(lock) {
            connecting = true
            _state.value = ConnectionState.Connecting
            ++generation
        }
        var lastError: Exception? = null
        try {
            attempts.forEachIndexed { index, openGatt ->
                val timeout = if (index == attempts.lastIndex) AUTO_CONNECT_TIMEOUT_MS else CONNECT_TIMEOUT_MS
                try {
                    openLink(attempt, device, openGatt, timeout)
                    synchronized(lock) {
                        ensureCurrent(attempt)
                        // The link can drop between the last answer and this point.
                        if (gatt == null) error("connection closed")
                        connecting = false
                        _state.value = ConnectionState.Connected(address)
                    }
                    return
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    synchronized(lock) {
                        ensureCurrent(attempt)
                        release(e)
                    }
                }
            }
        } catch (e: CancellationException) {
            // Only tidy up after ourselves: a newer connect may already own the link.
            synchronized(lock) { if (generation == attempt) close() }
            throw e
        }

        val error = lastError ?: IllegalStateException("connection failed")
        synchronized(lock) {
            ensureCurrent(attempt)
            connecting = false
            _state.value =
                ConnectionState.Failed(address, error.message ?: error::class.simpleName ?: "connect failed")
        }
        throw error
    }

    private suspend fun openLink(
        attempt: Int,
        device: BluetoothDevice,
        openGatt: (BluetoothDevice) -> BluetoothGatt?,
        timeoutMs: Long,
    ) {
        val connected = CompletableDeferred<Unit>()
        // Opened under the lock: the first callback may arrive before connectGatt() returns,
        // and it must find [gatt] assigned or it would be dropped as belonging to an old link.
        synchronized(lock) {
            ensureCurrent(attempt)
            connectAwait = connected
            gatt = openGatt(device) ?: error("connectGatt rejected")
        }
        try {
            connected.awaitAnswer("connecting", timeoutMs)
        } finally {
            synchronized(lock) { if (connectAwait === connected) connectAwait = null }
        }
        try {
            maxWriteSize = requestMtu(MTU) - 3
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Best effort: the default MTU still carries the short control frames.
        }
        discoverServices()
    }

    /** Must be called with [lock] held. */
    private fun ensureCurrent(attempt: Int) {
        if (generation != attempt) throw CancellationException("connection attempt superseded")
    }

    /** True when the connected device exposes [service]. */
    fun hasService(service: UUID): Boolean = service in _services.value

    /**
     * True when [service] also carries [characteristic].
     *
     * Some QCY firmwares advertise a service UUID from the other protocol but do not
     * implement its characteristics; checking the characteristic avoids picking a
     * transport that would fail on the first read.
     */
    override fun hasCharacteristic(service: UUID, characteristic: UUID): Boolean =
        gatt?.getService(service)?.getCharacteristic(characteristic) != null

    override suspend fun read(service: UUID, characteristic: UUID): ByteArray = ops.withLock {
        val awaited = CompletableDeferred<ByteArray>()
        val gatt = begin { readAwait = awaited }
        try {
            val target = resolve(gatt, service, characteristic)
            if (!gatt.readCharacteristic(target)) error("readCharacteristic rejected")
            awaited.awaitAnswer("reading $characteristic", OP_TIMEOUT_MS)
        } finally {
            synchronized(lock) { if (readAwait === awaited) readAwait = null }
        }
    }

    override suspend fun write(service: UUID, characteristic: UUID, data: ByteArray) = ops.withLock {
        val gatt = gatt ?: error("not connected")
        val target = resolve(gatt, service, characteristic)
        require(data.size <= maxWriteSize) { "payload of ${data.size} bytes exceeds MTU budget $maxWriteSize" }

        // Several QCY control characteristics (notably the H3/A002 `00000001`) only
        // advertise write-without-response. Asking for a response there is rejected by
        // the stack, so pick the type the characteristic actually supports.
        val noResponse =
            target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0 &&
                target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE == 0
        val writeType = if (noResponse) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }

        if (noResponse) {
            val status = gatt.writeCharacteristic(target, data, writeType)
            if (status != BluetoothStatusCodes.SUCCESS) error("writeCharacteristic rejected: $status")
            // Give the controller time to drain the packet before the next GATT call;
            // the Android stack otherwise answers the following request with status 133.
            delay(NO_RESPONSE_SETTLE_MS)
            return@withLock
        }

        val awaited = CompletableDeferred<Unit>()
        begin { writeAwait = awaited }
        try {
            val status = gatt.writeCharacteristic(target, data, writeType)
            if (status != BluetoothStatusCodes.SUCCESS) error("writeCharacteristic rejected: $status")
            awaited.awaitAnswer("writing $characteristic", OP_TIMEOUT_MS)
        } finally {
            synchronized(lock) { if (writeAwait === awaited) writeAwait = null }
        }
    }

    override suspend fun enableNotifications(service: UUID, characteristic: UUID) = ops.withLock {
        val gatt = gatt ?: error("not connected")
        val target = resolve(gatt, service, characteristic)

        if (!gatt.setCharacteristicNotification(target, true)) {
            error("could not enable notifications on $characteristic")
        }
        val descriptor = target.getDescriptor(CCCD) ?: return@withLock
        val awaited = CompletableDeferred<Unit>()
        begin { descriptorAwait = awaited }
        try {
            val status = gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            if (status != BluetoothStatusCodes.SUCCESS) error("writeDescriptor rejected: $status")
            awaited.awaitAnswer("enabling notifications on $characteristic", OP_TIMEOUT_MS)
        } finally {
            synchronized(lock) { if (descriptorAwait === awaited) descriptorAwait = null }
        }
    }

    override fun close(): Unit = synchronized(lock) {
        generation++
        connecting = false
        release(IllegalStateException("connection closed"))
        if (_state.value !is ConnectionState.Failed) {
            _state.value = ConnectionState.Disconnected
        }
    }

    /**
     * Drops the current link and fails everything waiting on it with [cause], leaving [state]
     * and a running [connect] alone. Must be called with [lock] held.
     */
    private fun release(cause: Exception) {
        connectAwait?.completeExceptionally(cause)
        discoverAwait?.completeExceptionally(cause)
        mtuAwait?.completeExceptionally(cause)
        readAwait?.completeExceptionally(cause)
        writeAwait?.completeExceptionally(cause)
        descriptorAwait?.completeExceptionally(cause)
        connectAwait = null
        discoverAwait = null
        mtuAwait = null
        readAwait = null
        writeAwait = null
        descriptorAwait = null

        gatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        gatt = null
        _services.value = emptySet()
        maxWriteSize = DEFAULT_MTU - 3
    }

    /** Registers an await for the live link, so that [release] cannot miss it. */
    private inline fun begin(register: () -> Unit): BluetoothGatt = synchronized(lock) {
        val current = gatt ?: error("not connected")
        register()
        current
    }

    private suspend fun <T : Any> CompletableDeferred<T>.awaitAnswer(operation: String, timeoutMs: Long): T =
        withTimeoutOrNull(timeoutMs) { await() } ?: throw GattTimeoutException(operation, timeoutMs)

    private fun resolve(
        gatt: BluetoothGatt,
        service: UUID,
        characteristic: UUID,
    ): BluetoothGattCharacteristic =
        gatt.getService(service)?.getCharacteristic(characteristic)
            ?: error("characteristic $characteristic not found in service $service")

    private suspend fun requestMtu(mtu: Int): Int {
        val awaited = CompletableDeferred<Int>()
        val gatt = begin { mtuAwait = awaited }
        try {
            if (!gatt.requestMtu(mtu)) return DEFAULT_MTU
            return awaited.awaitAnswer("negotiating the MTU", OP_TIMEOUT_MS)
        } finally {
            synchronized(lock) { if (mtuAwait === awaited) mtuAwait = null }
        }
    }

    private suspend fun discoverServices() {
        val awaited = CompletableDeferred<Unit>()
        val gatt = begin { discoverAwait = awaited }
        try {
            if (!gatt.discoverServices()) error("discoverServices rejected")
            awaited.awaitAnswer("service discovery", DISCOVERY_TIMEOUT_MS)
        } finally {
            synchronized(lock) { if (discoverAwait === awaited) discoverAwait = null }
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            synchronized(lock) {
                val success = status == BluetoothGatt.GATT_SUCCESS
                when {
                    this@QcyGattClient.gatt !== gatt -> runCatching { gatt.close() }

                    success && newState == BluetoothProfile.STATE_CONNECTED -> connectAwait?.complete(Unit)

                    // connect() is waiting on this link and decides itself what a loss means.
                    connecting -> release(IllegalStateException("GATT error $status (state $newState)"))

                    success && newState == BluetoothProfile.STATE_DISCONNECTED -> close()

                    else -> {
                        close()
                        _state.value = ConnectionState.Failed(
                            address = gatt.device.address,
                            reason = "GATT error $status",
                        )
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (this@QcyGattClient.gatt !== gatt) return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                _services.value = gatt.services.map { it.uuid }.toSet()
                discoverAwait?.complete(Unit)
            } else {
                discoverAwait?.completeExceptionally(IllegalStateException("service discovery failed: $status"))
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (this@QcyGattClient.gatt !== gatt) return
            mtuAwait?.complete(mtu)
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            if (this@QcyGattClient.gatt !== gatt) return
            val awaited = readAwait ?: return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                awaited.complete(value.copyOf())
            } else {
                awaited.completeExceptionally(IllegalStateException("read ${characteristic.uuid} failed: $status"))
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (this@QcyGattClient.gatt !== gatt) return
            val awaited = writeAwait ?: return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                awaited.complete(Unit)
            } else {
                awaited.completeExceptionally(IllegalStateException("write ${characteristic.uuid} failed: $status"))
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (this@QcyGattClient.gatt !== gatt) return
            val awaited = descriptorAwait ?: return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                awaited.complete(Unit)
            } else {
                awaited.completeExceptionally(IllegalStateException("descriptor write failed: $status"))
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            if (this@QcyGattClient.gatt !== gatt) return
            _notifications.tryEmit(GattNotification(characteristic.uuid, value.copyOf()))
        }
    }

    private companion object {
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val MTU = 247
        const val DEFAULT_MTU = 23
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val AUTO_CONNECT_TIMEOUT_MS = 20_000L
        const val DISCOVERY_TIMEOUT_MS = 15_000L
        const val OP_TIMEOUT_MS = 5_000L

        /** Pause after a write-without-response so the next GATT call does not collide. */
        const val NO_RESPONSE_SETTLE_MS = 20L
    }
}
