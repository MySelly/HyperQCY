package dev.hyperqcy.protocol

/**
 * JieLi RCSP framing, as used by QCY headphones built on JieLi silicon (for example the
 * T13 ANC). Those devices do not expose the A001 service; instead they expose service
 * `A002` with a write characteristic (`00000001`) and a notify characteristic (`00000002`).
 *
 * Every packet looks like:
 *
 * ```
 * FE DC BA <flags> <opCode> <lenHi> <lenLo> <payload...> EF
 * ```
 *
 * `flags` bit 7 marks a command (otherwise a response) and bit 6 requests an answer.
 * Command payloads start with a sequence byte, responses start with a status byte and the
 * sequence byte. Data transferred through [OPCODE_CUSTOM] is the same QCY command body
 * used by the A001 stack, just without the `FF <len>` prefix.
 */
data class RcspPacket(
    val isCommand: Boolean,
    val wantsResponse: Boolean,
    val opCode: Int,
    val status: Int,
    val sequence: Int,
    val payload: ByteArray,
)

object RcspFrame {

    const val OPCODE_GET_SYS_INFO = 7
    const val OPCODE_SET_SYS_INFO = 8
    const val OPCODE_SET_ADV_INFO = 192
    const val OPCODE_GET_ADV_INFO = 193

    /** QCY's own command/control opcode (`FF`). */
    const val OPCODE_CUSTOM = 255

    /** Status/battery report opcode (`C1`); H3 firmware answers its handshake here. */
    const val OPCODE_STATUS = 193 // 0xC1

    private const val PREFIX_0 = 0xFE
    private const val PREFIX_1 = 0xDC
    private const val PREFIX_2 = 0xBA
    private const val END = 0xEF
    private const val HEADER_SIZE = 7
    private const val OVERHEAD = HEADER_SIZE + 1

    /** All packets found in [buffer], plus how many bytes were consumed. */
    class Result(val packets: List<RcspPacket>, val consumed: Int)

    fun custom(sequence: Int, body: ByteArray, wantsResponse: Boolean = true): RcspPacket =
        command(sequence, OPCODE_CUSTOM, body, wantsResponse)

    /** Builds a command with an arbitrary opcode (e.g. the H3 status handshake). */
    fun command(
        sequence: Int,
        opCode: Int,
        payload: ByteArray,
        wantsResponse: Boolean = true,
    ): RcspPacket = RcspPacket(
        isCommand = true,
        wantsResponse = wantsResponse,
        opCode = opCode,
        status = 0,
        sequence = sequence and 0xFF,
        payload = payload,
    )

    /** Ask the device to report the given ADV info attributes. */
    fun getAdvInfo(sequence: Int, mask: Int): RcspPacket =
        RcspPacket(
            isCommand = true,
            wantsResponse = true,
            opCode = OPCODE_GET_ADV_INFO,
            status = 0,
            sequence = sequence and 0xFF,
            payload = intToBigEndian(mask),
        )

    /**
     * `GET_SYS_INFO` (opcode 7). The body is the JieLi SDK's own parameter block, used here
     * for the graphic equaliser and device properties; see [JieLiEq].
     */
    fun getSysInfo(sequence: Int, body: ByteArray): RcspPacket =
        command(sequence, OPCODE_GET_SYS_INFO, body)

    /** `SET_SYS_INFO` (opcode 8) — the write half of [getSysInfo]. */
    fun setSysInfo(sequence: Int, body: ByteArray): RcspPacket =
        command(sequence, OPCODE_SET_SYS_INFO, body)

    /** Write one ADV info attribute, encoded as a length/type/value triple. */
    fun setAdvInfo(sequence: Int, type: Int, value: ByteArray): RcspPacket = RcspPacket(
        isCommand = true,
        wantsResponse = true,
        opCode = OPCODE_SET_ADV_INFO,
        status = 0,
        sequence = sequence and 0xFF,
        payload = byteArrayOf((value.size + 1).toByte(), type.toByte()) + value,
    )

