package dev.hyperqcy.protocol

import java.util.UUID

/**
 * Legacy ("v1") per-key button-function transport.
 *
 * Older A001 firmware does not expose the unframed pair characteristic
 * [QcyUuids.BUTTON] (`0000000D`). Instead every gesture has its own write
 * characteristic `00000001..0000000A`, and the current function is read back as a
 * single byte from that same characteristic. This mirrors
 * `QCYConnectManager.readKeyFunction` in the official app, which prefers
 * `UUID_KEY_FUNCTION_V2` and otherwise reads the v1 characteristics one by one.
 *
 * Event ids (APK `EarphoneKey.getEventIDFromUUIDV1`):
 * 1 = left single, 2 = right single, 3 = left double, 4 = right double,
 * 5 = left triple, 6 = right triple, 7 = left key 4, 8 = right key 4,
 * 9 = left long, 10 = right long.
 */
object KeyFunctionV1 {

    /** Every event id the APK maps to a v1 characteristic, in wire order. */
    val eventIds: List<Int> = (1..10).toList()

    /** The write/read characteristic for [eventId], or null if the APK has no mapping. */
    fun characteristic(eventId: Int): UUID? = QcyUuids.keyFunctionV1(eventId)

    /** The event id a v1 characteristic belongs to, or null for anything else. */
    fun eventId(characteristic: UUID): Int? {
        val index = QcyUuids.KEY_FUNCTION_V1.indexOf(characteristic)
        return if (index >= 0) index + 1 else null
    }

    /** Body written to the per-key characteristic: the function id, one byte. */
    fun encode(action: Int): ByteArray {
        require(action in 0..0xFF) { "action out of range: $action" }
        return byteArrayOf(action.toByte())
    }

    /** Decodes a per-key read: the APK takes `bArr[0] & 255`, ignoring any tail. */
    fun decode(data: ByteArray): Int? {
        val first = data.firstOrNull() ?: return null
        return first.toInt() and 0xFF
    }

    /** Pairs from a [TouchSettings] that this transport can write, in ascending order. */
    fun writablePairs(settings: TouchSettings): List<Pair<Int, Int>> =
        settings.actions.toSortedMap().filterKeys { characteristic(it) != null }.map { it.key to it.value }
}
