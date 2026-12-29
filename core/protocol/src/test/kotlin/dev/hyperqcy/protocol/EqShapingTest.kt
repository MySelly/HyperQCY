package dev.hyperqcy.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EqShapingTest {
    private val h3s = "QCY H3S"

    private fun preset(name: String, index: Int, command: Int = QcyCommandId.EQ_PARAMS) =
        EqSettings(command, index, 0, listOf(EqBand(1_000, 0, 100))).heard(name)

    private val checks = listOf(63.0, 100.0, 200.0, 400.0, 800.0, 1_600.0, 3_000.0, 6_000.0, 9_000.0, 12_000.0)

    /** Largest difference in shape once the level change is taken out. */
    private fun shapeError(source: EqSettings, result: EqSettings, shape: SoundShape): Double {
        val a = source.asCurve()
        val b = result.asCurve()
        val level = b.masterGainDb - a.masterGainDb
        return checks.maxOf { abs(b.responseDb(it) - level - a.responseDb(it) - shape.responseDb(it)) }
    }

    @Test
    fun `nothing to add leaves the chosen preset alone`() {
        val source = EqSettings(QcyCommandId.EQ_PARAMS, 3, 0, listOf(EqBand(1_000, 200, 100, 2)))
        assertSame(source, source.shaped(SoundShape(), h3s, 800))
        assertEquals(listOf(1, 2, 3), shapedClassicGains(listOf(1, 2, 3), SoundShape(), 8))
    }

    @Test
    fun `tone lands on top of every H3S and H3 preset`() {
        val shapes = listOf(
            SoundShape(ToneSetting(bassDb = 3)),
            SoundShape(ToneSetting(vocalDb = 3)),
            SoundShape(ToneSetting(trebleDb = -3)),
            SoundShape(ToneSetting(2, -2, 2)),
            SoundShape(quietStep = 4),
        )
        val errors = mutableListOf<String>()
        for ((name, curves) in listOf(h3s to EqPanelPresets.H3S, "QCY H3" to EqPanelPresets.H3)) {
            curves.forEachIndexed { i, curve ->
                val source = preset(name, curve.presetIndex ?: i)
                for (shape in shapes) {
                    val result = source.shaped(shape, name, 800)
                    assertEquals(EqPreset.CUSTOM_INDEX, result.index)
                    assertTrue(result.bands.size <= 10)
                    val error = shapeError(source, result, shape)
                    // The worst single frequency; a preset's own bands rarely sit where a shelf bends.
                    if (error > 3.0) errors += "$name ${curve.name} $shape %.2f".format(error)
                }
            }
        }
        assertTrue(errors.joinToString("\n"), errors.isEmpty())
    }

    @Test
    fun `the peak does not rise above the chosen curve's own`() {
        EqPanelPresets.H3S.forEach { curve ->
            val source = preset(h3s, curve.presetIndex!!)
            val result = source.shaped(SoundShape(ToneSetting(6, 6, 6)), h3s, 800)
            val allowed = maxOf(source.asCurve().peakDb(), source.asCurve().masterGainDb)
            assertTrue("${curve.name}: ${result.asCurve().peakDb()} > $allowed", result.asCurve().peakDb() <= allowed + 0.05)
        }
    }

    @Test
    fun `the ten-band equaliser keeps its shape and its ceiling`() {
        val gains = listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        val shaped = shapedClassicGains(gains, SoundShape(ToneSetting(bassDb = 4)), 6)
        assertEquals(0, shaped.max())
        assertTrue(shaped.first() - shaped[5] in 3..5)
        assertTrue(shapedClassicGains(List(10) { 6 }, SoundShape(ToneSetting(6, 6, 6)), 6).all { it in -6..6 })
    }

    @Test
    fun `T13 presets are heard as the panel draws them`() {
        val fill = ClassicEqualizer(1, List(10) { ClassicEqualizer.PRESET_GAIN_FILL })
        assertEquals(EqPanelPresets.T13[1].bands.map { it.gainDb.toInt() }, fill.heardGains("QCY T13 ANC"))
        assertNull(fill.heardGains("QCY Unknown"))
        assertEquals(List(10) { 2 }, ClassicEqualizer(ClassicEqualizer.MODE_CUSTOM, List(10) { 2 }).heardGains("x"))
    }

    @Test
    fun `quiet listening is full at low volume, gone at high, and does not flutter`() {
        assertEquals(4, QuietListening.step(0.0))
        assertEquals(4, QuietListening.step(0.2))
        assertEquals(2, QuietListening.step(0.4))
        assertEquals(0, QuietListening.step(0.6))
        assertEquals(0, QuietListening.step(1.0, current = 4))
        // 0.45 is the border between one and two steps.
        assertEquals(2, QuietListening.step(0.46, current = 2))
        assertEquals(1, QuietListening.step(0.44, current = 1))
        assertEquals(1, QuietListening.step(0.5, current = 2))
    }

    @Test
    fun `comparing two curves lowers the louder one only`() {
        val flat = EqSettings(QcyCommandId.EQ_PARAMS, 8, 0, listOf(EqBand(1_000, 0, 100, 2)))
        val loud = flat.copy(bands = listOf(EqBand(1_000, 800, 30, 2)))
        val (a, b) = matchLoudness(loud, flat)
        assertEquals(flat, b)
        assertTrue(a.masterGainCentiDb < 0)
        assertEquals(b.asCurve().loudnessDb(), a.asCurve().loudnessDb(), 0.02)

        val (c, d) = matchClassicLoudness(List(10) { 0 }, List(10) { 5 })
        assertEquals(c, d)
    }
}
