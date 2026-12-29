package dev.hyperqcy.eq

import dev.hyperqcy.FakePreferences
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.EqBand
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.SharedEq
import dev.hyperqcy.protocol.SharedEqBand
import dev.hyperqcy.protocol.ToneSetting
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class EqDirectorTest {
    private class Output(override val deviceName: String, var eq: HeadsetEq?) : EqOutput {
        override val takesGraphicUnseen = false
        val writes = mutableListOf<HeadsetEq>()
        var refuses = false
        override fun reported() = eq
        override suspend fun write(eq: HeadsetEq) {
            if (refuses) error("refused")
            writes += eq
            val old = this.eq
            this.eq = if (eq is HeadsetEq.Parametric && old is HeadsetEq.Parametric) {
                HeadsetEq.Parametric(old.curves.map { c -> eq.curves.firstOrNull { it.command == c.command } ?: c })
            } else {
                eq
            }
        }
    }

    private fun curve(vararg gains: Int, command: Int = 34, index: Int = EqPreset.CUSTOM_INDEX) = EqSettings(
        command, index, 0,
        gains.mapIndexed { i, gain -> EqBand(FREQUENCIES[i], gain, 100, type = 2) },
    )

    private fun parametric(vararg gains: Int) = HeadsetEq.Parametric(listOf(curve(*gains)))
    private fun shared(gain: Int) = SharedEq(bands = FREQUENCIES.map { SharedEqBand(it, gain) })

    private val own = parametric(100, 0, 0, -100, 0)
    private val prefs = FakePreferences()
    private val base = FakePreferences()
    private val store = SoundSettingsStore(prefs, base)
    private val curves = mutableMapOf("Night" to shared(-300), "Bass" to shared(200))
    private val h3 = Output("QCY H3", own)

    private fun director(output: Output = h3) = EqDirector(store, output, curves::get) { 8 }
    private suspend fun started(output: Output = h3, mode: NoiseMode? = NoiseMode.OFF, volume: Double = 1.0) =
        director(output).also { it.start(ADDRESS, mode, volume) }

    @Test
    fun `without extras the headset is left alone and nothing is stored`() = runTest {
        val director = started()
        assertTrue(h3.writes.isEmpty())
        val next = parametric(0, 200, 0, 0, 0)
        director.choose(next)
        assertEquals(listOf<HeadsetEq>(next), h3.writes)
        assertTrue(base.values.isEmpty())
        assertNull(director.source.value)
    }

    @Test
    fun `tone is added once and goes away without a trace`() = runTest {
        val director = started()
        director.update { it.copy(tone = ToneSetting(4, 0, 0)) }
        val once = h3.eq
        assertNotEquals(own, once)
        assertEquals("the page shows the user's own curve", own, director.shown())
        director.refresh()
        director.onNoiseMode(NoiseMode.ANC)
        assertEquals("not added to itself", once, h3.eq)
        director.update { it.copy(tone = ToneSetting()) }
        assertEquals(own, h3.eq)
        assertTrue(base.values.isEmpty())
    }

    @Test
    fun `after a restart the corrected curve is not taken for the user's`() = runTest {
        started().update { it.copy(tone = ToneSetting(4, 0, 0)) }
        val corrected = h3.eq
        h3.writes.clear()
        val again = started()
        assertEquals(own, again.shown())
        assertEquals(corrected, h3.eq)
        assertTrue("already right", h3.writes.isEmpty())
        again.update { it.copy(tone = ToneSetting()) }
        assertEquals(own, h3.eq)
    }

    @Test
    fun `nothing is corrected before the headset has been set up`() = runTest {
        val director = director()
        director.attach(ADDRESS)
        director.update { it.copy(tone = ToneSetting(4, 0, 0)) }
        director.onVolume(0.1)
        director.onNoiseMode(NoiseMode.ANC)
        assertTrue(h3.writes.isEmpty())
        assertFalse(director.useForApp(shared(100)))
    }

    @Test
    fun `each noise mode brings its curve and the usual one comes back`() = runTest {
        val director = started()
        director.update { it.copy(modeCurves = mapOf(NoiseMode.ANC to "Night")) }
        assertEquals(own, h3.eq)
        director.onNoiseMode(NoiseMode.ANC)
        assertEquals(director.fit(shared(-300)), h3.eq)
        director.onNoiseMode(NoiseMode.TRANSPARENCY)
        assertEquals(own, h3.eq)
    }

    @Test
    fun `a change by hand stays until the mode changes`() = runTest {
        val director = started(mode = NoiseMode.ANC)
        director.update { it.copy(modeCurves = mapOf(NoiseMode.ANC to "Night")) }
        val mine = parametric(0, 0, 300, 0, 0)
        director.choose(mine)
        assertEquals(mine, h3.eq)
        director.onNoiseMode(NoiseMode.ANC)
        assertEquals("a repeated report is not a change", mine, h3.eq)
        director.onNoiseMode(NoiseMode.OFF)
        assertEquals(mine, h3.eq)
        director.onNoiseMode(NoiseMode.ANC)
        assertEquals(director.fit(shared(-300)), h3.eq)
    }

    @Test
    fun `a deleted mode curve falls back to the usual one`() = runTest {
        val director = started(mode = NoiseMode.ANC)
        director.update { it.copy(modeCurves = mapOf(NoiseMode.ANC to "Night")) }
        curves.clear()
        director.refresh()
        assertEquals(own, h3.eq)
    }

    @Test
    fun `an app's curve goes before the mode's and leaves with the app`() = runTest {
        val director = started(mode = NoiseMode.ANC)
        director.update { it.copy(modeCurves = mapOf(NoiseMode.ANC to "Night")) }
        assertTrue(director.useForApp(shared(200)))
        assertEquals(director.fit(shared(200)), h3.eq)
        director.endApp()
        assertEquals(director.fit(shared(-300)), h3.eq)
        director.useForApp(shared(200))
        director.keepAppCurve()
        assertEquals(director.fit(shared(200)), director.chosen())
    }

    @Test
    fun `quiet listening follows the volume`() = runTest {
        val director = started()
        director.onVolume(0.1)
        assertEquals("off by default", own, h3.eq)
        director.update { it.copy(quietListening = true) }
        assertNotEquals(own, h3.eq)
        director.onVolume(1.0)
        assertEquals(own, h3.eq)
    }

    @Test
    fun `a comparison ends where it began`() = runTest {
        val director = started()
        val other = parametric(-200, 0, 0, 0, 0)
        assertTrue(director.preview(other, shaped = false))
        assertEquals(other, h3.eq)
        assertEquals("the page still edits the user's curve", own, director.shown())
        director.endPreview()
        assertEquals(own, h3.eq)
        assertTrue(base.values.isEmpty())
    }

    @Test
    fun `a killed comparison is undone at the next connect`() = runTest {
        started().preview(parametric(-200, 0, 0, 0, 0), shaped = false)
        started()
        assertEquals(own, h3.eq)
    }

    @Test
    fun `a refused write leaves the choice as it was`() = runTest {
        val director = started()
        h3.refuses = true
        try {
            director.choose(parametric(0, 0, 0, 0, 500))
            fail("the caller has to know")
        } catch (_: IllegalStateException) {
        }
        assertEquals(own, director.chosen())
        assertTrue(base.values.isEmpty())
    }

    @Test
    fun `one ear is written without the other`() = runTest {
        val left = curve(100, 0, 0, 0, 0, command = 70)
        val right = curve(0, 0, 0, 0, 100, command = 71)
        val output = Output("QCY H3", HeadsetEq.Parametric(listOf(left, right)))
        val director = started(output)
        val edited = left.withBandGain(1, 300)
        director.choose(HeadsetEq.Parametric(listOf(edited)))
        assertEquals(HeadsetEq.Parametric(listOf(edited, right)), output.eq)
        director.update { it.copy(tone = ToneSetting(3, 0, 0)) }
        director.update { it.copy(tone = ToneSetting()) }
        assertEquals(HeadsetEq.Parametric(listOf(edited, right)), output.eq)
    }

    @Test
    fun `spatial sound on the H3S is never written over by itself`() = runTest {
        val spatial = HeadsetEq.Parametric(listOf(curve(0, 0, 0, 0, 0, index = SPATIAL_PRESET)))
        val output = Output("QCY H3S", spatial)
        val director = started(output, NoiseMode.ANC, volume = 0.1)
        director.update {
            SoundSettings(ToneSetting(4, 2, 4), quietListening = true, modeCurves = mapOf(NoiseMode.ANC to "Night"))
        }
        director.onNoiseMode(NoiseMode.OFF)
        director.onNoiseMode(NoiseMode.ANC)
        director.onVolume(0.5)
        assertFalse(director.useForApp(shared(100)))
        assertFalse(director.preview(own, shaped = false))
        assertTrue(output.writes.isEmpty())
    }

    @Test
    fun `the T13 ANC graphic equaliser takes tone too`() = runTest {
        val flat = HeadsetEq.Graphic(ClassicEqualizer.flat())
        val output = Output("QCY T13 ANC", flat)
        val director = started(output)
        director.update { it.copy(tone = ToneSetting(6, 0, 0)) }
        val gains = (output.eq as HeadsetEq.Graphic).eq.gains
        assertTrue(gains.first() > gains.last())
        assertTrue("nothing above full level", gains.max() <= 0)
        director.update { it.copy(tone = ToneSetting()) }
        assertEquals(flat, output.eq)
    }

    @Test
    fun `an unreadable stored curve is ignored`() = runTest {
        base.values[ADDRESS] = "p;34:zz"
        assertEquals(own, started().chosen())
        base.values[ADDRESS] = HeadsetEqCodec.encode(HeadsetEq.Graphic(ClassicEqualizer.flat()))
        assertEquals("of another kind", own, started().chosen())
    }

    private companion object {
        const val ADDRESS = "AA:BB"
        val FREQUENCIES = listOf(60, 250, 1_000, 4_000, 12_000)
    }
}
