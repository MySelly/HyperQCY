package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Earphone alarms (cmd 63) — the APK's `AlarmDataBean` write builders and
 * `AlarmListDataBean.setReceiveData` report walk, panel type 109.
 */
class AlarmTest {

    // --- writes ---

    @Test
    fun `add alarm writes op one and the trailing five`() {
        val alarm = Alarm(id = 2, enabled = true, hour = 7, minute = 30, cycle = 62)
        val command = alarm.toAddCommand()
        assertEquals(QcyCommandId.ALARM, command.id)
        assertArrayEquals(
            byteArrayOf(1, 2, 1, 7, 30, 62, 5),
            command.payload,
        )
    }

    @Test
    fun `edit alarm writes op three and the trailing five`() {
        val alarm = Alarm(id = 0, enabled = false, hour = 23, minute = 59, cycle = 127)
        assertArrayEquals(
            byteArrayOf(3, 0, 0, 23, 59, 127, 5),
            alarm.toEditCommand().payload,
        )
    }

    @Test
    fun `delete alarm writes op two and zeroes every other field`() {
        val command = Alarm.deleteCommand(4)
        assertArrayEquals(
            byteArrayOf(2, 4, 0, 0, 0, 0, 0),
            command.payload,
        )
    }

    @Test
    fun `write payloads are seven bytes`() {
        val alarm = Alarm(id = 1, enabled = true, hour = 0, minute = 0, cycle = 0)
        assertEquals(7, alarm.toAddCommand().payload.size)
        assertEquals(7, alarm.toEditCommand().payload.size)
        assertEquals(7, alarm.toDeleteCommand().payload.size)
    }

    @Test
    fun `settings commands forward the alarm builders`() {
        val alarm = Alarm(id = 3, enabled = true, hour = 6, minute = 5, cycle = 0)
        assertArrayEquals(alarm.toAddCommand().payload, SettingsCommands.addAlarm(alarm).payload)
        assertArrayEquals(alarm.toEditCommand().payload, SettingsCommands.editAlarm(alarm).payload)
        assertArrayEquals(
            Alarm.deleteCommand(3).payload,
            SettingsCommands.deleteAlarm(3).payload,
        )
    }

    // --- reports ---

    @Test
    fun `decode list walks six byte records from index one`() {
        // [header, id, enable, hour, minute, cycle, spare] * 2
        val payload = byteArrayOf(
            0,
            0, 1, 7, 30, 62, 5,
            1, 0, 22, 15, 0, 5,
        )
        val alarms = Alarm.decodeList(payload)
        assertEquals(2, alarms.size)
        assertEquals(Alarm(id = 0, enabled = true, hour = 7, minute = 30, cycle = 62), alarms[0])
        assertEquals(Alarm(id = 1, enabled = false, hour = 22, minute = 15, cycle = 0), alarms[1])
    }

    @Test
    fun `decode list accepts a header only body as empty`() {
        // The APK rejects length < 7; HyperQCY treats it as "no alarms".
        assertTrue(Alarm.decodeList(byteArrayOf(0)).isEmpty())
        assertTrue(Alarm.decodeList(byteArrayOf()).isEmpty())
        assertTrue(Alarm.decodeList(byteArrayOf(0, 1, 2)).isEmpty())
    }

    @Test
    fun `decode list ignores a trailing partial record`() {
        val payload = byteArrayOf(
            1,
            0, 1, 8, 0, 127, 5,
            1, 1, 9, // truncated
        )
        val alarms = Alarm.decodeList(payload)
        assertEquals(1, alarms.size)
        assertEquals(0, alarms[0].id)
    }

    @Test
    fun `decode list only treats enable byte one as on`() {
        val payload = byteArrayOf(
            0,
            0, 1, 7, 0, 0, 0,
            1, 2, 7, 0, 0, 0,
            2, 0, 7, 0, 0, 0,
        )
        val alarms = Alarm.decodeList(payload)
        assertEquals(3, alarms.size)
        assertTrue(alarms[0].enabled)
        assertFalse(alarms[1].enabled)
        assertFalse(alarms[2].enabled)
    }

