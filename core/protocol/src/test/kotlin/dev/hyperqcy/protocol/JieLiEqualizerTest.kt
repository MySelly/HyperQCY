package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SDK equaliser transport used by the T13 ANC.
 *
 * Frames are taken from the vendor SDK: `buildGetEqValueCmd()` is
 * `buildGetPublicSysInfoCmd(16)` and `buildSetEqValueCmd(mode, gains)` wraps an attribute of
 * type 4 whose value is `[mode][ten gains]`.
 */
class JieLiEqualizerTest {

    @Test
    fun `read body matches the sdk get eq command`() {
        assertArrayEquals(
            byteArrayOf(0xFF.toByte(), 0x00, 0x00, 0x00, 0x10),
            JieLiEq.readBody(),
        )
    }

    @Test
    fun `write body matches the sdk set eq command`() {
        val eq = ClassicEqualizer(
            mode = 3,
            gains = listOf(-3, -2, 0, 1, 2, 3, 4, 2, 0, -1),
        )
        val body = JieLiEq.writeBody(eq)
        assertEquals(14, body.size)
        assertEquals(0xFF, body[0].toInt() and 0xFF) // function: public
        assertEquals(12, body[1].toInt() and 0xFF) // attribute length + 1
        assertEquals(4, body[2].toInt() and 0xFF) // equaliser attribute type
        assertEquals(3, body[3].toInt() and 0xFF) // preset mode
        assertEquals(-3, body[4].toInt()) // signed dB gain
        assertEquals(-1, body[13].toInt())
    }

    @Test
    fun `report decodes mode and ten signed gains`() {
        val body = byteArrayOf(0xFF.toByte(), 0x0C, 0x04, 0x08) +
            byteArrayOf(-8, -4, 0, 4, 8, 0, -1, 1, 2, 3)
        val eq = JieLiEq.parse(body)
        assertNotNull(eq)
        assertEquals(8, eq?.mode)
        assertEquals(listOf(-8, -4, 0, 4, 8, 0, -1, 1, 2, 3), eq?.gains)
        assertEquals(10, eq?.gains?.size)
    }

    @Test
    fun `report tolerates a missing function byte`() {
        val body = byteArrayOf(0x0C, 0x04, 0xFF.toByte()) + ByteArray(10) { 0x7F }
        val eq = JieLiEq.parse(body)
        assertEquals(0xFF, eq?.mode)
        assertTrue(eq?.isCustom == true)
        assertTrue(eq?.isPresetFill == true)
    }

    @Test
    fun `a mode only report keeps filler gains instead of inventing a curve`() {
        val eq = JieLiEq.parse(byteArrayOf(0xFF.toByte(), 0x02, 0x04, 0x02))
        assertEquals(2, eq?.mode)
        assertEquals(10, eq?.gains?.size)
        assertTrue(eq!!.isPresetFill)
    }

    @Test
    fun `unknown attributes and garbage are rejected`() {
        assertNull(JieLiEq.parse(ByteArray(0)))
        // Volume attribute (type 1) is not an equaliser report.
        assertNull(JieLiEq.parse(byteArrayOf(0xFF.toByte(), 0x02, 0x01, 0x10)))
        // Declared attribute length runs past the frame.
        assertNull(JieLiEq.parse(byteArrayOf(0xFF.toByte(), 0x0C, 0x04, 0x01)))
    }

    @Test
    fun `preset selection fills every band`() {
        val selection = ClassicEqualizer.flat().presetSelection(2)
        assertEquals(2, selection.mode)
        assertFalse(selection.isCustom)
        assertTrue(selection.isPresetFill)
    }

    @Test
    fun `tuning a band switches to the custom mode and clamps`() {
        val tuned = ClassicEqualizer.flat().withBandGain(0, 40)
        assertTrue(tuned.isCustom)
        assertEquals(ClassicEqualizer.GAIN_LIMIT_DB, tuned.gains[0])
        assertEquals(0, tuned.gains[1])
    }

    @Test
    fun `master gain offsets every band as the custom curve within the model limit`() {
        val base = ClassicEqualizer(2, listOf(5, 4, 3, 1, 0, 0, 0, 0, 0, 0))
        val raised = base.withMasterGain(2, limitDb = 6)
        assertTrue(raised.isCustom)
        assertEquals(listOf(6, 6, 5, 3, 2, 2, 2, 2, 2, 2), raised.gains)

        val lowered = base.withMasterGain(-2, limitDb = 6)
        assertEquals(listOf(3, 2, 1, -1, -2, -2, -2, -2, -2, -2), lowered.gains)
    }
}
