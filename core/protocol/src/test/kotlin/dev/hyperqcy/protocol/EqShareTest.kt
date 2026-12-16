package dev.hyperqcy.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EqShareTest {

    private fun parametric(): SharedEq = SharedEq(
        model = "QCY H3S",
        kind = EqShareKind.PARAMETRIC,
        masterGainCentiDb = -400,
        bands = listOf(
            SharedEqBand(30, -1700, 60, 0),
            SharedEqBand(170, 200, 100, 2),
            SharedEqBand(11000, 150, 200, 3),
        ),
    )

    @Test
    fun `parametric code round trips the curve only`() {
        val original = parametric()
        val code = EqShareCode.export(original)

        assertTrue(code.startsWith("HQE1-"))
        val parsed = EqShareCode.parse("My EQ: $code")
        assertNotNull(parsed)
        assertEquals(original, parsed)
    }

    @Test
    fun `graphic code round trips ten classic gains`() {
        val gains = listOf(4, 4, 3, 1, 0, -2, -3, 2, 5, 0)
        val original = SharedEq.fromClassicGains(gains, "QCY-T13 ANC")
        val parsed = EqShareCode.parse(EqShareCode.export(original))

        assertEquals(original, parsed)
        assertEquals(gains, parsed!!.classicGains(limitDb = 6))
    }

    @Test
    fun `invalid codes are rejected`() {
        assertNull(EqShareCode.parse(""))
        assertNull(EqShareCode.parse("HQE1-not-base64!"))
        assertNull(EqShareCode.parse("HQC1-AAAA"))
    }

    @Test
    fun `graphic shares convert to parametric bands`() {
        val shared = SharedEq.fromClassicGains(listOf(6, 4, 2, 0, 0, 0, 0, 0, 0, 0), "QCY-T13 ANC")
        val bands = shared.parametricBands(limitCentiDb = 600)

        assertEquals(10, bands.size)
        assertEquals(600, bands[0].gainCentiDb)
        assertEquals(400, bands[1].gainCentiDb)
        assertEquals(2, bands[0].type)
    }

    @Test
    fun `parametric shares convert to classic gains within the limit`() {
        val shared = parametric()
        val gains = shared.classicGains(limitDb = 6)

        assertEquals(10, gains.size)
        assertTrue(gains.all { it in -6..6 })
        // The -4 dB master gain brings the 30 Hz high-pass and the +2 dB peak well inside range.
        assertEquals(-6, gains[0])
    }
}
