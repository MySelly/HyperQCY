package dev.hyperqcy.protocol

/**
 * A single command inside a frame: one command id, one length byte, the payload.
 */
data class QcyCommand(val id: Int, val payload: ByteArray = ByteArray(0)) {
    init {
        require(id in 0..0xFF) { "command id out of range: $id" }
        require(payload.size <= 0xFF) { "payload too long: ${payload.size}" }
    }

    internal fun writeTo(out: java.io.ByteArrayOutputStream) {
        out.write(id)
        out.write(payload.size)
        out.write(payload)
    }

    override fun equals(other: Any?): Boolean =
        other is QcyCommand && id == other.id && payload.contentEquals(other.payload)

    override fun hashCode(): Int = 31 * id + payload.contentHashCode()
}

/**
 * Wire framing of the A001 protocol:
 *
 * ```
 * FF <len> <cmdId> <payloadLen> <payload...> [<cmdId> <payloadLen> <payload...>]...
 * ```
 *
 * `<len>` is the number of bytes following it, i.e. `frame.size - 2`. There is no checksum
 * and no encryption on this path.
 */
object QcyFrame {
    const val SOF: Byte = 0xFF.toByte()

    fun encode(vararg commands: QcyCommand): ByteArray {
        require(commands.isNotEmpty()) { "a frame needs at least one command" }

        val body = java.io.ByteArrayOutputStream()
        commands.forEach { it.writeTo(body) }
        val payload = body.toByteArray()
        require(payload.size + 2 <= 0xFF) { "frame too long: ${payload.size + 2} bytes" }

        val frame = ByteArray(payload.size + 2)
        frame[0] = SOF
        frame[1] = payload.size.toByte()
        payload.copyInto(frame, destinationOffset = 2)
        return frame
    }

    fun encode(command: QcyCommand): ByteArray = encode(*arrayOf(command))

    /**
     * Decodes a framed notification.
     *
     * Returns an empty list when the buffer is not a complete frame. Like the official
     * implementation, the declared length must match the received length exactly; partial or
     * padded buffers are rejected rather than guessed at.
     */
    fun decode(frame: ByteArray): List<QcyCommand> {
        if (frame.size < 4) return emptyList()
        if (frame.size != (frame[1].toInt() and 0xFF) + 2) return emptyList()

        val commands = ArrayList<QcyCommand>(1)
        var index = 2
        while (index < frame.size) {
            if (index + 2 > frame.size) return emptyList()
            val id = frame[index].toInt() and 0xFF
            val payloadSize = frame[index + 1].toInt() and 0xFF
            index += 2
            if (index + payloadSize > frame.size) return emptyList()
            val payload = frame.copyOfRange(index, index + payloadSize)
            index += payloadSize
            commands.add(QcyCommand(id, payload))
        }
        return commands
    }
}