    @Test
    fun `decode list keeps the unread spare byte out of the model`() {
        val payload = byteArrayOf(0, 3, 1, 12, 0, 3, 99)
        val alarm = requireNotNull(Alarm.decodeList(payload).singleOrNull())
        assertEquals(3, alarm.id)
        assertEquals(3, alarm.cycle)
    }

    // --- cycle mask ---

    @Test
    fun `cycle labels match the apk sentinels`() {
        assertEquals("Only once", Alarm.cycleLabel(0))
        assertEquals("Weekday", Alarm.cycleLabel(62))
        assertEquals("Every day", Alarm.cycleLabel(127))
    }

    @Test
    fun `cycle labels list the selected days sun first`() {
        // bit0 = Sun, bit2 = Tue, bit6 = Sat
        val mask = (1 shl 0) or (1 shl 2) or (1 shl 6)
        assertEquals("Sun Tue Sat", Alarm.cycleLabel(mask))
    }

    @Test
    fun `cycle mask is sun first`() {
        val alarm = Alarm(id = 0, enabled = true, hour = 7, minute = 0, cycle = 0)
            .withDay(0, true) // Sunday
            .withDay(1, true) // Monday
            .withDay(6, true) // Saturday
        assertEquals(0b1000011, alarm.cycle)
        assertTrue(alarm.isDayEnabled(0))
        assertTrue(alarm.isDayEnabled(1))
        assertFalse(alarm.isDayEnabled(2))
        assertTrue(alarm.isDayEnabled(6))
    }

    @Test
    fun `weekday sentinel is monday through friday`() {
        for (day in 1..5) {
            assertTrue("day $day", Alarm(0, true, 0, 0, Alarm.CYCLE_WEEKDAY).isDayEnabled(day))
        }
        assertFalse(Alarm(0, true, 0, 0, Alarm.CYCLE_WEEKDAY).isDayEnabled(0))
        assertFalse(Alarm(0, true, 0, 0, Alarm.CYCLE_WEEKDAY).isDayEnabled(6))
    }

    @Test
    fun `with day clears a bit without touching the rest`() {
        val everyDay = Alarm(id = 0, enabled = true, hour = 0, minute = 0, cycle = 127)
        val noSunday = everyDay.withDay(0, false)
        assertEquals(126, noSunday.cycle)
        assertFalse(noSunday.isDayEnabled(0))
        assertTrue(noSunday.isDayEnabled(1))
    }

    // --- ids and limits ---

    @Test
    fun `next free id fills the first gap in zero to four`() {
        val used = listOf(
            Alarm(id = 0, enabled = true, hour = 0, minute = 0),
            Alarm(id = 1, enabled = true, hour = 0, minute = 0),
            Alarm(id = 3, enabled = true, hour = 0, minute = 0),
        )
        assertEquals(2, Alarm.nextFreeId(used))
        assertNull(Alarm.nextFreeId((0..4).map { Alarm(it, true, 0, 0) }))
        assertEquals(0, Alarm.nextFreeId(emptyList()))
        assertEquals(5, Alarm.MAX_COUNT)
    }

    // --- ranges ---

    @Test(expected = IllegalArgumentException::class)
    fun `alarm rejects a negative id`() {
        Alarm(id = -1, enabled = true, hour = 0, minute = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `alarm rejects hour twenty four`() {
        Alarm(id = 0, enabled = true, hour = 24, minute = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `alarm rejects minute sixty one`() {
        Alarm(id = 0, enabled = true, hour = 0, minute = 61)
    }

    @Test
    fun `decode list skips records with an out of range clock`() {
        val payload = byteArrayOf(
            0,
            0, 1, 24, 0, 0, 0, // hour 24 — not a clock reading
            1, 1, 7, 0, 0, 0,
        )
        val alarms = Alarm.decodeList(payload)
        assertEquals(1, alarms.size)
        assertEquals(1, alarms[0].id)
    }

    @Test
    fun `time label zero pads`() {
        assertEquals("07:05", Alarm(id = 0, enabled = true, hour = 7, minute = 5).timeLabel())
        assertEquals("23:60", Alarm(id = 0, enabled = true, hour = 23, minute = 60).timeLabel())
    }

    @Test
    fun `refresh commands include alarms`() {
        assertTrue(QcyCommandId.ALARM in QcyCommandId.REFRESH_COMMANDS)
        assertEquals(63, QcyCommandId.ALARM)
    }
}