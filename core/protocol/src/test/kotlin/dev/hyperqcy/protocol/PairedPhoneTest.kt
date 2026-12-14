package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Paired-phone list and actions (cmd 77) — the APK's `PairPhoneBeanList` length-
 * prefixed report walk and `setPhoneBTAction` write body, panel type 113.
 */
class PairedPhoneTest {

    // --- writes ---

    @Test
    fun `connect writes action one and the six mac bytes`() {
        val command = PairedPhone.connectCommand("AA:BB:CC:DD:EE:FF")
        assertEquals(QcyCommandId.PHONE_INFO, command.id)
        assertArrayEquals(
            byteArrayOf(
                1,
                0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(),
                0xDD.toByte(), 0xEE.toByte(), 0xFF.toByte(),
            ),
            command.payload,
        )
    }

    @Test
    fun `delete writes action two and disconnect writes action three`() {
        assertArrayEquals(
            byteArrayOf(2, 1, 2, 3, 4, 5, 6),
            PairedPhone.deleteCommand("01:02:03:04:05:06").payload,
        )
        assertArrayEquals(
            byteArrayOf(3, 1, 2, 3, 4, 5, 6),
            PairedPhone.disconnectCommand("01:02:03:04:05:06").payload,
        )
    }

    @Test
    fun `write payloads are seven bytes`() {
        assertEquals(7, PairedPhone.connectCommand("00:00:00:00:00:01").payload.size)
        assertEquals(7, PairedPhone.deleteCommand("00:00:00:00:00:01").payload.size)
        assertEquals(7, PairedPhone.disconnectCommand("00:00:00:00:00:01").payload.size)
    }

    @Test
    fun `settings commands forward the phone action builders`() {
        val mac = "11:22:33:44:55:66"
        assertArrayEquals(PairedPhone.connectCommand(mac).payload, SettingsCommands.connectPhone(mac).payload)
        assertArrayEquals(PairedPhone.deleteCommand(mac).payload, SettingsCommands.deletePhone(mac).payload)
        assertArrayEquals(PairedPhone.disconnectCommand(mac).payload, SettingsCommands.disconnectPhone(mac).payload)
        assertArrayEquals(
            PairedPhone.actionCommand(PairedPhone.Action.CONNECT, mac).payload,
            SettingsCommands.phoneAction(PairedPhone.Action.CONNECT, mac).payload,
        )
    }

    @Test
    fun `action command on a phone targets its own mac`() {
        val phone = PairedPhone(status = 1, mac = "0A:0B:0C:0D:0E:0F", name = "Pixel")
        assertArrayEquals(
            PairedPhone.connectCommand(phone.mac).payload,
            phone.toActionCommand(PairedPhone.Action.CONNECT).payload,
        )
    }

