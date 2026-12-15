package dev.hyperqcy.protocol.autoeq

import dev.hyperqcy.protocol.ClassicEqualizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AutoEqTest {

    private val sample = """
        Preamp: -6.6 dB
        Filter 1: ON LSC Fc 105 Hz Gain -4.1 dB Q 0.70
        Filter 2: ON PK Fc 137 Hz Gain -4.5 dB Q 0.71
        Filter 3: ON PK Fc 7261 Hz Gain 4.2 dB Q 0.18
        Filter 4: OFF PK Fc 1880 Hz Gain 0.0 dB Q 2.36
    """.trimIndent()

    @Test
    fun `parses preamp, filters and skips disabled ones`() {
        val profile = AutoEq.parse("QCY G1", "Regan Cipher", sample)!!
        assertNotNull(profile)
        assertEquals(-6.6, profile.preampDb, 1e-9)
        assertEquals(3, profile.filters.size)
        assertEquals(AutoEqFilterType.LOW_SHELF, profile.filters[0].type)
        assertEquals(137.0, profile.filters[1].frequencyHz, 1e-9)
    }

    @Test
    fun `rejects text without filters`() {
        assertTrue(AutoEq.parse("x", "y", "Preamp: 0 dB") == null)
    }

    @Test
    fun `peaking filter reaches its gain at its centre`() {
        val filter = AutoEqFilter(AutoEqFilterType.PEAKING, 1_000.0, 6.0, 1.0)

        assertEquals(6.0, AutoEq.filterResponseDb(filter, 1_000.0), 0.02)
        assertTrue(abs(AutoEq.filterResponseDb(filter, 20.0)) < 0.2)
        assertTrue(abs(AutoEq.filterResponseDb(filter, 20_000.0)) < 0.2)
    }

    @Test
    fun `low shelf lifts the bass only`() {
        val filter = AutoEqFilter(AutoEqFilterType.LOW_SHELF, 105.0, 6.0, 0.70)

        assertEquals(6.0, AutoEq.filterResponseDb(filter, 20.0), 0.3)
        assertTrue(abs(AutoEq.filterResponseDb(filter, 5_000.0)) < 0.3)
    }

    @Test
    fun `high shelf lifts the treble only`() {
        val filter = AutoEqFilter(AutoEqFilterType.HIGH_SHELF, 10_000.0, 6.0, 0.70)

        assertEquals(6.0, AutoEq.filterResponseDb(filter, 20_000.0), 0.5)
        assertTrue(abs(AutoEq.filterResponseDb(filter, 200.0)) < 0.3)
    }

    @Test
    fun `low and high pass filters cut on the far side`() {
        val lowPass = AutoEqFilter(AutoEqFilterType.LOW_PASS, 1_000.0, 0.0, 0.707)
        val highPass = AutoEqFilter(AutoEqFilterType.HIGH_PASS, 1_000.0, 0.0, 0.707)

        assertTrue(abs(AutoEq.filterResponseDb(lowPass, 100.0)) < 1.0)
        assertTrue(AutoEq.filterResponseDb(lowPass, 18_000.0) < -20.0)
        assertTrue(abs(AutoEq.filterResponseDb(highPass, 18_000.0)) < 1.0)
        assertTrue(AutoEq.filterResponseDb(highPass, 30.0) < -20.0)
    }

    @Test
    fun `fit respects the graphic equaliser range and keeps the shape`() {
        val profile = AutoEqProfile(
            name = "QCY test",
            source = "unit test",
            preampDb = -5.0,
            filters = listOf(
                AutoEqFilter(AutoEqFilterType.LOW_SHELF, 105.0, 12.0, 0.7),
                AutoEqFilter(AutoEqFilterType.PEAKING, 2_000.0, 10.0, 1.0),
            ),
        )

        val gains = AutoEq.bandGains(profile)

        assertEquals(ClassicEqualizer.BAND_COUNT, gains.size)
        assertTrue(gains.all { abs(it) <= ClassicEqualizer.GAIN_LIMIT_DB })
        // The loudest fitted band is shifted to the limit instead of being clipped flat.
        assertEquals(ClassicEqualizer.GAIN_LIMIT_DB, gains.max())
    }

    @Test
    fun `centidecibel fit stays inside the parametric range`() {
        val profile = AutoEqProfile(
            name = "QCY test",
            source = "unit test",
            preampDb = 0.0,
            filters = listOf(AutoEqFilter(AutoEqFilterType.PEAKING, 1_000.0, 20.0, 1.0)),
        )

        val gains = AutoEq.bandGainsCentiDb(profile, listOf(500, 1_000, 2_000))

        assertTrue(gains.all { abs(it) <= 1_270 })
        assertEquals(1_270, gains[1])
    }

    @Test
    fun `model key matches the connected headset`() {
        val h3 = AutoEqProfile("QCY H3 (ANC on)", "x", 0.0, emptyList())

        assertEquals("h3", h3.modelKey)
        assertEquals("h3", AutoEqProfile("QCY H3", "x", 0.0, emptyList()).modelKey)
    }

    @Test
    fun `bundled profiles parse and are uniquely named`() {
        val profiles = QcyAutoEqProfiles.profiles

        assertTrue(profiles.size >= 20)
        assertEquals(profiles.size, profiles.map { it.name }.distinct().size)
        profiles.forEach { profile ->
            assertTrue("${profile.name} has no filters", profile.filters.isNotEmpty())
            assertTrue(
                "${profile.name} must be a QCY model",
                profile.name.startsWith("QCY "),
            )
        }
    }
}
