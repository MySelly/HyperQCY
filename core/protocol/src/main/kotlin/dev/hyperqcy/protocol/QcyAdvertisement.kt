package dev.hyperqcy.protocol

/**
 * Which chipset family a QCY product is built around. The official app selects its whole
 * Bluetooth stack from this value, and so must HyperQCY: only [OTHER] (and its
 * sub-families) speaks the A001 protocol implemented here.
 */
enum class QcyFamily {
    /** JieLi RCSP; see [RcspFrame] and [JieLiCommands]. */
    JIELI,
    QUALCOMM,
    BES,
    ZR,
    WQ,
    REALTEK,
    /** Anything else, which in practice means the A001 stack. */
    OTHER,
    ;

    val usesA001: Boolean
        get() = this != JIELI
}

data class AdvertisementBattery(
    val percent: Int,
    val charging: Boolean,
)

/**
 * The QCY manufacturer-specific broadcast, as parsed by `Devicebind.refreshInfoFromAVData`
 * in the official app.
 *
 * The broadcast carries the vendor id and live battery levels, so scanning alone can show
 * battery state and pick the right protocol before connecting.
 */
data class QcyAdvertisement(
    val vendorId: Int,
    val left: AdvertisementBattery,
    val right: AdvertisementBattery,
    val case: AdvertisementBattery,
) {
    val family: QcyFamily
        get() = when {
            (vendorId and 0xF0) == 0x70 || vendorId == 512 -> QcyFamily.JIELI
            (vendorId and 0xF0) == 0x10 -> QcyFamily.QUALCOMM
            (vendorId and 0xF0) == 0xD0 -> QcyFamily.BES
            (vendorId and 0xF0) == 0x90 -> QcyFamily.ZR
            (vendorId and 0xF0) == 0x40 -> QcyFamily.WQ
            (vendorId and 0xF0) == 0xC0 -> QcyFamily.REALTEK
            else -> QcyFamily.OTHER
        }

    /**
     * Newer JieLi firmware (the "new JL" branch in the official app) answers custom
     * commands; older firmware only speaks ADV info. `(vendorId & 0x80F0) == 0x8070`.
     */
    val isNewJieLi: Boolean
        get() = (vendorId and 0x80F0) == 0x8070

    companion object {
        /** QCY's Bluetooth SIG company id. */
        const val COMPANY_ID = 21020

        /** Some products broadcast under this id instead. */
        const val COMPANY_ID_ALT = 21036

        private const val MIN_LENGTH = 20

        fun parse(manufacturerData: Map<Int, ByteArray>): QcyAdvertisement? {
            val data = manufacturerData[COMPANY_ID]
                ?: manufacturerData[COMPANY_ID_ALT]
                ?: return null
            return parse(data)
        }

        fun parse(data: ByteArray): QcyAdvertisement? {
            if (data.size < MIN_LENGTH) return null

            val vendorId = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
            return QcyAdvertisement(
                vendorId = vendorId,
                left = battery(data[5]),
                right = battery(data[6]),
                case = battery(data[7]),
            )
        }

        private fun battery(raw: Byte): AdvertisementBattery {
            val value = raw.toInt()
            val percent = value and 0x7F
            val charging = (value and 0x80) != 0 && percent in 1..100
            return AdvertisementBattery(percent, charging)
        }
    }
}
