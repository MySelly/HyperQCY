package dev.hyperqcy.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryTest {

    @Test
    fun `decodes percentage and charging flags`() {
        val status = BatteryStatus.decode(
            byteArrayOf(
                80,
                (40 or 0x80).toByte(),
                100,
            ),
        )

        assertEquals(
            BatteryStatus(
                leftPercent = 80,
                rightPercent = 40,
                casePercent = 100,
                leftCharging = false,
                rightCharging = true,
                caseCharging = false,
            ),
            status,
        )
    }

    @Test
    fun `rejects a short notification`() {
        assertNull(BatteryStatus.decode(byteArrayOf(80, 40)))
    }

    @Test
    fun `charge bit is not part of the percentage`() {
        val status = BatteryStatus.decode(byteArrayOf(-1, -1, -1))!!

        assertEquals(127, status.leftPercent)
        assertTrue(status.leftCharging)
        assertFalse(BatteryStatus.decode(byteArrayOf(0, 0, 0))!!.leftCharging)
    }

    @Test
    fun `single-cell headphones collapse to one aggregate level`() {
        val leftOnly = BatteryStatus(10, 0, 0, false, false, false)
        val rightOnly = BatteryStatus(0, 10, 0, false, false, false)

        assertEquals(10, leftOnly.singleCell().leftPercent)
        assertTrue(leftOnly.singleCell().isAggregate)
        assertEquals(10, rightOnly.singleCell().leftPercent)
        assertTrue(rightOnly.singleCell().isAggregate)
    }
}
