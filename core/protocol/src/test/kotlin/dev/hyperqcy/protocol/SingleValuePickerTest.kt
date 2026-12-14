package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Panel type-117 single-value picker (APK `AIPickingActivity` / `AIPickJson` over
 * `SingleDataBean`). The command id and the option names are server panel JSON; this
 * covers the wire shape only.
 */
class SingleValuePickerTest {

    @Test
    fun `encode writes the switch then the index`() {
        assertArrayEquals(byteArrayOf(1, 3), SingleValuePicker(enabled = true, index = 3).encode())
        assertArrayEquals(byteArrayOf(0, 3), SingleValuePicker(enabled = false, index = 3).encode())
    }

    @Test
    fun `encode clamps the index to one byte`() {
        assertArrayEquals(byteArrayOf(1, 0xFF.toByte()), SingleValuePicker(true, 300).encode())
        assertArrayEquals(byteArrayOf(1, 0), SingleValuePicker(true, -1).encode())
    }

    @Test
    fun `decode reads the two byte single data bean form`() {
        // SingleDataBean: value = low | high << 8, so low is the switch and high the index.
        val decoded = requireNotNull(SingleValuePicker.decode(byteArrayOf(1, 2)))
        assertTrue(decoded.enabled)
        assertEquals(2, decoded.index)

        val off = requireNotNull(SingleValuePicker.decode(byteArrayOf(0, 5)))
        assertFalse(off.enabled)
        assertEquals(5, off.index)
    }

    @Test
    fun `decode only treats exactly one as on`() {
        // The APK tests `value & 0xFF == 1`; 2 is not "on".
        assertFalse(requireNotNull(SingleValuePicker.decode(byteArrayOf(2))).enabled)
        assertTrue(requireNotNull(SingleValuePicker.decode(byteArrayOf(1))).enabled)
    }

    @Test
    fun `decode accepts the one byte form with no index`() {
        val decoded = requireNotNull(SingleValuePicker.decode(byteArrayOf(0x81.toByte())))
        assertFalse(decoded.enabled)
        assertEquals(0, decoded.index)
    }

    @Test
    fun `decode rejects empty and payloads longer than a single value`() {
        assertNull(SingleValuePicker.decode(byteArrayOf()))
        // DataBean only builds a SingleDataBean when the payload is at most two bytes.
        assertNull(SingleValuePicker.decode(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `round trips through encode`() {
        val picker = SingleValuePicker(enabled = true, index = 7)
        assertEquals(picker, SingleValuePicker.decode(picker.encode()))
    }

    @Test
    fun `command targets the given id`() {
        val command = SingleValuePicker(true, 4).toCommand(QcyCommandId.AI)
        assertEquals(QcyCommandId.AI, command.id)
        assertArrayEquals(byteArrayOf(1, 4), command.payload)
        assertEquals(67, QcyCommandId.AI)
    }
}
