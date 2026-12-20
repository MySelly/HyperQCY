package dev.hyperqcy.protocol

/** A single parametric EQ band. Gain is stored in hundredths of a decibel. */
data class EqBand(
    val frequencyHz: Int,
    val gainCentiDb: Int,
    val qHundredths: Int,
    val type: Int = 0xFF,
)

/**
 * EQ parameters as reported by QCY commands 0x20 (v1), 0x22 (v2) and the per-ear
 * 0x46 / 0x47 curves ([QcyCommandId.MULTIEQ_LEFT] / [QcyCommandId.MULTIEQ_RIGHT],
 * `CMDID_MULTIEQ_LEFT` / `CMDID_MULTIEQ_RIGHT`). The per-ear commands reuse the v2
 * stride; [command] is kept so a write goes back out on the id it arrived on.
 */
data class EqSettings(
    val command: Int,
    val index: Int,
    val masterGainCentiDb: Int,
    val bands: List<EqBand>,
) {
    /**
     * Changes one band as a user-tuned curve. The preset index moves to
     * [EqPreset.CUSTOM_INDEX] (or the model's custom slot) so the headset stores the edit
     * as a custom curve instead of re-applying the selected preset.
     */
    fun withBandGain(bandIndex: Int, gainCentiDb: Int, customIndex: Int = EqPreset.CUSTOM_INDEX): EqSettings = copy(
        index = customIndex,
        bands = bands.mapIndexed { index, band ->
            if (index == bandIndex) band.copy(gainCentiDb = gainCentiDb.coerceIn(-1270, 1270)) else band
        },
    )

    /** Swaps in a preset index while keeping the reported curve (the device recolors it). */
    fun withPreset(presetIndex: Int): EqSettings = copy(index = presetIndex and 0xFF)

    /** Payload for an A001 command write or JieLi CUSTOM command. */
    fun payload(): ByteArray {
        val stride = if (usesTypeByte) 7 else 6
        val result = ByteArray(3 + bands.size * stride)
        result[0] = index.toByte()
        putLeShort(result, 1, masterGainCentiDb)
        bands.forEachIndexed { i, band ->
            val offset = 3 + i * stride
            putLeShort(result, offset, band.frequencyHz)
            putLeShort(result, offset + 2, band.gainCentiDb.coerceIn(-1270, 1270))
            putLeShort(result, offset + 4, band.qHundredths)
            if (stride == 7) result[offset + 6] = band.type.toByte()
        }
        return result
    }

    /** True when the band record carries the extra filter-type byte (v2 layout). */
    val usesTypeByte: Boolean
        get() = command == QcyCommandId.EQ_PARAMS ||
            command == QcyCommandId.MULTIEQ_LEFT ||
            command == QcyCommandId.MULTIEQ_RIGHT

    companion object {
        /** Command ids whose payload is an EQ curve. */
        val SUPPORTED_COMMANDS = setOf(
            QcyCommandId.EQ,
            QcyCommandId.EQ_PARAMS,
            QcyCommandId.MULTIEQ_LEFT,
            QcyCommandId.MULTIEQ_RIGHT,
        )

        fun decode(command: Int, payload: ByteArray): EqSettings? {
            if (command !in SUPPORTED_COMMANDS) return null
            val stride = if (
                command == QcyCommandId.EQ_PARAMS ||
                command == QcyCommandId.MULTIEQ_LEFT ||
                command == QcyCommandId.MULTIEQ_RIGHT
            ) 7 else 6
            if (payload.size >= 9 && (payload.size - 3) % stride == 0) {
                val bands = (3 until payload.size step stride).map { offset ->
                    band(payload, offset, stride)
                }
                return EqSettings(command, payload[0].toInt() and 0xFF, readLeSignedShort(payload, 1), bands)
            }
            return decodeVariant(command, payload, stride)
        }

        /**
         * Fallback for firmware that lays the curve out slightly differently — older models
         * such as the T13 ANC omit the master-gain field, leaving a one- or two-byte header.
         * A candidate layout is accepted only when every band looks like a real EQ band,
         * so garbage is still rejected.
         */
        private fun decodeVariant(command: Int, payload: ByteArray, stride: Int): EqSettings? {
            for (header in intArrayOf(1, 2)) {
                if (payload.size <= header || (payload.size - header) % stride != 0) continue
                val bands = (header until payload.size step stride).map { offset ->
                    band(payload, offset, stride)
                }
                if (!bands.all(::isPlausible)) continue
                val master = if (header == 2) payload[1].toInt() else 0
                return EqSettings(command, payload[0].toInt() and 0xFF, master, bands)
            }
            return null
        }

        private fun band(data: ByteArray, offset: Int, stride: Int): EqBand = EqBand(
            frequencyHz = readLeShort(data, offset),
            gainCentiDb = readLeSignedShort(data, offset + 2),
            qHundredths = readLeShort(data, offset + 4),
            type = if (stride == 7) data[offset + 6].toInt() and 0xFF else 0xFF,
        )

        /** Range checks drawn from the QCY band tables: 20 Hz – 24 kHz, ±24 dB, Q 0.1–20. */
        private fun isPlausible(band: EqBand): Boolean =
            band.frequencyHz in 20..24_000 &&
                band.gainCentiDb in -2_400..2_400 &&
                band.qHundredths in 10..2_000

        private fun readLeShort(data: ByteArray, offset: Int): Int =
            ((data[offset + 1].toInt() and 0xFF) shl 8) or (data[offset].toInt() and 0xFF)

        private fun readLeSignedShort(data: ByteArray, offset: Int): Int = readLeShort(data, offset).toShort().toInt()

        private fun putLeShort(data: ByteArray, offset: Int, value: Int) {
            data[offset] = value.toByte()
            data[offset + 1] = (value shr 8).toByte()
        }
    }
}

