package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RcspFrameTest {

    @Test
    fun `encodes a custom command frame`() {
        val encoded = RcspFrame.encode(
            RcspFrame.custom(7, byteArrayOf(0xFE.toByte(), 0x01, 47)),
        )

        assertArrayEquals(
            byteArrayOf(
                0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte(), 0xC0.toByte(), 0xFF.toByte(),
                0x00, 0x04,
                0x07, 0xFE.toByte(), 0x01, 47,
                0xEF.toByte(),
            ),
            encoded,
        )
    }

    @Test
    fun `decodes a custom response`() {
        val bytes = byteArrayOf(
            0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte(), 0x00, 0xFF.toByte(),
            0x00, 0x07,
            0x00, 0x07, 47, 0x03, 80, 40, 90,
            0xEF.toByte(),
        )

        val result = RcspFrame.decode(bytes)

        assertEquals(bytes.size, result.consumed)
        val packet = result.packets.single()
        assertFalse(packet.isCommand)
        assertEquals(0, packet.status)
        assertEquals(7, packet.sequence)
        assertArrayEquals(byteArrayOf(47, 3, 80, 40, 90), packet.payload)
        assertEquals(40, JieLiCommands.battery(packet.payload)!!.rightPercent)
    }

    @Test
    fun `keeps a partial frame for the next notification`() {
        val first = byteArrayOf(0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte(), 0xC0.toByte(), 0xFF.toByte())
        val result = RcspFrame.decode(first)

        assertTrue(result.packets.isEmpty())
        assertEquals(0, result.consumed)
    }

    @Test
    fun `decodes two back to back frames`() {
        val one = RcspFrame.encode(RcspFrame.getAdvInfo(1, 1))
        val two = RcspFrame.encode(RcspFrame.getAdvInfo(2, 2048))

        val result = RcspFrame.decode(one + two)

        assertEquals(one.size + two.size, result.consumed)
        assertEquals(2, result.packets.size)
        assertEquals(1, result.packets[0].sequence)
        assertEquals(2, result.packets[1].sequence)
    }

    @Test
    fun `skips leading garbage`() {
        val frame = RcspFrame.encode(RcspFrame.getAdvInfo(3, 1))
        val result = RcspFrame.decode(byteArrayOf(9, 9, 9) + frame)

        assertEquals(3, result.packets.single().sequence)
        assertEquals(3 + frame.size, result.consumed)
    }

    @Test
    fun `finds a frame whatever byte the notification boundary falls on`() {
        val frame = RcspFrame.encode(RcspFrame.getAdvInfo(3, 1))
        for (split in 1 until frame.size) {
            val first = byteArrayOf(9) + frame.copyOfRange(0, split)
            val head = RcspFrame.decode(first)
            assertTrue("split at $split", head.packets.isEmpty())

            val rest = first.copyOfRange(head.consumed, first.size) + frame.copyOfRange(split, frame.size)
            assertEquals("split at $split", 3, RcspFrame.decode(rest).packets.single().sequence)
        }
    }

    @Test
    fun `keeps a cut prefix after a complete frame`() {
        val one = RcspFrame.encode(RcspFrame.getAdvInfo(1, 1))
        val result = RcspFrame.decode(one + byteArrayOf(0xFE.toByte(), 0xDC.toByte()))

        assertEquals(1, result.packets.size)
        assertEquals(one.size, result.consumed)
    }

    @Test
    fun `drops trailing garbage and accepts an empty buffer`() {
        assertEquals(3, RcspFrame.decode(byteArrayOf(9, 9, 9)).consumed)
        assertEquals(1, RcspFrame.decode(byteArrayOf(9)).consumed)
        assertEquals(0, RcspFrame.decode(ByteArray(0)).consumed)
    }

    @Test
    fun `set adv info wraps the value in a length and type pair`() {
        val encoded = RcspFrame.encode(
            RcspFrame.setAdvInfo(0, JieLiAdvInfo.TYPE_NOISE_MODE, byteArrayOf(1, 2, 3)),
        )

        assertArrayEquals(
            byteArrayOf(
                0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte(), 0xC0.toByte(), 0xC0.toByte(),
                0x00, 0x06,
                0x00, 0x04, 0x0B, 1, 2, 3,
                0xEF.toByte(),
            ),
            encoded,
        )
    }
}
