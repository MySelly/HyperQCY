package dev.hyperqcy.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class HearingTestTest {
    /** Runs the whole test for someone who hears each tone from [threshold] upwards. */
    private fun run(threshold: (Int) -> Int): HearingTest {
        var test = HearingTest()
        var steps = 0
        while (!test.finished) {
            val tone = test.tone!!
            assertTrue(tone.levelDb in HearingTest.FLOOR_DB..HearingTest.CEILING_DB)
            test = if (tone.levelDb >= threshold(tone.frequencyHz)) test.heard() else test.notHeard()
            assertTrue(++steps < 500)
        }
        return test
    }

    private val normal = mapOf(125 to 22, 250 to 11, 500 to 4, 1_000 to 2, 2_000 to -1, 4_000 to -5, 8_000 to 13, 12_500 to 12)

    @Test
    fun `the threshold is found within a fine step`() {
        val test = run { -60 + normal.getValue(it) }
        for ((hz, level) in test.thresholds) assertTrue(level - (-60 + normal.getValue(hz)) in 0 until HearingTest.FINE_STEP_DB)
        assertTrue(test.inaudible.isEmpty())
    }

    @Test
    fun `average ears get an almost flat curve`() {
        val curve = run { -60 + normal.getValue(it) }.toCurve("QCY H3S")!!
        assertEquals(10, curve.bands.size)
        assertTrue(curve.bands.all { abs(it.gainCentiDb) <= 100 })
    }

    @Test
    fun `half of what is missing in the highs is given back, within the limit`() {
        val curve = run { -60 + normal.getValue(it) + if (it >= 8_000) 10 else 0 }.toCurve()!!
        val by = curve.bands.associate { it.frequencyHz to it.gainCentiDb }
        assertTrue(by.getValue(8_000) - by.getValue(1_000) in 400..600)
        val severe = run { if (it >= 4_000) 0 else -70 }
        assertEquals(setOf(4_000, 8_000, 12_500), severe.inaudible)
        assertTrue(severe.toCurve()!!.bands.all { it.gainCentiDb in -600..600 })
    }

    @Test
    fun `an unfinished test has no curve`() {
        assertNull(HearingTest().heard().toCurve())
    }
}