/**
 * A named EQ preset as the headset stores it: only the index travels on the wire
 * (the first byte of [EqSettings.payload]); the label lives in the app.
 *
 * The official app keeps preset names in its own database (`SysEQSeted`) and its online
 * EQ market, so indices above [CUSTOM_INDEX] are device-panel-defined. OpenQCY uses
 * index 8 for the custom curve (`BuildCustomEqualizer`).
 */
data class EqPreset(
    val index: Int,
    val name: String,
) {
    init {
        require(index in 0..0xFF) { "preset index out of range: $index" }
    }

    /** Preset byte for an [EqSettings] or the `000B` EQ characteristic. */
    fun toByte(): Byte = index.toByte()

    companion object {
        /** OpenQCY writes the user-tuned curve with this preset index. */
        const val CUSTOM_INDEX = 8

        /**
         * Preset slots as the vendor control panels list them for the H3 and T13 ANC
         * (captured 2026-11-24): Default, Pop, Bass, Rock, Soft, Classic, with the
         * user-tuned curve on index 8. The device only stores the index, but the order is
         * what decides which curve a name selects, so it has to match the panel.
         */
        val DEFAULT_PRESETS: List<EqPreset> = listOf(
            EqPreset(0, "Default"),
            EqPreset(1, "Pop"),
            EqPreset(2, "Bass"),
            EqPreset(3, "Rock"),
            EqPreset(4, "Soft"),
            EqPreset(5, "Classic"),
            EqPreset(CUSTOM_INDEX, "Custom"),
        )

        /**
         * Preset slots the H3S panel lists (captured 2026-12-15).
         *
         * This firmware numbers its presets from 1 — Default is `eqIndex 1`, not 0 — and it
         * adds Spatial Sound (10), Soft Dive (15), Original Sound Enhancement (16) and Pure
         * Vocal (17) on top of the usual six. The probe's readback used index 8 for the user
         * curve on this model as well.
         */
        val H3S_PRESETS: List<EqPreset> = listOf(
            EqPreset(1, "Default"),
            EqPreset(2, "Pop"),
            EqPreset(3, "Bass"),
            EqPreset(4, "Rock"),
            EqPreset(5, "Soft"),
            EqPreset(6, "Classic"),
            EqPreset(10, "Spatial Sound"),
            EqPreset(15, "Soft Dive"),
            EqPreset(16, "Original Sound Enhancement"),
            EqPreset(17, "Pure Vocal"),
            EqPreset(CUSTOM_INDEX, "Custom"),
        )

        /** Preset slots for [deviceName]; the H3S has its own numbering. */
        fun presetsFor(deviceName: String?): List<EqPreset> =
            if (isH3S(deviceName)) H3S_PRESETS else DEFAULT_PRESETS

        /** Returns the named preset for [index], or a generated label for unknown ids. */
        fun fromIndex(index: Int): EqPreset {
            val value = index and 0xFF
            return DEFAULT_PRESETS.firstOrNull { it.index == value } ?: EqPreset(value, "Preset $value")
        }

        /** Model-aware [fromIndex]. */
        fun fromIndex(deviceName: String?, index: Int): EqPreset {
            val value = index and 0xFF
            val presets = presetsFor(deviceName)
            if (isCustom(deviceName, value)) {
                return presets.firstOrNull { it.index == CUSTOM_INDEX }
                    ?: EqPreset(CUSTOM_INDEX, "Custom")
            }
            return presets.firstOrNull { it.index == value } ?: EqPreset(value, "Preset $value")
        }

        /**
         * True when [index] denotes the user-tuned curve on [deviceName].
         *
         * The H3S numbers its presets from 1, so 0 is not a preset there and older writes
         * that landed on the generic preset-0 default behave as the custom slot.
         */
        fun isCustom(deviceName: String?, index: Int): Boolean {
            val value = index and 0xFF
            return value == CUSTOM_INDEX || (isH3S(deviceName) && value == 0)
        }

        private fun isH3S(deviceName: String?): Boolean {
            val key = deviceName.orEmpty()
                .lowercase()
                .filter { it.isLetterOrDigit() }
                .removePrefix("qcy")
                .removeSuffix("app")
            return key.startsWith("h3s")
        }
    }
}

