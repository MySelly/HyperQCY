package dev.hyperqcy.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QcyAdvertisementTest {

    private fun advertisement(
        vendorId: Int = 0x4D17,
        left: Int = 80,
        right: Int = 40,
        case: Int = 100,
    ): ByteArray {
        val data = ByteArray(24)
        data[0] = (vendorId shr 8).toByte()
        data[1] = vendorId.toByte()
        data[5] = left.toByte()
        data[6] = right.toByte()
        data[7] = case.toByte()
        return data
    }

    @Test
    fun `reads vendor id and battery levels`() {
        val parsed = QcyAdvertisement.parse(advertisement())!!

        assertEquals(0x4D17, parsed.vendorId)
        assertEquals(80, parsed.left.percent)
        assertEquals(40, parsed.right.percent)
        assertEquals(100, parsed.case.percent)
    }

    @Test
    fun `charging flag is the top bit`() {
        val parsed = QcyAdvertisement.parse(advertisement(left = 0x80 or 55))!!

        assertTrue(parsed.left.charging)
        assertEquals(55, parsed.left.percent)
        assertFalse(parsed.right.charging)
    }

    @Test
    fun `charging requires a plausible percentage`() {
        val parsed = QcyAdvertisement.parse(advertisement(left = 0x80 or 0))!!

        assertFalse(parsed.left.charging)
        assertEquals(0, parsed.left.percent)
    }

    @Test
    fun `detects the jieli family`() {
        assertEquals(QcyFamily.JIELI, QcyAdvertisement.parse(advertisement(vendorId = 0x4D72))!!.family)
        assertEquals(QcyFamily.JIELI, QcyAdvertisement.parse(advertisement(vendorId = 512))!!.family)
        assertFalse(QcyFamily.JIELI.usesA001)
    }

    @Test
    fun `qualcomm family is detected`() {
        val parsed = QcyAdvertisement.parse(advertisement(vendorId = 0x4D17))!!

        assertEquals(QcyFamily.QUALCOMM, parsed.family)
        assertTrue(parsed.family.usesA001)
    }

    @Test
    fun `unknown vendor falls through to the a001 stack`() {
        val parsed = QcyAdvertisement.parse(advertisement(vendorId = 0x4D07))!!

        assertEquals(QcyFamily.OTHER, parsed.family)
        assertTrue(parsed.family.usesA001)
    }

    @Test
    fun `uses the alternate company id when present`() {
        val parsed = QcyAdvertisement.parse(
            mapOf(QcyAdvertisement.COMPANY_ID_ALT to advertisement()),
        )

        assertEquals(0x4D17, parsed?.vendorId)
    }

    @Test
    fun `ignores short broadcasts`() {
        assertNull(QcyAdvertisement.parse(ByteArray(8)))
        assertNull(QcyAdvertisement.parse(emptyMap()))
    }
}
