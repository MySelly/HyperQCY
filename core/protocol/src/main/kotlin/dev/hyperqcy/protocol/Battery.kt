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

    /**
     * The same level as a single-cell headphone report.
     *
     * Over-ear headsets put the only battery in whichever slot their firmware chose — the
     * H3S answers `0A 00 00` on ADV and `00 0A 00` on the custom read — so a cell reading of
     * "L 0 %, R 10 %" is wrong for them. Taking the higher cell and presenting it as the
     * aggregate keeps the percentage truthful and hides the empty second cell.
     */
    fun singleCell(): BatteryStatus {
        if (isAggregate) return this
        return aggregate(maxOf(leftPercent, rightPercent).coerceIn(0, 100))
    }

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
