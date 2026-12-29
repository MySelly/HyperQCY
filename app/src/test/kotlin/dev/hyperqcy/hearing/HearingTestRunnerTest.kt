package dev.hyperqcy.hearing

import dev.hyperqcy.protocol.HearingTone
import kotlin.math.abs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HearingTestRunnerTest {
    private class Setup(val problem: HearingProblem? = null) : HearingSetup {
        val calls = mutableListOf<String>()
        override val model = "QCY H3S"
        override suspend fun prepare(): HearingProblem? {
            calls += "prepare"
            return problem
        }

        override suspend fun restore() {
            calls += "restore"
        }
    }

    private val setup = Setup()
    private lateinit var runner: HearingTestRunner

    private fun TestScope.runner(setup: HearingSetup = this@HearingTestRunnerTest.setup, play: suspend (HearingTone) -> Unit) {
        runner = HearingTestRunner(this, setup, play)
    }

    @Test
    fun `an ear that hears less treble gets more of it`() = runTest {
        runner { tone ->
            delay(500)
            if (tone.levelDb >= if (tone.frequencyHz >= 6_000) -40 else -55) runner.heard()
        }
        runner.start()
        advanceUntilIdle()
        val state = runner.state.value
        assertFalse(state.running)
        assertNull(state.problem)
        val gains = checkNotNull(state.result).bands
        assertTrue(gains.last().gainCentiDb > gains.first().gainCentiDb)
        assertEquals(listOf("prepare", "restore"), setup.calls)
    }

    @Test
    fun `an answer counts shortly after the tone but not in the pause`() = runTest {
        var tones = 0
        runner {
            tones++
            delay(900)
        }
        runner.start()
        runCurrent()
        runner.heard()
        val first = runner.state.value.test
        while (tones == 0) testScheduler.advanceTimeBy(100)
        testScheduler.advanceTimeBy(1_000)
        assertEquals("the early press was not an answer", first, runner.state.value.test)
        runner.heard()
        testScheduler.advanceTimeBy(700)
        assertEquals(first.heard(), runner.state.value.test)
        runner.stop()
        advanceUntilIdle()
    }

    @Test
    fun `stopping puts the headset back, and a new test waits for that`() = runTest {
        runner { awaitCancellation() }
        runner.start()
        testScheduler.advanceTimeBy(3_000)
        runner.stop()
        assertEquals(HearingState(), runner.state.value)
        runner.start()
        testScheduler.advanceTimeBy(3_000)
        assertEquals(listOf("prepare", "restore", "prepare"), setup.calls)
        assertTrue(runner.state.value.running)
        runner.stop()
        advanceUntilIdle()
        assertEquals("restore", setup.calls.last())
    }

    @Test
    fun `problems are told and end the test`() = runTest {
        val spatial = Setup(HearingProblem.SPATIAL_SOUND)
        runner(spatial) { error("not reached") }
        runner.start()
        advanceUntilIdle()
        assertEquals(HearingProblem.SPATIAL_SOUND, runner.state.value.problem)

        runner { error("no audio track") }
        runner.start()
        advanceUntilIdle()
        assertEquals(HearingProblem.NO_SOUND, runner.state.value.problem)
        assertFalse(runner.state.value.running)
        assertEquals("restore", setup.calls.last())
    }

    @Test
    fun `the beeps start and end softly and never pass their level`() {
        val samples = toneSamples(HearingTone(1_000, -20))
        assertNotNull(samples)
        assertEquals(0f, samples.first(), 1e-4f)
        assertEquals(0f, samples.last(), 1e-3f)
        assertEquals(0.1f, samples.maxOf { abs(it) }, 0.002f)
        assertEquals("a gap between the two", 0f, samples[48 * 375], 0f)
    }
}
