package dev.hyperqcy.protocol

import dev.hyperqcy.protocol.autoeq.AutoEqFilterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EqEditingTest {
    private fun eq(command: Int = QcyCommandId.EQ_PARAMS, vararg hz: Int = intArrayOf(100, 1_000, 8_000)) =
        EqSettings(command, 2, -100, hz.map { EqBand(it, 100, 100, if (command == QcyCommandId.EQ) 0xFF else 2) })

    @Test
    fun `an edited band is stored in the custom slot and held in range`() {
        val edited = eq().withBand(1, EqBand(90_000, 3_000, 5_000).withShape(AutoEqFilterType.LOW_SHELF), 800)
        assertEquals(EqPreset.CUSTOM_INDEX, edited.index)
        assertEquals(EqBand(20_000, 800, 1_000, 4), edited.bands[1])
        assertEquals(eq().bands[0], edited.bands[0])
        assertEquals(-100, edited.masterGainCentiDb)
        assertEquals(edited, EqSettings.decode(edited.command, edited.payload()))
    }

    @Test
    fun `a record without a type byte never keeps a shape it cannot carry`() {
        val edited = eq(QcyCommandId.EQ).withBand(0, EqBand(60, 0, 70).withShape(AutoEqFilterType.HIGH_SHELF), 800)
        assertEquals(0xFF, edited.bands[0].type)
        assertEquals(AutoEqFilterType.PEAKING, edited.bands[0].shape)
    }

    @Test
    fun `a new band is flat and goes into the widest gap`() {
        val grown = eq().withNewBand()
        assertEquals(4, grown.bands.size)
        val added = grown.bands.single { it.gainCentiDb == 0 }
        assertTrue(added.frequencyHz in 110..990)
        assertEquals(grown.bands.sortedBy { it.frequencyHz }, grown.bands)
        for (hz in listOf(50.0, 700.0, 9_000.0)) {
            assertEquals(eq().asCurve().responseDb(hz), grown.asCurve().responseDb(hz), 1e-9)
        }
    }

    @Test
    fun `ten bands are the most and one is the least`() {
        var full = eq()
        repeat(20) { full = full.withNewBand() }
        assertEquals(10, full.bands.size)
        assertFalse(full.canAddBand)
        var last = eq()
        repeat(5) { last = last.withoutBand(0) }
        assertEquals(1, last.bands.size)
        val same = eq()
        assertSame(same, same.withoutBand(9))
    }

    @Test
    fun `frequencies are rounded to two digits`() {
        assertEquals(320, roundedFrequency(316.2))
        assertEquals(13_000, roundedFrequency(12_649.0))
        assertEquals(20, roundedFrequency(3.0))
    }
}