/** Gesture IDs and function IDs understood by the QCY 4.0.7 key-function UI. */
enum class TouchGesture(val wireId: Int, val label: String) {
    LEFT_SINGLE(1, "Left single tap"), RIGHT_SINGLE(2, "Right single tap"),
    LEFT_DOUBLE(3, "Left double tap"), RIGHT_DOUBLE(4, "Right double tap"),
    LEFT_TRIPLE(5, "Left triple tap"), RIGHT_TRIPLE(6, "Right triple tap"),
    LEFT_LONG(9, "Left long press"), RIGHT_LONG(10, "Right long press"),
}

/**
 * Touch / button function ids, wire-compatible with `FunCons` in the official app
 * (the authoritative table for command 43) and OpenQCY's `SetKeyFunctions` values.
 *
 * `FunCons` defines 0-7 and 10-13 and leaves 8 and 9 unused. HyperQCY keeps 8 and 9
 * as call-control extensions some firmware understands, and documents 14/15 as
 * further extensions — ids 10-13 always mean the `FunCons` actions.
 *
 * [official] is true only for the ids the QCY `FunCons` table actually defines.
 * The others are HyperQCY extensions: they are kept so a device that reports them
 * can be read back honestly, and so a user who knows their firmware supports one
 * can still select it — but they are not QCY protocol actions and the UI must say so.
 */
enum class TouchAction(val wireId: Int, val label: String, val official: Boolean) {
    /** FunCons 0 "无功能". */
    NONE(0, "Disabled", official = true),

    /** FunCons 1 "播放／暂停". */
    PLAY_PAUSE(1, "Play / pause", official = true),

    /** FunCons 2 "上一曲". */
    PREVIOUS(2, "Previous track", official = true),

    /** FunCons 3 "下一曲". */
    NEXT(3, "Next track", official = true),

    /** FunCons 4 "语音助手". */
    VOICE_ASSISTANT(4, "Voice assistant", official = true),

    /** FunCons 5 "音量+". */
    VOLUME_UP(5, "Volume up", official = true),

    /** FunCons 6 "音量-". */
    VOLUME_DOWN(6, "Volume down", official = true),

    /** FunCons 7 "游戏模式". */
    GAME_MODE(7, "Game mode", official = true),

    /** HyperQCY extension (FunCons leaves 8 unused); call answer on some firmware. */
    ANSWER_CALL(8, "Answer call", official = false),

    /** HyperQCY extension (FunCons leaves 9 unused); call reject on some firmware. */
    REJECT_CALL(9, "Reject call", official = false),

    /** FunCons 10 "兼听开关" — monitor / transparency toggle. */
    MONITOR_TOGGLE(10, "Monitor toggle", official = true),

    /** FunCons 11 "ANC模式切换". */
    ANC_MODE_CYCLE(11, "ANC mode cycle", official = true),

    /** FunCons 12 "EQ切换". */
    EQ_CYCLE(12, "EQ cycle", official = true),

    /** FunCons 13 "EQ开关". */
    EQ_TOGGLE(13, "EQ toggle", official = true),

    /** HyperQCY extension 14; call hold on firmware that supports it. */
    HOLD_CALL(14, "Hold call", official = false),

