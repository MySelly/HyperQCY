package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QcyFrameTest {

    @Test
    fun `encodes a single command`() {
        val frame = QcyFrame.encode(NoiseCommands.setMode(NoiseMode.ANC))

        // FF len=3 | cmd=12 len=1 payload=01
        assertArrayEquals(byteArrayOf(-1, 3, 12, 1, 1), frame)
    }

    @Test
    fun `encodes several commands in one frame`() {
        val frame = QcyFrame.encode(
            QcyCommand(QcyCommandId.NOISE, byteArrayOf(0xFF.toByte())),
            NoiseCommands.setMode(NoiseMode.OFF),
        )

        // Command 12 carries the simple A001 mode byte. HyperQCY uses 0 = off there
        // (1 = ANC, 3 = transparency); real hardware takes that byte from the device's
        // own control-panel JSON, so this is our documented default numbering. Writing
        // 2 would decode back through fromSimpleA001 as TRANSPARENCY.
        assertArrayEquals(
            byteArrayOf(-1, 6, 7, 1, -1, 12, 1, 0),
            frame,
        )
    }

    @Test
    fun `round-trips a frame`() {
        val commands = listOf(
            QcyCommand(QcyCommandId.NOISE_MODE, byteArrayOf(2)),
            QcyCommand(QcyCommandId.ANC_SETTING, byteArrayOf(1, 0, 60)),
        )

        val decoded = QcyFrame.decode(QcyFrame.encode(*commands.toTypedArray()))

        assertEquals(commands, decoded)
    }

    @Test
    fun `decodes a device response`() {
        // FF 05 17 03 01 00 3C -> ANC setting (mode 1, scene 0, level 60)
        val frame = byteArrayOf(-1, 5, 23, 3, 1, 0, 60)

        val decoded = QcyFrame.decode(frame)

        assertEquals(1, decoded.size)
        assertEquals(
            AncSetting(NoiseMode.ANC, subScene = 0, level = 60),
            AncSetting.fromPayload(decoded.single().payload),
        )
    }

    @Test
    fun `rejects a truncated frame`() {
        val frame = byteArrayOf(-1, 4, 23, 3, 1)

        assertTrue(QcyFrame.decode(frame).isEmpty())
    }

    @Test
    fun `rejects a frame whose declared length does not match`() {
        val frame = byteArrayOf(-1, 4, 23, 3, 1, 0, 60, 0)

        assertTrue(QcyFrame.decode(frame).isEmpty())
    }
}