    @Test
    fun `encode mac accepts colons dashes and bare hex`() {
        assertArrayEquals(
            PairedPhone.encodeMac("AA:BB:CC:DD:EE:FF"),
            PairedPhone.encodeMac("AA-BB-CC-DD-EE-FF"),
        )
        assertArrayEquals(
            PairedPhone.encodeMac("aabbccddeeff"),
            PairedPhone.encodeMac("AA:BB:CC:DD:EE:FF"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `encode mac rejects a short address`() {
        PairedPhone.encodeMac("AA:BB:CC")
    }

    // --- reports ---

    @Test
    fun `decode list walks length prefixed records from index one`() {
        // [count, len, status, mac(6), name, 0] then [len, status, mac(6)]
        val payload = byteArrayOf(
            2,
            10, 2, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 'P'.code.toByte(), '1'.code.toByte(), 0,
            7, 1, 0x77, 0x66, 0x55, 0x44, 0x33, 0x22,
        )
        val phones = PairedPhone.decodeList(payload)
        assertEquals(2, phones.size)
        assertEquals(PairedPhone(status = 2, mac = "11:22:33:44:55:66", name = "P1"), phones[0])
        assertEquals(PairedPhone(status = 1, mac = "77:66:55:44:33:22", name = ""), phones[1])
    }

    @Test
    fun `decode list accepts a count only body as empty`() {
        assertTrue(PairedPhone.decodeList(byteArrayOf(0)).isEmpty())
        assertTrue(PairedPhone.decodeList(byteArrayOf()).isEmpty())
    }

    @Test
    fun `decode list ignores a trailing partial record`() {
        val payload = byteArrayOf(
            1,
            10, 1, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 'A'.code.toByte(), 0,
            9, 1, 0x77, // truncated: len says 9 but only 3 bytes follow
        )
        val phones = PairedPhone.decodeList(payload)
        assertEquals(1, phones.size)
        assertEquals("11:22:33:44:55:66", phones[0].mac)
    }

    @Test
    fun `decode list skips records too short to hold a mac`() {
        val payload = byteArrayOf(
            2,
            3, 1, 2, 3,
            7, 1, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66,
        )
        val phones = PairedPhone.decodeList(payload)
        assertEquals(1, phones.size)
        assertEquals("11:22:33:44:55:66", phones[0].mac)
    }

    @Test
    fun `decode list splits linked statuses two and three from the rest`() {
        val payload = byteArrayOf(
            4,
            7, 2, 1, 0, 0, 0, 0, 1,
            7, 3, 1, 0, 0, 0, 0, 2,
            7, 1, 1, 0, 0, 0, 0, 3,
            7, 0, 1, 0, 0, 0, 0, 4,
        )
        val phones = PairedPhone.decodeList(payload)
        assertEquals(4, phones.size)
        assertTrue(phones[0].isConnected)
        assertTrue(phones[1].isConnected)
        assertFalse(phones[2].isConnected)
        assertTrue(phones[2].isAvailable)
        assertFalse(phones[3].isConnected)
        assertFalse(phones[3].isAvailable)
    }

    @Test
    fun `name runs to the first nul or the end of the record`() {
        val withNul = PairedPhone.decodeRecord(
            byteArrayOf(1, 1, 2, 3, 4, 5, 6, 'H'.code.toByte(), 'i'.code.toByte(), 0, 'X'.code.toByte()),
        )
        assertEquals("Hi", withNul.name)

        val unterminated = PairedPhone.decodeRecord(
            byteArrayOf(1, 1, 2, 3, 4, 5, 6, 'H'.code.toByte(), 'i'.code.toByte()),
        )
        assertEquals("Hi", unterminated.name)
    }

    @Test
    fun `display name falls back to the mac when the name is blank`() {
        assertEquals("Pixel", PairedPhone(1, "01:02:03:04:05:06", "Pixel").displayName())
        assertEquals("01:02:03:04:05:06", PairedPhone(1, "01:02:03:04:05:06", "  ").displayName())
    }

    @Test
    fun `format mac is uppercase colon separated`() {
        assertEquals("01:02:03:04:05:06", PairedPhone.formatMac(byteArrayOf(1, 2, 3, 4, 5, 6)))
    }

    @Test
    fun `connect status four is local only`() {
        val phone = PairedPhone(status = 4, mac = "00:00:00:00:00:00", name = "")
        assertTrue(phone.isConnecting)
        assertFalse(phone.isConnected)
        assertFalse(phone.isAvailable)
    }

    @Test
    fun `max connected matches the apk dialog threshold`() {
        assertEquals(3, PairedPhone.MAX_CONNECTED)
        assertTrue(PairedPhone.isLinkedStatus(2))
        assertTrue(PairedPhone.isLinkedStatus(3))
        assertFalse(PairedPhone.isLinkedStatus(1))
    }

    // --- phone status pushes (cmd 79) ---

    @Test
    fun `phone action status decodes mac and status`() {
        val status = requireNotNull(
            PhoneActionStatus.decode(byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 4)),
        )
        assertEquals("11:22:33:44:55:66", status.mac)
        assertEquals(4, status.status)
        assertTrue(status.isMaxReached)
        assertFalse(status.isSuccess)
    }

    @Test
    fun `phone action status rejects a short body`() {
        assertNull(PhoneActionStatus.decode(byteArrayOf(1, 2, 3)))
        assertNull(PhoneActionStatus.decode(byteArrayOf()))
    }

    @Test
    fun `phone action status groups the apk outcome codes`() {
        val ok = PhoneActionStatus("00:00:00:00:00:00", 1)
        assertTrue(ok.isSuccess)
        assertFalse(ok.isFailure)

        val fail = PhoneActionStatus("00:00:00:00:00:00", 9)
        assertTrue(fail.isFailure)
        assertFalse(fail.isRetryable)

        val soft = PhoneActionStatus("00:00:00:00:00:00", 2)
        assertTrue(soft.isFailure)
        assertTrue(soft.isRetryable)

        val busy = PhoneActionStatus("00:00:00:00:00:00", 6)
        assertTrue(busy.isBusy)

        val ignored = PhoneActionStatus("00:00:00:00:00:00", 7)
        assertFalse(ignored.isSuccess)
        assertFalse(ignored.isFailure)
    }

    // --- ids ---

    @Test
    fun `refresh commands include paired phones`() {
        assertTrue(QcyCommandId.PHONE_INFO in QcyCommandId.REFRESH_COMMANDS)
        assertEquals(77, QcyCommandId.PHONE_INFO)
        assertEquals(79, QcyCommandId.PHONE_STATUS)
    }
}