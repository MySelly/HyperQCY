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
}
