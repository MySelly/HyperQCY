package dev.hyperqcy.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Firmware-tolerant decoding: the T13 ANC and the H3 have both been seen answering
 * reads with a slightly different envelope than the APK's own devices, and none of
 * those answers may be thrown away when they are still readable.
 */
class LenientDecodeTest {

    @Test
    fun `strict touch decode is unchanged`() {
        val settings = TouchSettings.decode(byteArrayOf(1, 3, 2, 4))
        assertEquals(mapOf(1 to 3, 2 to 4), settings?.actions)
    }

    @Test
    fun `lenient touch decode drops a leading pair count`() {
        // [count = 2][key 1][fun 3][key 2][fun 4]
        val settings = TouchSettings.decodeLenient(byteArrayOf(2, 1, 3, 2, 4))
        assertEquals(mapOf(1 to 3, 2 to 4), settings?.actions)
    }

    @Test
    fun `lenient touch decode rejects unusable answers`() {
        assertNull(TouchSettings.decodeLenient(byteArrayOf()))
        assertNull(TouchSettings.decodeLenient(byteArrayOf(1)))
    }

    @Test
    fun `noise mode decodes from a bare mode byte`() {
        val noise = AdvNoiseMode.decode(byteArrayOf(1.toByte()))
        assertNotNull(noise)
        assertEquals(1, noise?.mode)
        assertEquals(0, noise?.minGain)
    }

    @Test
    fun `noise mode clamps a declared length longer than the value`() {
        // Declared 6, only the min/max window actually arrived.
        val noise = AdvNoiseMode.decode(byteArrayOf(2, 6, 0, 10, 0, 60))
        assertNotNull(noise)
        assertEquals(2, noise?.mode)
        assertEquals(10, noise?.minGain)
        assertEquals(60, noise?.maxGain)
        // The missing current gain leaves the strength unknown rather than failing decode.
        assertEquals(0, noise?.currentGain)
    }

    @Test
    fun `noise mode keeps the full gain window when it is present`() {
        val noise = AdvNoiseMode.decode(byteArrayOf(1, 6, 0, 10, 0, 60, 0, 40))
        assertEquals(10, noise?.minGain)
        assertEquals(60, noise?.maxGain)
        assertEquals(40, noise?.currentGain)
        assertEquals(60, noise?.levelPercent)
    }

    @Test
    fun `eq decodes a curve without the master gain field`() {
        val payload = byteArrayOf(8) + bands()
        val eq = EqSettings.decode(QcyCommandId.EQ, payload)
        assertNotNull(eq)
        assertEquals(8, eq?.index)
        assertEquals(0, eq?.masterGainCentiDb)
        assertEquals(5, eq?.bands?.size)
        assertEquals(100, eq?.bands?.first()?.frequencyHz)
        assertEquals(-300, eq?.bands?.first()?.gainCentiDb)
    }

    @Test
    fun `eq decodes a two byte header layout`() {
        val payload = byteArrayOf(8, 0x2C) + bands()
        val eq = EqSettings.decode(QcyCommandId.EQ, payload)
        assertNotNull(eq)
        assertEquals(44, eq?.masterGainCentiDb)
        assertEquals(5, eq?.bands?.size)
    }

    @Test
    fun `eq still rejects garbage`() {
        assertNull(EqSettings.decode(QcyCommandId.EQ, byteArrayOf(0, 0, 0, 0xFF.toByte(), 0xFF.toByte())))
    }

    @Test
    fun `custom response keeps a truncated body`() {
        // Declares 5 data bytes but only 2 arrived.
        val response = JieLiCommands.parseResponse(byteArrayOf(0x2B, 5, 1, 2))
        assertNotNull(response)
        assertEquals(0x2B, response?.command)
        assertEquals(2, response?.data?.size)
    }

    @Test
    fun `custom response drops nothing from a normal body`() {
        val response = JieLiCommands.parseResponse(byteArrayOf(0x2B, 2, 1, 2, 99))
        assertEquals(listOf<Byte>(1, 2), response?.data?.toList())
    }

    @Test
    fun `touch test report is the first byte`() {
        assertEquals(7, TouchTest.decodeReport(byteArrayOf(7)))
        assertNull(TouchTest.decodeReport(byteArrayOf()))
    }

    /** Five plausible bands at 100/400/1000/4000/10000 Hz, -3 dB, Q 0.7, little endian. */
    private fun bands(): ByteArray {
        val frequencies = intArrayOf(100, 400, 1_000, 4_000, 10_000)
        return frequencies.flatMap { frequency ->
            listOf(short(frequency), short(-300), short(70)).flatten()
        }.toByteArray()
    }

    private fun short(value: Int): List<Byte> = listOf(value.toByte(), (value shr 8).toByte())
}