    /** HyperQCY extension 15; redial on firmware that supports it. */
    REDIAL(15, "Redial", official = false);

    /** Label for pickers: extensions are marked so nobody thinks QCY defined them. */
    val pickerLabel: String
        get() = if (official) label else "$label (unofficial)"

    /**
     * Picker label for [deviceName], when the vendor's panel uses different wording.
     *
     * The T13 ANC panel offers wire id 10 as "ANC mode" (its touch page lists
     * `0A` = ANC mode), while the APK-wide FunCons table calls 10 monitor toggle. The byte
     * written is the same; only the wording differs, and the panel is what the stock app
     * shows for that model.
     */
    fun pickerLabelFor(deviceName: String?): String =
        if (wireId == 10 && deviceName.orEmpty().contains("t13", ignoreCase = true)) {
            "ANC mode"
        } else {
            pickerLabel
        }

    companion object {
        /** The `FunCons` wire ids — the only ones the official QCY app writes. */
        val OFFICIAL_WIRE_IDS: Set<Int> = entries.filter { it.official }.map { it.wireId }.toSet()

        fun fromWire(value: Int): TouchAction? = entries.firstOrNull { it.wireId == value }

        /** Actions the H3 panel (`type` 14) offers for every button: `cmd` 0-7. */
        private val H3_PANEL_IDS: Set<Int> = (0..7).toSet()

        /**
         * Actions the T13 ANC panel (`type` 1) offers: `cmd` 01-07, `0A` (ANC mode) and `00`.
         * It does not offer the APK-wide EQ/monitor ids 11-13.
         */
        private val T13_PANEL_IDS: Set<Int> = (0..7).toSet() + 10

        /**
         * Actions [deviceName]'s vendor control panel lists on its touch page.
         *
         * The panels are a narrower truth than the APK-wide `FunCons` table: the H3 offers
         * only 0-7, and the T13 ANC adds `0A` (shown here as "ANC mode" by
         * [pickerLabelFor]) but not the EQ-cycle ids. Passing the full table at every model
         * invited writes the panel never showed. Unknown models keep the full table, since
         * guessing a subset would hide actions a firmware may well accept.
         */
        fun panelActions(deviceName: String?): List<TouchAction> {
            val name = deviceName.orEmpty().lowercase()
            val ids = when {
                name.contains("t13") -> T13_PANEL_IDS
                name.contains("h3") -> H3_PANEL_IDS
                else -> return entries
            }
            return entries.filter { it.wireId in ids }
        }
    }
}

/** Sparse mapping because some headsets only expose a subset of gestures. */
data class TouchSettings(val actions: Map<Int, Int>) {
    fun withAction(gesture: TouchGesture, action: TouchAction): TouchSettings =
        withAction(gesture.wireId, action)

    /** Keeps device-specific key IDs intact (for example, over-ear headset buttons). */
    fun withAction(gestureId: Int, action: TouchAction): TouchSettings =
        copy(actions = actions + (gestureId to action.wireId))

    fun encode(): ByteArray = actions.toSortedMap().flatMap { (gesture, action) ->
        listOf(gesture.toByte(), action.toByte())
    }.toByteArray()

    companion object {
        fun decode(data: ByteArray): TouchSettings? {
            if (data.isEmpty() || data.size % 2 != 0) return null
            val map = LinkedHashMap<Int, Int>()
            for (i in data.indices step 2) map[data[i].toInt() and 0xFF] = data[i + 1].toInt() and 0xFF
            return TouchSettings(map)
        }

        /**
         * Decodes a map that may carry a leading count byte.
         *
         * Many firmwares (the H3 among them) answer the button-map read with
         * `[count][key][fun]…` rather than bare pairs. Try the bare form first so a map whose
         * first key happens to equal the half length still decodes correctly, then fall back
         * to dropping the leading byte.
         */
        fun decodeLenient(data: ByteArray): TouchSettings? {
            decode(data)?.let { return it }
            if (data.size < 3) return null
            val rest = data.copyOfRange(1, data.size)
            val count = data[0].toInt() and 0xFF
            // `[count][key][fun]…` where the count is the number of pairs.
            if (rest.size == count * 2) return decode(rest)
            // Count byte plus padding: accept any even remainder rather than drop the answer.
            if (rest.size % 2 == 0) return decode(rest)
            return null
        }
    }
}