    fun encode(packet: RcspPacket): ByteArray {
        val body = if (packet.isCommand) {
            byteArrayOf(packet.sequence.toByte()) + packet.payload
        } else {
            byteArrayOf(packet.status.toByte(), packet.sequence.toByte()) + packet.payload
        }
        var flags = 0
        if (packet.isCommand) flags = flags or 0x80
        if (packet.wantsResponse) flags = flags or 0x40

        return byteArrayOf(
            PREFIX_0.toByte(),
            PREFIX_1.toByte(),
            PREFIX_2.toByte(),
            flags.toByte(),
            packet.opCode.toByte(),
            (body.size shr 8).toByte(),
            body.size.toByte(),
        ) + body + byteArrayOf(END.toByte())
    }

    /**
     * Decodes every complete packet at the start of [buffer]. Bytes after the last complete
     * packet — possibly a fragmented packet — are reported via [Result.consumed] so the
     * caller can prepend them to the next notification.
     */
    fun decode(buffer: ByteArray): Result {
        val packets = mutableListOf<RcspPacket>()
        var index = 0
        while (true) {
            val start = findPrefix(buffer, index)
            if (start < 0) {
                // Nothing resembling a frame; drop everything except a prefix that a
                // notification boundary may have cut in half.
                return Result(packets, buffer.size - partialPrefixLength(buffer, index))
            }
            if (start + OVERHEAD > buffer.size) return Result(packets, start)

            val length = ((buffer[start + 5].toInt() and 0xFF) shl 8) or
                (buffer[start + 6].toInt() and 0xFF)
            val end = start + OVERHEAD + length
            if (end > buffer.size) return Result(packets, start)
            if ((buffer[end - 1].toInt() and 0xFF) != END) {
                index = start + 1
                continue
            }

            val payloadStart = start + HEADER_SIZE
            val body = buffer.copyOfRange(payloadStart, end - 1)
            packets += parse(buffer[start + 3].toInt(), buffer[start + 4].toInt() and 0xFF, body)
            index = end
            if (index == buffer.size) return Result(packets, index)
        }
    }

    private fun parse(flags: Int, opCode: Int, body: ByteArray): RcspPacket {
        val isCommand = flags and 0x80 != 0
        val wantsResponse = flags and 0x40 != 0
        return if (isCommand) {
            RcspPacket(
                isCommand = true,
                wantsResponse = wantsResponse,
                opCode = opCode,
                status = 0,
                sequence = body.firstOrNull()?.toInt()?.and(0xFF) ?: -1,
                payload = if (body.isEmpty()) body else body.copyOfRange(1, body.size),
            )
        } else {
            RcspPacket(
                isCommand = false,
                wantsResponse = false,
                opCode = opCode,
                status = body.getOrNull(0)?.toInt()?.and(0xFF) ?: 0,
                sequence = body.getOrNull(1)?.toInt()?.and(0xFF) ?: -1,
                payload = if (body.size <= 2) ByteArray(0) else body.copyOfRange(2, body.size),
            )
        }
    }

    private fun findPrefix(buffer: ByteArray, from: Int): Int {
        for (i in from..buffer.size - 3) {
            if ((buffer[i].toInt() and 0xFF) == PREFIX_0 &&
                (buffer[i + 1].toInt() and 0xFF) == PREFIX_1 &&
                (buffer[i + 2].toInt() and 0xFF) == PREFIX_2
            ) {
                return i
            }
        }
        return -1
    }

    /** How many bytes at the end of [buffer], not before [from], could start a frame. */
    private fun partialPrefixLength(buffer: ByteArray, from: Int): Int {
        fun at(position: Int): Int = if (position >= from) buffer[position].toInt() and 0xFF else -1
        val last = buffer.size - 1
        return when {
            at(last - 1) == PREFIX_0 && at(last) == PREFIX_1 -> 2
            at(last) == PREFIX_0 -> 1
            else -> 0
        }
    }

    internal fun intToBigEndian(value: Int): ByteArray = byteArrayOf(
        (value shr 24).toByte(),
        (value shr 16).toByte(),
        (value shr 8).toByte(),
        value.toByte(),
    )
}
