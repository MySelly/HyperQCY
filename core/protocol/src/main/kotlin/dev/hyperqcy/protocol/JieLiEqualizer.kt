package dev.hyperqcy.protocol

/**
 * The JieLi SDK's own graphic equaliser, carried on the RCSP `GET_SYS_INFO` / `SET_SYS_INFO`
 * opcodes rather than QCY's custom commands.
 *
 * The official app uses two equaliser transports:
 *
 * * models whose control panel declares a multi-band parametric EQ read and write QCY custom
 *   commands 32/34, carrying frequencies, gains, Q and filter types ([EqSettings]);
 * * every other JieLi model — the T13 ANC among them — uses the SDK equaliser implemented in
 *   `JLDeviceImpl.getEqInfo()` / `setEQ()`: ten fixed octave bands plus a preset index.
 *
 * Both push the same `EQDataBean([type][ten gain bytes])` to the vendor UI, so this model is
 * the fixed-band counterpart of [EqSettings].
 *
 * Wire format (from `CommandBuilder.buildGet/SetEqValueCmd`, `Get/SetSysInfoParam` and
 * `AttrBean`):
 *
 * * read — opcode 7, body `FF 00 00 00 10` (function `FF`, mask bit 4 = equaliser);
 * * write — opcode 8, body `FF 0C 04 <mode> <g0…g9>` (`0C` is the attribute length + 1 and
 *   `04` the equaliser attribute type);
 * * report — opcode 7, body `FF 0C 04 <mode> <g0…g9>`.
 *
 * Gains are signed decibels; the vendor UI sliders range over ±8 dB. Selecting a preset
 * (`mode != -1`) makes the vendor app send [ClassicEqualizer.PRESET_GAIN_FILL] for every band,
 * and `-1` ([ClassicEqualizer.MODE_CUSTOM]) selects the user curve.
 */
data class ClassicEqualizer(
    val mode: Int,
    val gains: List<Int>,
) {
    init {
        require(gains.size == BAND_COUNT) {
            "a JieLi graphic equaliser has $BAND_COUNT bands, got ${gains.size}"
        }
    }

    val isCustom: Boolean
        get() = (mode and 0xFF) == MODE_CUSTOM

    /** True when the gains are the vendor's "preset, no curve reported" filler. */
    val isPresetFill: Boolean
        get() = gains.all { it == PRESET_GAIN_FILL }

    fun withMode(next: Int): ClassicEqualizer = copy(mode = next and 0xFF)

    /**
     * Replaces one band gain, clamped to the vendor UI's ±[GAIN_LIMIT_DB] range.
     * Promotes the curve to [MODE_CUSTOM], because a tuned curve is no longer a preset.
     */
    fun withBandGain(index: Int, gain: Int): ClassicEqualizer {
        if (index !in gains.indices) return this
        return copy(
            mode = MODE_CUSTOM,
            gains = gains.mapIndexed { band, current ->
                if (band == index) gain.coerceIn(-GAIN_LIMIT_DB, GAIN_LIMIT_DB) else current
            },
        )
    }

    /**
     * Shifts every band by [deltaDb], clamped to ±[limitDb], and promotes the curve to
     * [MODE_CUSTOM]. The SDK equaliser has no master-gain field, so the app's master-gain
     * slider offsets all bands together and writes the result as the user curve.
     */
    fun withMasterGain(deltaDb: Int, limitDb: Int = GAIN_LIMIT_DB): ClassicEqualizer {
        val limit = limitDb.coerceAtLeast(0)
        return copy(
            mode = MODE_CUSTOM,
            gains = gains.map { (it + deltaDb).coerceIn(-limit, limit) },
        )
    }

    /** The payload a preset selection sends: the index plus the filler gains. */
    fun presetSelection(index: Int): ClassicEqualizer =
        ClassicEqualizer(index and 0xFF, List(BAND_COUNT) { PRESET_GAIN_FILL })

    companion object {
        const val BAND_COUNT = 10

        /** `-1` as a byte: the SDK's "user curve" mode. */
        const val MODE_CUSTOM = 0xFF

        /** Neutrally filled band value the vendor app sends for a preset selection. */
        const val PRESET_GAIN_FILL = 0x7F

        /** `EqViewCusomTest` in the vendor app draws the custom curve over ±8 dB. */
        const val GAIN_LIMIT_DB = 8

        /** Octave band centres of a ten-band JieLi graphic equaliser. */
        val BAND_FREQUENCIES_HZ = intArrayOf(
            31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000,
        )

        /** Flat user curve at the vendor's custom mode. */
        fun flat(): ClassicEqualizer = ClassicEqualizer(MODE_CUSTOM, List(BAND_COUNT) { 0 })

        /**
         * Preset slots as the vendor panel lists them for the T13 ANC (and the H3's
         * parametric panel uses the same order): Default, Pop, Bass, Rock, Soft, Classic.
         * The SDK carries only an index; the order is what decides which curve a name
         * selects, so it follows the panel. Unknown indices fall back to `Preset N`.
         */
        val PRESET_LABELS = listOf(
            "Default", "Pop", "Bass", "Rock", "Soft", "Classic",
        )

        /** Display label for a preset index or [MODE_CUSTOM]. */
        fun presetLabel(index: Int): String {
            val value = index and 0xFF
            if (value == MODE_CUSTOM) return "Custom curve"
            return PRESET_LABELS.getOrNull(value) ?: "Preset ${value + 1}"
        }
    }
}

