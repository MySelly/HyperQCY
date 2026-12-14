package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Touch check (APK `TouchCheckActivity`, cmd 13 / `TestModeDataBean`). */
class TouchTestTest {

    @Test
    fun `test mode command is one-two on cmd 13`() {
        val on = TouchTest.command(true)
        assertEquals(QcyCommandId.TEST_MODE, on.id)
        assertArrayEquals(byteArrayOf(1), on.payload)

        val off = TouchTest.command(false)
        assertEquals(QcyCommandId.TEST_MODE, off.id)
        assertArrayEquals(byteArrayOf(2), off.payload)
    }

    @Test
    fun `report decodes the single byte`() {
        assertEquals(TouchTest.REPORT_ON, TouchTest.decodeReport(byteArrayOf(1)))
        assertEquals(TouchTest.REPORT_OFF, TouchTest.decodeReport(byteArrayOf(2)))
        assertEquals(7, TouchTest.decodeReport(byteArrayOf(7)))
        // Unsigned read: a high-bit id is never negative.
        assertEquals(0x81, TouchTest.decodeReport(byteArrayOf(0x81.toByte())))
    }

    @Test
    fun `report rejects an empty payload`() {
        assertNull(TouchTest.decodeReport(byteArrayOf()))
    }

    @Test
    fun `gesture table covers the apk funcnames from 3 to 12`() {
        assertEquals((3..12).toList(), TouchTest.gestureIds)
        assertEquals("Left tap", TouchTest.gestureLabel(3))
        assertEquals("Right tap", TouchTest.gestureLabel(4))
        assertEquals("Left quadruple tap", TouchTest.gestureLabel(9))
        assertEquals("Right long press", TouchTest.gestureLabel(12))
    }

    @Test
    fun `ids outside the table have no label`() {
        assertNull(TouchTest.gestureLabel(TouchTest.REPORT_ON))
        assertNull(TouchTest.gestureLabel(TouchTest.REPORT_OFF))
        assertNull(TouchTest.gestureLabel(13))
        assertNull(TouchTest.gestureLabel(0))
    }

    @Test
    fun `idle timeout matches the apk sixty seconds`() {
        assertEquals(60_000L, TouchTest.IDLE_TIMEOUT_MILLIS)
    }
}
