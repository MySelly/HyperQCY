package dev.hyperqcy.automation

import dev.hyperqcy.FakePreferences
import dev.hyperqcy.protocol.NoiseMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SituationEngineTest {
    private class Headset(var mode: NoiseMode? = NoiseMode.ANC) : NoiseControl {
        var refuses = false
        var writes = 0

        override fun noiseMode() = mode
        override suspend fun setNoiseMode(mode: NoiseMode) {
            if (refuses) error("refused")
            writes++
            this.mode = mode
        }
    }

    private val headset = Headset()
    private val engine = SituationEngine(headset)
    private val both = SituationSettings(callMode = NoiseMode.OFF, followMotion = true)

    @Test
    fun `a call sets its mode and gives the old one back`() = runTest {
        engine.onSettings(both)
        engine.onCall(true)
        assertEquals(NoiseMode.OFF, headset.mode)
        engine.onCall(false)
        assertEquals(NoiseMode.ANC, headset.mode)
    }

    @Test
    fun `a mode chosen during the call stays`() = runTest {
        engine.onSettings(both)
        engine.onCall(true)
        headset.mode = NoiseMode.TRANSPARENCY
        engine.onCall(false)
        assertEquals(NoiseMode.TRANSPARENCY, headset.mode)
        // The next call starts from there.
        engine.onCall(true)
        engine.onCall(false)
        assertEquals(NoiseMode.TRANSPARENCY, headset.mode)
    }

    @Test
    fun `a call on a walk goes back to the walk and then to the start`() = runTest {
        engine.onSettings(both)
        engine.onWalking(true)
        assertEquals(NoiseMode.TRANSPARENCY, headset.mode)
        engine.onCall(true)
        assertEquals(NoiseMode.OFF, headset.mode)
        engine.onCall(false)
        assertEquals(NoiseMode.TRANSPARENCY, headset.mode)
        engine.onWalking(false)
        assertEquals(NoiseMode.ANC, headset.mode)
    }

    @Test
    fun `sitting down can have a mode of its own`() = runTest {
        headset.mode = NoiseMode.OFF
        engine.onSettings(both.copy(stillMode = NoiseMode.ANC))
        engine.onWalking(false)
        assertEquals("sitting since the start is not a change", NoiseMode.OFF, headset.mode)
        engine.onWalking(true)
        engine.onWalking(false)
        assertEquals(NoiseMode.ANC, headset.mode)
    }

    @Test
    fun `nothing is written while both are off`() = runTest {
        engine.onSettings(SituationSettings())
        engine.onCall(true)
        engine.onCall(false)
        assertEquals(0, headset.writes)
    }

    @Test
    fun `switching it off on a walk gives the mode back`() = runTest {
        engine.onSettings(both)
        engine.onWalking(true)
        engine.onSettings(both.copy(followMotion = false))
        assertEquals(NoiseMode.ANC, headset.mode)
    }

    @Test
    fun `what a dropped headset refused is sent after the reconnect`() = runTest {
        engine.onSettings(both)
        headset.refuses = true
        engine.onCall(true)
        assertEquals(NoiseMode.ANC, headset.mode)
        headset.refuses = false
        engine.onConnected()
        assertEquals(NoiseMode.OFF, headset.mode)
        engine.onCall(false)
        assertEquals(NoiseMode.ANC, headset.mode)
    }

    @Test
    fun `settings survive a restart`() {
        val prefs = FakePreferences()
        val settings = SituationSettings(NoiseMode.TRANSPARENCY, true, NoiseMode.OFF, NoiseMode.ANC)
        SituationSettings.save(prefs, settings)
        assertEquals(settings, SituationSettings.load(prefs))
        prefs.values.forEach { (key, value) -> assertTrue(key, SituationSettings.accepts(key, value!!)) }
        SituationSettings.save(prefs, SituationSettings())
        assertEquals(SituationSettings(), SituationSettings.load(prefs))
    }
}

class WalkDetectorTest {
    private val detector = WalkDetector()

    private fun steps(count: Int, from: Long, every: Long = 600): Long {
        repeat(count) { detector.onStep(from + it * every) }
        return from + (count - 1) * every
    }

    @Test
    fun `a few steps are not a walk`() {
        steps(9, from = 0)
        assertFalse(detector.walking)
        steps(9, from = 60_000)
        assertFalse(detector.walking)
    }

    @Test
    fun `a red light does not end the walk, a minute of sitting does`() {
        val last = steps(10, from = 0)
        assertTrue(detector.walking)
        assertTrue(detector.onTime(last + 40_000))
        assertFalse(detector.onTime(last + 60_000))
        assertFalse("old steps are forgotten", detector.onStep(last + 61_000))
    }
}
