package dev.hyperqcy.protocol

import java.util.UUID

/**
 * GATT identifiers used by QCY headsets that speak the in-house "A001" protocol.
 *
 * Values are identical to the ones the official app hard-codes in `QCYHeadsetClient`.
 */
object QcyUuids {
    val SERVICE: UUID = UUID.fromString("0000a001-0000-1000-8000-00805f9b34fb")

    /** Read-only firmware/version blob. */
    val VERSION: UUID = UUID.fromString("00000007-0000-1000-8000-00805f9b34fb")

    /** Unframed 3-byte battery notifications. */
    val BATTERY: UUID = UUID.fromString("00000008-0000-1000-8000-00805f9b34fb")

    /** Unframed EQ payloads (set preset / report current preset). */
    val EQ: UUID = UUID.fromString("0000000B-0000-1000-8000-00805f9b34fb")

    /** Unframed button-function pairs (button id, function id) — the "v2" transport. */
    val BUTTON: UUID = UUID.fromString("0000000D-0000-1000-8000-00805f9b34fb")

    /**
     * Aggregate read/notify char of the legacy ("v1") button-function transport: the
     * first two bytes are the plain on/off settings, not the per-key functions.
     */
    val FUNCTION_V1: UUID = UUID.fromString("0000000F-0000-1000-8000-00805f9b34fb")

    /**
     * Legacy per-key write characteristics, index 0 = event id 1. `EarphoneKey` in the
     * official app maps `00000001..0000000A` to event ids 1..10 (CL1, CR1, CL2, CR2,
     * CL3, CR3, CL4, CR4, CL-long, CR-long).
     */
    val KEY_FUNCTION_V1: List<UUID> = (1..10).map { id ->
        UUID.fromString("0000000${id.toString(16).uppercase()}-0000-1000-8000-00805f9b34fb")
    }

    /** Characteristic for a v1 key event id (1..10), or null outside that range. */
    fun keyFunctionV1(eventId: Int): UUID? = KEY_FUNCTION_V1.getOrNull(eventId - 1)

    /** Framed commands are written here. */
    val COMMAND_WRITE: UUID = UUID.fromString("00001001-0000-1000-8000-00805f9b34fb")

    /** Framed command responses and state pushes. */
    val COMMAND_NOTIFY: UUID = UUID.fromString("00001002-0000-1000-8000-00805f9b34fb")

    /**
     * JieLi devices (e.g. QCY T13 ANC) expose a different service: their settings travel
     * inside JieLi RCSP packets on top of this GATT service. See [RcspFrame].
     */
    val JIELI_SERVICE: UUID = UUID.fromString("0000a002-0000-1000-8000-00805f9b34fb")
    val JIELI_WRITE: UUID = UUID.fromString("00000001-0000-1000-8000-00805f9b34fb")
    val JIELI_NOTIFY: UUID = UUID.fromString("00000002-0000-1000-8000-00805f9b34fb")
}
