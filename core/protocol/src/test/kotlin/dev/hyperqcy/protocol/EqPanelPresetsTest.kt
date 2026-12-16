package dev.hyperqcy.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EqPanelPresetsTest {

    @Test
    fun `panel tables follow the captured panels`() {
        assertEquals(6, EqPanelPresets.H3.size)
        assertEquals(6, EqPanelPresets.T13.size)
        assertEquals("Default", EqPanelPresets.H3.first().name)
        assertEquals("Classic", EqPanelPresets.H3.last().name)
        assertEquals(10, EqPanelPresets.T13.first().bands.size)
        assertTrue(EqPanelPresets.H3.all { it.parametric })
        assertTrue(EqPanelPresets.T13.none { it.parametric })
    }

    @Test
    fun `device lookup picks the model table`() {
        assertEquals(EqPanelPresets.T13, EqPanelPresets.forDevice("QCY-T13 ANC2"))
        assertEquals(EqPanelPresets.H3, EqPanelPresets.forDevice("QCY H3 app"))
        assertTrue(EqPanelPresets.forDevice("OnePlus Buds").isEmpty())
        assertNull(EqPanelPresets.curveFor("QCY H3", EqPreset.CUSTOM_INDEX))
    }

    @Test
    fun `H3S presets use the updated panel curves and sparse indices`() {
        assertEquals(8, EqPanelPresets.H3S.size)
        assertTrue(EqPanelPresets.H3S.all { it.presetIndex != null })
        val default = EqPanelPresets.curveFor("QCY H3S", 1)!!
        assertEquals("Default", default.name)
        assertEquals(-8.5, default.masterGainDb, 0.0001)
        assertEquals("Pop", EqPanelPresets.curveFor("QCY H3S", 2)!!.name)
        assertEquals("Spatial Sound", EqPanelPresets.curveFor("QCY H3S", 10)!!.name)
        assertEquals("Game", EqPanelPresets.curveFor("QCY H3S", 13)!!.name)
        assertEquals(-7.0, EqPanelPresets.curveFor("QCY H3S", 5)!!.masterGainDb, 0.0001)
        assertNull(EqPanelPresets.curveFor("QCY H3S", 15))
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6, 10, 13, EqPreset.CUSTOM_INDEX),
            EqPreset.presetsFor("QCY H3S").map { it.index },
        )
        assertEquals("Game", EqPreset.fromIndex("QCY H3S", 13).name)
    }

    @Test
    fun `graphic presets report the panel gain on their band centres`() {
        val pop = EqPanelPresets.curveFor("QCY T13 ANC", 1)!!
        assertEquals("Pop", pop.name)
        assertEquals(-6.0, pop.responseDb(31.0), 0.001)
        assertEquals(5.0, pop.responseDb(62.0), 0.001)
        // Half-way between 31 Hz and 62 Hz on the log axis.
        val mid = Math.sqrt(31.0 * 62.0)
        assertEquals(-0.5, pop.responseDb(mid), 0.2)
    }

    @Test
    fun `parametric presets peak on their band centres`() {
        val bass = EqPanelPresets.curveFor("QCY H3", 2)!!
        assertEquals("Bass", bass.name)
        // Bass boosts +6 dB at 55 Hz with a -5 dB preamp; the neighbouring bands add a
        // little, so allow some slack around the panel's own numbers.
        assertTrue(bass.responseDb(55.0) > 0.0)
        assertTrue(bass.responseDb(55.0) < 2.0)
    }

    @Test
    fun `the H3 panel layout matches the captured frequencies and Q`() {
        val layout = EqPanelPresets.layoutFor("QCY H3")!!
        assertEquals(10, layout.size)
        assertEquals(55, layout.first().frequencyHz)
        assertEquals(22_000, layout.last().frequencyHz)
        assertEquals(0.4f, layout.first().q, 0.0001f)
        assertNull(EqPanelPresets.layoutFor("QCY T13 ANC"))
    }

    @Test
    fun `a reported curve can be rewritten on the panel grid`() {
        val reported = EqSettings(
            command = QcyCommandId.EQ,
            index = 1,
            masterGainCentiDb = 0,
            bands = listOf(
                EqBand(55, 250, 40),
                EqBand(220, -300, 80),
                EqBand(500, 100, 70),
                EqBand(1_800, 250, 100),
                EqBand(2_800, 300, 80),
                EqBand(4_500, 200, 130),
                EqBand(7_500, 250, 120),
            ),
        )
        val layout = EqPanelPresets.layoutFor("QCY H3")!!
        val converted = reported.onPanelLayout(layout)

        assertEquals(EqPreset.CUSTOM_INDEX, converted.index)
        assertEquals(0, converted.masterGainCentiDb)
        assertEquals(layout.map { it.frequencyHz }, converted.bands.map { it.frequencyHz })
        assertEquals(40, converted.bands.first().qHundredths)
        assertTrue(converted.bands.all { it.gainCentiDb in -800..800 })

        // The rewritten curve keeps the reported response on the grid it came from; the
        // master gain is folded into the bands rather than carried separately.
        val original = reported.asCurve()
        val rewritten = converted.asCurve()
        for (hz in listOf(55.0, 220.0, 500.0, 1_800.0, 2_800.0, 4_500.0, 7_500.0)) {
            assertEquals(original.responseDb(hz), rewritten.responseDb(hz), 1.0)
        }
    }

    @Test
    fun `a settings curve evaluates like its bands`() {
        val settings = EqSettings(
            command = QcyCommandId.EQ_PARAMS,
            index = EqPreset.CUSTOM_INDEX,
            masterGainCentiDb = 0,
            bands = listOf(EqBand(1_000, 600, 100)),
        )
        assertEquals(6.0, settings.asCurve().responseDb(1_000.0), 0.01)
    }
}
