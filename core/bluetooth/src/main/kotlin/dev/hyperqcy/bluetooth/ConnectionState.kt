package dev.hyperqcy.bluetooth

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState
    data class Connected(val address: String) : ConnectionState
    data class Failed(val address: String, val reason: String) : ConnectionState
}

/** Which protocol the connected headset speaks. */
enum class Transport {
    /** Native QCY A001 service. */
    A001,

    /** JieLi RCSP (service A002); see [JieLiLink]. */
    JIELI,
}

data class GattNotification(
    val characteristic: java.util.UUID,
    val data: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        other is GattNotification && characteristic == other.characteristic && data.contentEquals(other.data)

    override fun hashCode(): Int = 31 * characteristic.hashCode() + data.contentHashCode()
}
