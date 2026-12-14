package dev.hyperqcy.hyperos.integration

/** H3 RCSP conversation. It only unlocks private controls after a valid H3 state report. */
internal class QcyH3ProtocolSession : ProtocolSession {
    private var pending = ByteArray(0)
    private var sequence = 0

    override fun initialReadCommands(): List<ByteArray> = listOf(
        frame(0xC1, byteArrayOf(0, 0, 0x0D, 0x21)),
        custom(byteArrayOf(0xFE.toByte(), 0x01, 0x17)),
    )

    override fun encode(request: ControlRequest): List<ByteArray> = when (request) {
        StandardControlRequest.Refresh -> initialReadCommands()
        is StandardControlRequest.SetNoiseMode -> {
            val mode = when (request.mode) {
                NoiseMode.ANC -> 1
                NoiseMode.OFF -> 2
                NoiseMode.TRANSPARENCY -> 3
                NoiseMode.WIND -> return emptyList()
            }
            listOf(custom(byteArrayOf(0x17, 3, mode.toByte(), if (mode == 2) 0 else 1, if (mode == 1) 2 else if (mode == 3) 4 else 0)))
        }
        else -> emptyList()
    }

    override fun readback(request: ControlRequest): List<ByteArray> = when (request) {
        is StandardControlRequest.SetNoiseMode -> listOf(custom(byteArrayOf(0xFE.toByte(), 0x01, 0x17)))
        else -> emptyList()
    }

    override fun offer(bytes: ByteArray): List<ProtocolEvent> {
        pending += bytes
        val events = mutableListOf<ProtocolEvent>()
        var cursor = 0
        while (cursor + 8 <= pending.size) {
            var start = cursor
            while (start + 2 < pending.size && !(u(start) == 0xFE && u(start + 1) == 0xDC && u(start + 2) == 0xBA)) start++
            if (start + 2 >= pending.size ||
                !(u(start) == 0xFE && u(start + 1) == 0xDC && u(start + 2) == 0xBA)
            ) {
                cursor = (pending.size - 2).coerceAtLeast(0)
                break
            }
            if (start + 7 > pending.size) { cursor = start; break }
            val size = (u(start + 5) shl 8) or u(start + 6)
            val end = start + 8 + size
            if (end > pending.size) { cursor = start; break }
            if (u(end - 1) == 0xEF && size >= 2) {
                val opcode = u(start + 4)
                // RCSP replies carry status + sequence; unsolicited headset reports carry only
                // sequence. H3 firmware uses both forms across status and custom notifications.
                val payloadStart = start + if (u(start + 3) and 0x80 != 0) 8 else 9
                val payload = pending.copyOfRange(payloadStart, end - 1)
                if (opcode == 0xC1 && payload.size >= 4 && u(payload[0]) == 4) {
                    val percent = u(payload[2])
                    if (percent <= 100) {
                        events += ProtocolEvent.CapabilitiesIdentified(battery = true)
                        val reading = BatteryReading(percent, false)
                        events += ProtocolEvent.FeatureStateChanged(
                            BatteryFeatureState(EarbudBattery(overall = reading)),
                        )
                    }
                } else if (opcode == 0xFF && payload.size >= 5 && u(payload[0]) == 0x17 && u(payload[1]) == 3) {
                    val mode = when (u(payload[2])) {
                        1 -> NoiseMode.ANC
                        2 -> NoiseMode.OFF
                        3 -> NoiseMode.TRANSPARENCY
                        else -> null
                    }
                    if (mode != null) {
                        events += ProtocolEvent.CapabilitiesIdentified(
                            battery = false,
                            noiseModes = setOf(NoiseMode.ANC, NoiseMode.OFF, NoiseMode.TRANSPARENCY),
                        )
                        events += ProtocolEvent.FeatureStateChanged(NoiseModeFeatureState(mode))
                    }
                }
                cursor = end
            } else {
                cursor = start + 1
            }
        }
        pending = pending.copyOfRange(cursor.coerceAtMost(pending.size), pending.size)
        if (events.isNotEmpty()) events.add(0, ProtocolEvent.HandshakeAccepted)
        return events
    }

    override fun reset() {
        pending = ByteArray(0)
        sequence = 0
    }

    private fun custom(body: ByteArray): ByteArray = frame(0xFF, body)

    private fun frame(opcode: Int, payload: ByteArray): ByteArray {
        val seq = sequence++ and 0xFF
        val body = byteArrayOf(seq.toByte()) + payload
        val len = body.size
        return byteArrayOf(
            0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte(), 0xC0.toByte(), opcode.toByte(),
            (len shr 8).toByte(), len.toByte(),
        ) + body + byteArrayOf(0xEF.toByte())
    }

    private fun u(index: Int): Int = u(pending[index])
    private fun u(value: Byte): Int = value.toInt() and 0xFF
}
