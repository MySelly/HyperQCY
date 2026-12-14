package dev.hyperqcy.protocol

/**
 * Earphone alarm ([QcyCommandId.ALARM], APK `AlarmDataBean` / `AlarmListDataBean`,
 * panel type 109 `EarphoneAlarmActivity`).
 *
 * **Write** ([Alarm.Op]) payload is 7 bytes — the body the APK's
 * `getAddAlarmCMD` / `getEditAlarmCMD` / `getDeleteAlarmCMD` put after their
 * `{63, 7, …}` mini-header:
 *
 * ```
 * [op, id, enable?1:0, hour, minute, cycle, trailing]
 * ```
 *
 * `trailing` is the constant [TRAILING] (`5`) on add and edit and zeros on delete.
 * The APK's callers always pass 5; it is preserved verbatim and its meaning
 * (max slots or reserved) is not invented.
 *
 * **Report** payload is what `AlarmListDataBean.setReceiveData` walks:
 *
 * ```
 * [header, (id, enable, hour, minute, cycle, spare)*n]
 * ```
 *
 * Index 0 is unread by the APK (same shape as `setMusicInfo`'s leading 0); the
 * 6th byte of each record is unread too. The APK rejects bodies shorter than 7
 * bytes (header + one record) — HyperQCY accepts them as an empty list instead,
 * so a header-only "no alarms" push is not a parse failure.
 *
 * The cycle byte is a **Sun-first** 7-bit mask (bit 0 = Sunday … bit 6 = Saturday).
 */
data class Alarm(
    val id: Int,
    val enabled: Boolean,
    val hour: Int,
    val minute: Int,
    val cycle: Int = CYCLE_ONCE,
) {
    init {
        require(id in 0..0xFF) { "alarm id out of range: $id" }
        require(hour in 0..23) { "hour out of range: $hour" }
        // The APK's minute wheel is 0..60 (cyclic), so 60 is a legal wire value.
        require(minute in 0..60) { "minute out of range: $minute" }
        require(cycle in 0..0x7F) { "cycle mask out of range: $cycle" }
    }

    /** True when this alarm fires on [day] — 0 = Sunday, matching the wire mask. */
    fun isDayEnabled(day: Int): Boolean {
        require(day in 0..6) { "day out of range: $day" }
        return (cycle shr day) and 1 == 1
    }

    /** Copy with [day] (0 = Sunday) turned on or off in the cycle mask. */
    fun withDay(day: Int, enabled: Boolean): Alarm {
        require(day in 0..6) { "day out of range: $day" }
        val bit = 1 shl day
        val next = if (enabled) cycle or bit else cycle and bit.inv()
        return copy(cycle = next and 0x7F)
    }

    /**
     * Human-readable repeat rule. The APK maps the three sentinel masks onto
     * "Only once" / "Weekday" / "Every day" and otherwise lists the selected days.
     */
    fun cycleLabel(): String = cycleLabel(cycle)

    /** `HH:MM`, zero-padded, the way the APK's list rows show the time. */
    fun timeLabel(): String = buildString {
        if (hour < 10) append('0')
        append(hour)
        append(':')
        if (minute < 10) append('0')
        append(minute)
    }

    /** The 6-byte record shared by the write body and the report body. */
    fun encodeRecord(spare: Int = 0): ByteArray = byteArrayOf(
        id.toByte(),
        if (enabled) 1 else 0,
        hour.toByte(),
        minute.toByte(),
        cycle.toByte(),
        spare.toByte(),
    )

    /** 7-byte add body: `[1, id, enable, hour, minute, cycle, 5]`. */
    fun toAddCommand(): QcyCommand = QcyCommand(QcyCommandId.ALARM, encodeWrite(Op.ADD))

    /** 7-byte edit body: `[3, id, enable, hour, minute, cycle, 5]`. */
    fun toEditCommand(): QcyCommand = QcyCommand(QcyCommandId.ALARM, encodeWrite(Op.EDIT))

    /** 7-byte delete body: `[2, id, 0, 0, 0, 0, 0]`. */
    fun toDeleteCommand(): QcyCommand = QcyCommand(QcyCommandId.ALARM, encodeWrite(Op.DELETE))

    private fun encodeWrite(op: Op): ByteArray {
        val trailing = if (op == Op.DELETE) 0 else TRAILING
        return byteArrayOf(
            op.wire.toByte(),
            id.toByte(),
            if (enabled) 1 else 0,
            hour.toByte(),
            minute.toByte(),
            cycle.toByte(),
            trailing.toByte(),
        )
    }

    /** Write opcodes, matching `QCYHeadsetClient.setAlarmInfo`'s `i` argument. */
    enum class Op(val wire: Int) {
        ADD(1),
        DELETE(2),
        EDIT(3),
    }

    companion object {
        /** APK hardcodes this trailing byte on add and edit. */
        const val TRAILING = 5

        /** The APK hides the add button at this size and allocates ids 0..4. */
        const val MAX_COUNT = 5

        val IDS: IntRange = 0 until MAX_COUNT

        /** `cycle & 127 == 0` — fires once, on the next matching date. */
        const val CYCLE_ONCE = 0

        /** `cycle & 127 == 62` (`0b0111110`) — Monday through Friday. */
        const val CYCLE_WEEKDAY = 0b0111110

        /** `cycle & 127 == 127` (`0b1111111`) — every day. */
        const val CYCLE_EVERY_DAY = 0b1111111

        /** Sun-first, matching the wire mask. */
        val DAY_NAMES: List<String> = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

        /**
         * First unused id in [IDS], or null when the list is full. Matches
         * `EarphoneAddEditAlarmVM.addAlarm`'s `0..4` scan.
         */
        fun nextFreeId(alarms: List<Alarm>): Int? =
            IDS.firstOrNull { id -> alarms.none { it.id == id } }

        /**
         * Parses the report body `[header, 6-byte records…]`.
         *
         * Bodies shorter than one full record (the APK's `length < 7` case) decode
         * as an empty list rather than a failure, so a header-only "no alarms" push
         * is accepted. Trailing partial records are ignored instead of throwing.
         */
        fun decodeList(payload: ByteArray): List<Alarm> {
            val alarms = ArrayList<Alarm>()
            var index = 1
            while (index + 5 < payload.size) {
                val id = payload[index].toInt() and 0xFF
                val hour = payload[index + 2].toInt() and 0xFF
                val minute = payload[index + 3].toInt() and 0xFF
                if (hour in 0..23 && minute in 0..60) {
                    alarms.add(
                        Alarm(
                            id = id,
                            enabled = payload[index + 1].toInt() == 1,
                            hour = hour,
                            minute = minute,
                            cycle = payload[index + 4].toInt() and 0x7F,
                        ),
                    )
                }
                index += 6
            }
            return alarms
        }

        /** Delete-only helper — the APK's `getDeleteAlarmCMD` zeroes every other field. */
        fun deleteCommand(id: Int): QcyCommand = Alarm(
            id = id,
            enabled = false,
            hour = 0,
            minute = 0,
            cycle = CYCLE_ONCE,
        ).toDeleteCommand()

        /** Sentinel labels, else the selected day abbreviations in Sun-first order. */
        fun cycleLabel(cycle: Int): String = when (cycle and 0x7F) {
            CYCLE_ONCE -> "Only once"
            CYCLE_WEEKDAY -> "Weekday"
            CYCLE_EVERY_DAY -> "Every day"
            else -> DAY_NAMES.filterIndexed { day, _ -> (cycle shr day) and 1 == 1 }
                .joinToString(" ")
                .ifBlank { "Only once" }
        }
    }
}