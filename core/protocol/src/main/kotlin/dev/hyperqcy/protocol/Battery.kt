package dev.hyperqcy.protocol

/**
 * Battery notification from [QcyUuids.BATTERY].
 *
 * Three unframed bytes: left, right, charging case. Bit 7 is the charging flag, the lower
 * seven bits are the percentage.
 */
data class BatteryStatus(
    val leftPercent: Int,
    val rightPercent: Int,
    val casePercent: Int,
    val leftCharging: Boolean,
    val rightCharging: Boolean,
    val caseCharging: Boolean,
    /** True when the headset reports one aggregate level instead of separate cells. */
    val isAggregate: Boolean = false,
) {
    /**
     * True when a charging case reported a level.
     *
     * Headsets without a case — and TWS models whose case simply does not report — send
     * `0`, which is indistinguishable on the wire from an empty case. Treat it as "no case"
     * so the UI and Smart Hub omit the row instead of showing a permanent 0 %.
     */
    val hasCase: Boolean
        get() = !isAggregate && casePercent > 0

    companion object {
        /**
         * A single aggregate percentage, as newer JieLi firmware (H3) reports it.
         * [leftPercent] carries the value; the other cells are unused.
         */
        fun aggregate(percent: Int): BatteryStatus = BatteryStatus(
            leftPercent = percent,
            rightPercent = 0,
            casePercent = 0,
            leftCharging = false,
            rightCharging = false,
            caseCharging = false,
            isAggregate = true,
        )

        fun decode(data: ByteArray): BatteryStatus? {
            if (data.size < 3) return null
            return BatteryStatus(
                leftPercent = data[0].toInt() and 0x7F,
                rightPercent = data[1].toInt() and 0x7F,
                casePercent = data[2].toInt() and 0x7F,
                leftCharging = (data[0].toInt() and 0x80) != 0,
                rightCharging = (data[1].toInt() and 0x80) != 0,
                caseCharging = (data[2].toInt() and 0x80) != 0,
            )
        }
    }
}
