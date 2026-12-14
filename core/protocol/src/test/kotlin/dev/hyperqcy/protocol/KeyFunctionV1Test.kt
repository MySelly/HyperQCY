package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

/** Legacy per-key button transport (`EarphoneKey.getEventIDFromUUIDV1`). */
class KeyFunctionV1Test {

    @Test
    fun `event ids map to the apk v1 characteristics`() {
        assertEquals((1..10).toList(), KeyFunctionV1.eventIds)
        assertEquals(
            UUID.fromString("00000001-0000-1000-8000-00805f9b34fb"),
            KeyFunctionV1.characteristic(1),
        )
        assertEquals(
            UUID.fromString("0000000A-0000-1000-8000-00805f9b34fb"),
            KeyFunctionV1.characteristic(10),
        )
        assertEquals(
            UUID.fromString("00000007-0000-1000-8000-00805f9b34fb"),
            KeyFunctionV1.characteristic(7),
        )
    }

    @Test
    fun `characteristics outside one to ten have no mapping`() {
        assertNull(KeyFunctionV1.characteristic(0))
        assertNull(KeyFunctionV1.characteristic(11))
        assertNull(KeyFunctionV1.characteristic(-1))
    }

    @Test
    fun `characteristic resolves back to its event id`() {
        assertEquals(1, KeyFunctionV1.eventId(KeyFunctionV1.characteristic(1)!!))
        assertEquals(10, KeyFunctionV1.eventId(KeyFunctionV1.characteristic(10)!!))
        assertNull(KeyFunctionV1.eventId(QcyUuids.BUTTON))
        assertNull(KeyFunctionV1.eventId(QcyUuids.FUNCTION_V1))
    }

    @Test
    fun `encode is the single function byte`() {
        assertArrayEquals(byteArrayOf(0), KeyFunctionV1.encode(TouchAction.NONE.wireId))
        assertArrayEquals(byteArrayOf(1), KeyFunctionV1.encode(TouchAction.PLAY_PAUSE.wireId))
        assertArrayEquals(byteArrayOf(13), KeyFunctionV1.encode(TouchAction.EQ_TOGGLE.wireId))
    }

    @Test
    fun `encode rejects out of range ids`() {
        runCatching { KeyFunctionV1.encode(0x100) }.let { assert(it.isFailure) }
        runCatching { KeyFunctionV1.encode(-1) }.let { assert(it.isFailure) }
    }

    @Test
    fun `decode takes the unsigned first byte and ignores any tail`() {
        assertEquals(0, KeyFunctionV1.decode(byteArrayOf(0)))
        assertEquals(13, KeyFunctionV1.decode(byteArrayOf(13, 99)))
        assertEquals(0x81, KeyFunctionV1.decode(byteArrayOf(0x81.toByte())))
        assertNull(KeyFunctionV1.decode(byteArrayOf()))
    }

    @Test
    fun `writable pairs keep only mapped gestures in order`() {
        val settings = TouchSettings(
            mapOf(
                TouchGesture.RIGHT_LONG.wireId to TouchAction.PLAY_PAUSE.wireId,
                0x42 to TouchAction.NEXT.wireId, // a device-specific key with no v1 char
                TouchGesture.LEFT_SINGLE.wireId to TouchAction.VOLUME_UP.wireId,
            ),
        )
        assertEquals(
            listOf(1 to TouchAction.VOLUME_UP.wireId, 10 to TouchAction.PLAY_PAUSE.wireId),
            KeyFunctionV1.writablePairs(settings),
        )
    }
}