/** Encoder/decoder for the SDK equaliser described on [ClassicEqualizer]. */
object JieLiEq {
    /** System-info function byte for the public (headset) attribute table. */
    const val FUNCTION_PUBLIC = 0xFF

    /** Attribute type that carries the equaliser. */
    const val ATTR_TYPE = 4

    /** `GetADVInfo`-style mask bit for the equaliser. */
    const val MASK_EQ = 0x10

    /** Body of the opcode-7 read: `FF 00 00 00 10`. */
    fun readBody(): ByteArray = byteArrayOf(
        FUNCTION_PUBLIC.toByte(), 0, 0, 0, MASK_EQ.toByte(),
    )

    /** Body of the opcode-8 write: `FF 0C 04 <mode> <ten signed gains>`. */
    fun writeBody(eq: ClassicEqualizer): ByteArray =
        byteArrayOf(
            FUNCTION_PUBLIC.toByte(),
            (ClassicEqualizer.BAND_COUNT + 2).toByte(), // attribute length + 1
            ATTR_TYPE.toByte(),
            eq.mode.toByte(),
        ) + ByteArray(ClassicEqualizer.BAND_COUNT) { eq.gains[it].toByte() }

    /**
     * Decodes an opcode-7 report body.
     *
     * Reports start with the function byte (`FF`); a few firmware builds omit it, so the
     * attribute walk also accepts the bare `[len][type][value…]` form.
     */
    fun parse(payload: ByteArray): ClassicEqualizer? {
        if (payload.isEmpty()) return null
        val start = if ((payload[0].toInt() and 0xFF) == FUNCTION_PUBLIC && payload.size >= 3) 1 else 0
        var index = start
        while (index + 2 <= payload.size) {
            val length = payload[index].toInt() and 0xFF
            if (length < 2) return null
            val type = payload[index + 1].toInt() and 0xFF
            val valueStart = index + 2
            val valueEnd = index + 1 + length
            if (valueEnd > payload.size) return null
            if (type == ATTR_TYPE) {
                val value = payload.copyOfRange(valueStart, valueEnd)
                return decodeValue(value)
            }
            index = valueEnd
        }
        return null
    }

    private fun decodeValue(value: ByteArray): ClassicEqualizer? {
        if (value.isEmpty()) return null
        val mode = value[0].toInt() and 0xFF
        // Presets may report the mode alone; the curve is then unknown, which the model
        // represents as filler gains rather than inventing a flat curve.
        val gains = if (value.size >= ClassicEqualizer.BAND_COUNT + 1) {
            (1..ClassicEqualizer.BAND_COUNT).map { value[it].toInt() }
        } else {
            List(ClassicEqualizer.BAND_COUNT) { ClassicEqualizer.PRESET_GAIN_FILL }
        }
        return ClassicEqualizer(mode, gains)
    }
}
