package dev.hyperqcy.bluetooth

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID
import java.util.concurrent.TimeoutException

/**
 * The GATT operations a headset session needs.
 *
 * [QcyGattClient] is the real implementation; the interface exists so the connect, companion
 * and reconnect flow in [QcySession] can be tested without a Bluetooth stack.
 */
interface GattLink {
    val state: StateFlow<ConnectionState>
    val notifications: SharedFlow<GattNotification>

    /** Connects and discovers services; throws when every attempt failed. */
    suspend fun connect(address: String)

    /** Drops the link and ends a [connect] that is still running. */
    fun close()

    fun hasCharacteristic(service: UUID, characteristic: UUID): Boolean

    suspend fun read(service: UUID, characteristic: UUID): ByteArray

    suspend fun write(service: UUID, characteristic: UUID, data: ByteArray)

    suspend fun enableNotifications(service: UUID, characteristic: UUID)
}

/** Locates the companion (`… app`) endpoint of a headset, or null when it is not advertising. */
fun interface CompanionFinder {
    suspend fun find(name: String?, excludeAddress: String): DiscoveredDevice?
}

/**
 * The headset did not answer in time.
 *
 * Deliberately not a coroutine `TimeoutCancellationException`: that one is a
 * `CancellationException`, so callers that rethrow cancellation would take a silent headset
 * for a cancelled job and skip their retries and their error message.
 */
class GattTimeoutException(operation: String, timeoutMs: Long) :
    TimeoutException("$operation timed out after $timeoutMs ms")
