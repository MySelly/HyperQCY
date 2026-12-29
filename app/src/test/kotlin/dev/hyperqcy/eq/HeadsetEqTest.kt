package dev.hyperqcy.eq

import dev.hyperqcy.FakePreferences
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.EqBand
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.ToneSetting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadsetEqTest {
    private fun curve(command: Int, gain: Int, master: Int = 0) = EqSettings(
        command, EqPreset.CUSTOM_INDEX, master,
        listOf(EqBand(100, gain, 70, type = 2), EqBand(5_000, 0, 140, type = 2)),
    )

    @Test
    fun `stored text gives the same equaliser back`() {
        val eqs = listOf(
            HeadsetEq.Parametric(listOf(curve(34, -350, master = -200))),
            HeadsetEq.Parametric(listOf(curve(70, 100), curve(71, 200))),
            HeadsetEq.Graphic(ClassicEqualizer(ClassicEqualizer.MODE_CUSTOM, listOf(-6, -1, 0, 1, 2, 3, 4, 5, 6, 0))),
            HeadsetEq.Graphic(ClassicEqualizer.flat().withMode(3)),
        )
        eqs.forEach { assertEquals(it, HeadsetEqCodec.decode(HeadsetEqCodec.encode(it))) }
    }

    @Test
    fun `damaged text gives nothing`() {
        for (text in listOf("", "p", "p;", "p;34", "p;34:0", "g;255", "g;255;1,2", "x;1")) {
            assertNull(text, HeadsetEqCodec.decode(text))
        }
    }

    @Test
    fun `flat keeps the bands and drops every gain`() {
        val flat = HeadsetEq.Parametric(listOf(curve(34, 500, master = -300))).flat() as HeadsetEq.Parametric
        assertEquals(listOf(curve(34, 0)), flat.curves)
    }

    @Test
    fun `the louder curve is turned down for a comparison, never the other up`() {
        val quiet = HeadsetEq.Parametric(listOf(curve(34, 0)))
        val loud = HeadsetEq.Parametric(listOf(curve(34, 0, master = 400)))
        val (a, b) = quiet.levelWith(loud, "QCY H3")
        assertEquals(quiet, a)
        assertEquals(0, (b as HeadsetEq.Parametric).curves.single().masterGainCentiDb)
    }

    @Test
    fun `settings are kept for each headset`() {
        val prefs = FakePreferences()
        val store = SoundSettingsStore(prefs, FakePreferences())
        val settings = SoundSettings(ToneSetting(3, -2, 6), true, mapOf(NoiseMode.ANC to "Night"))
        store.save("AA:BB", settings)
        assertEquals(settings, store.load("AA:BB"))
        assertEquals(SoundSettings(), store.load("CC:DD"))
        prefs.values.forEach { (key, value) -> assertTrue(key, SoundSettingsStore.accepts(key, value!!)) }
        assertFalse(SoundSettingsStore.accepts("AA:BB.bass", "3"))
        store.save("AA:BB", SoundSettings())
        assertEquals(SoundSettings(), store.load("AA:BB"))
    }
}
