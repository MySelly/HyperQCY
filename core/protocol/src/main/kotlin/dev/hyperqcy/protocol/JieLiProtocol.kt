package dev.hyperqcy.protocol

/**
 * The QCY half of the JieLi RCSP protocol: custom commands and ADV info attributes.
 *
 * JieLi headsets expose two different ways of reading state:
 *
 * * **Custom commands** (RCSP [RcspFrame.OPCODE_CUSTOM]) — used by newer firmware. A read
 *   request is `FE 01 <cmd>`; the response reuses the A001 body shape `[cmd][len][data…]`.
 * * **ADV info** (RCSP [RcspFrame.OPCODE_GET_ADV_INFO] / [RcspFrame.OPCODE_SET_ADV_INFO]) —
 *   used by older firmware. Attributes travel as `[len][type][value…]` triples.
 *
 * [JieLiCommands.battery] / [JieLiCommands.ancSetting] cover both paths.
 */
data class JieLiCustomResponse(val command: Int, val data: ByteArray)

object JieLiCommands {

    /** `[0xFE, 0x01, cmd]` — ask the headset to report custom command [cmd]. */
    fun read(command: Int): ByteArray =
        byteArrayOf(0xFE.toByte(), 0x01, command.toByte())

    /** `[cmd, len, data…]` — write custom command [cmd] with [data]. */
    fun write(command: Int, data: ByteArray): ByteArray =
        byteArrayOf(command.toByte(), data.size.toByte()) + data

    fun batteryRequest(): ByteArray = read(QcyCommandId.BATTERY)

    fun ancRequest(): ByteArray = read(QcyCommandId.ANC_SETTING)

    /**
     * `[23, 3, mode, subScene, level]` — set the noise-control state.
     *
     * The mode byte follows the A001 numbering (verified on an H3: `01` ANC,
     * `02` off, `03` transparency).
     */
    fun setAnc(setting: AncSetting): ByteArray =
        write(
            QcyCommandId.ANC_SETTING,
            byteArrayOf(
                setting.mode.customValue.toByte(),
                setting.subScene.toByte(),
                setting.level.toByte(),
            ),
        )

    /** Splits a custom response body `[cmd][len][data…]` into its parts. */
    fun parseResponse(payload: ByteArray): JieLiCustomResponse? {
        if (payload.isEmpty()) return null
        val command = payload[0].toInt() and 0xFF
        if (payload.size == 1) return JieLiCustomResponse(command, ByteArray(0))
        val length = payload[1].toInt() and 0xFF
        // A declared length longer than the frame means the firmware counted the header or
        // padded the value; keep whatever actually arrived rather than dropping the answer.
        val end = if (payload.size >= length + 2) length + 2 else payload.size
        return JieLiCustomResponse(command, payload.copyOfRange(2, end))
    }

    /** Battery levels from a custom response for [QcyCommandId.BATTERY]. */
    fun battery(payload: ByteArray): BatteryStatus? {
        val response = parseResponse(payload) ?: return null
        if (response.command != QcyCommandId.BATTERY) return null
        return BatteryStatus.decode(response.data)
    }

    /** ANC state from a custom response for [QcyCommandId.ANC_SETTING]. */
    fun ancSetting(payload: ByteArray): AncSetting? {
        val response = parseResponse(payload) ?: return null
        if (response.command != QcyCommandId.ANC_SETTING) return null
        val data = response.data
        if (data.size < 3) return null
        return AncSetting(
            mode = NoiseMode.fromCustom(data[0].toInt() and 0xFF) ?: return null,
            subScene = data[1].toInt() and 0xFF,
            level = data[2].toInt() and 0xFF,
        )
    }
}

/**
 * The handful of H3-specific exchanges verified against a real unit.
 *
 * The H3 answers a status handshake on opcode [RcspFrame.OPCODE_STATUS] with an
 * attribute-shaped battery report (`04 00 PP …`) and pushes its noise state as a
 * `17 03 …` payload on opcode [RcspFrame.OPCODE_CUSTOM].
 */
object H3Commands {

    /** `C1 | 00 00 0D 21` — the vendor app's status handshake. */
    fun statusQuery(sequence: Int): RcspPacket =
        RcspFrame.command(
            sequence = sequence,
            opCode = RcspFrame.OPCODE_STATUS,
            payload = byteArrayOf(0x00, 0x00, 0x0D, 0x21),
        )

    /** `FF | FE 01 17` — ask for the current noise-control state. */
    fun noiseQuery(sequence: Int): RcspPacket =
        RcspFrame.custom(sequence, JieLiCommands.ancRequest())

    /**
     * Aggregate battery percent from an ADV status report that carries the battery attribute.
     *
     * The attribute is the `[len = 4][type = 0][level][0][0]` triple, so the payload must
     * begin with `04 00`. Checking the prefix matters: an H3 sweep shows replies that carry
     * only the device name or the button map (`07 01 "QCY H3"`, `79 02 …`), where a blind
     * offset-2 read would report 81 % or 7 % battery.
     */
    fun batteryPercent(payload: ByteArray): Int? {
        if (payload.size < 4) return null
        val length = payload[0].toInt() and 0xFF
        val type = payload[1].toInt() and 0xFF
        if (length != 4 || type != 0) return null
        return (payload[2].toInt() and 0xFF).takeIf { it in 0..100 }
    }
}

/** One ADV info noise-control attribute (type 11). */
data class AdvNoiseMode(
    val mode: Int,
    val minGain: Int,
    val maxGain: Int,
    val currentGain: Int,
) {
    /** Current strength as 0..100, matching what the UI shows. */
    val levelPercent: Int
        get() = if (maxGain > minGain) {
            ((currentGain - minGain) * 100 / (maxGain - minGain)).coerceIn(0, 100)
        } else {
            0
        }

    val noiseMode: NoiseMode?
        get() = NoiseMode.fromAdv(mode)

    /** Model-aware variant: T13 firmware numbers its ADV modes 65/3/2 (ANC/transparency/off). */
    fun noiseModeFor(deviceName: String?): NoiseMode? = NoiseMode.fromAdv(mode, deviceName)

    /** True when the device has reported a usable gain window. */
    val hasGainWindow: Boolean
        get() = maxGain > minGain

    /** Encodes the attribute value `[mode][len=6][min BE16][max BE16][current BE16]`. */
    fun encode(): ByteArray = byteArrayOf(
        mode.toByte(),
        6,
        (minGain shr 8).toByte(), minGain.toByte(),
        (maxGain shr 8).toByte(), maxGain.toByte(),
        (currentGain shr 8).toByte(), currentGain.toByte(),
    )

    /**
     * Encodes only the mode — `[mode][len=0]`.
     *
     * The vendor SDK builds this exact payload when it forces a mode with
     * `new NoiseMode().setMode(i)` (no gain window set). It must not be replaced with a
     * fabricated `0..100` window: firmware that expects its own calibrated window treats
     * an invented one as garbage and ignores the write.
     */
    fun encodeModeOnly(): ByteArray = byteArrayOf(mode.toByte(), 0)

    companion object {
        fun decode(value: ByteArray): AdvNoiseMode? {
            if (value.isEmpty()) return null
            val mode = value[0].toInt() and 0xFF
            // Older JieLi firmware reports the bare mode with no gain window; the mode alone
            // is still enough to drive the ANC picker.
            if (value.size == 1) return AdvNoiseMode(mode, 0, 0, 0)
            val declared = value[1].toInt() and 0xFF
            // Some models count the length byte itself. Clamp to what actually arrived so a
            // short answer degrades to "mode known, strength unknown" instead of being dropped.
            val available = (value.size - 2).coerceAtMost(declared)
            if (available < 2) return AdvNoiseMode(mode, 0, 0, 0)
            var index = 2
            val min = readShort(value, index)
            index += 2
            val max = if (available >= 4) readShort(value, index).also { index += 2 } else 0
            val current = if (available >= 6) readShort(value, index) else 0
            return AdvNoiseMode(mode, min, max, current)
        }

        private fun readShort(data: ByteArray, index: Int): Int =
            ((data[index].toInt() and 0xFF) shl 8) or (data[index + 1].toInt() and 0xFF)
    }
}

/** State decoded from one ADV info response. */
data class AdvState(
    val battery: BatteryStatus? = null,
    val noise: AdvNoiseMode? = null,
    val touchSettings: TouchSettings? = null,
    /** Model name the headset reports in ADV attribute 1 (e.g. `QCY H3S`). */
    val name: String? = null,
    /**
     * Stereo balance as a percentage (0..100, 50 centred), decoded from attribute 12.
     *
     * Newer firmware (the H3S among them) answers command 22 with nothing and carries the
     * balance in ADV info instead; the H3S probe read `0x32` = 50 = centre there.
     */
    val balance: Int? = null,
    /**
     * Low-latency game mode, decoded from attribute 5 on old JieLi firmware (1 off, 2 on).
     *
     * The T13 ANC probe reported `5=02`; custom command 9 is ACKed empty on that unit, so
     * this attribute is the only state report it gives for the feature.
     */
    val gameMode: Boolean? = null,
    /**
     * Sleep mode / touch-enable toggle on old JieLi firmware, decoded from attribute 10.
     *
     * The vendor SDK's old-firmware branch writes `2` for on and `1` for off here (the
     * opposite of the custom command 16 bytes), and the T13 probe reported `10=02`.
     */
    val sleepMode: Boolean? = null,
    /**
     * Every attribute in the report, including the ones this app does not decode yet.
     *
     * Kept for the firmware probe: an ADV-era headset reports most of its state here, and an
     * unknown type is the only lead on a feature the stock control panel does not expose.
     */
    val attributes: Map<Int, ByteArray> = emptyMap(),
)

object JieLiAdvInfo {

    const val TYPE_BATTERY = 0
    const val TYPE_DEVICE_NAME = 1
    const val TYPE_NOISE_MODE = 11
    const val TYPE_TOUCH_SETTINGS = 2

    /** Old JieLi firmware game mode: 2 on, 1 off (see [JieLiLink.setGameMode]). */
    const val TYPE_GAME_MODE = 5

    /** Sleep mode / touch-enable toggle on old JieLi firmware: 2 on, 1 off. */
    const val TYPE_SLEEP_MODE = 10

    /** Stereo balance percentage, 50 centred (see [Balance]). */
    const val TYPE_BALANCE = 12

    /** Attribute mask bits, as understood by `GetADVInfoCmd`. */
    const val MASK_BATTERY = 1
    const val MASK_NOISE_MODE = 2048
    const val MASK_TOUCH_SETTINGS = 4
    const val MASK_BALANCE = 1 shl TYPE_BALANCE

    /** `-1` asks the device to report every attribute it supports. */
    const val MASK_ALL = -1

    /**
     * Parses the ADV info response payload — a sequence of `[len][type][value…]` triples,
     * where `len` is `value.size + 1`.
     */
    fun parse(payload: ByteArray): AdvState {
        var battery: BatteryStatus? = null
        var noise: AdvNoiseMode? = null
        var touch: TouchSettings? = null
        var name: String? = null
        var balance: Int? = null
        var gameMode: Boolean? = null
        var sleepMode: Boolean? = null
        val attributes = LinkedHashMap<Int, ByteArray>()
        var index = 0
        while (index + 2 <= payload.size) {
            val length = payload[index].toInt() and 0xFF
            if (length <= 0) break
            val type = payload[index + 1].toInt() and 0xFF
            val valueStart = index + 2
            val valueEnd = index + 1 + length
            if (valueEnd > payload.size) break
            val value = payload.copyOfRange(valueStart, valueEnd)
            attributes[type] = value
            when (type) {
                TYPE_BATTERY -> battery = BatteryStatus.decode(value)
                TYPE_NOISE_MODE -> noise = AdvNoiseMode.decode(value)
                TYPE_TOUCH_SETTINGS -> touch = decodeTouchValue(value)
                TYPE_DEVICE_NAME -> name = value.toString(Charsets.UTF_8)
                    .trim { it == '\u0000' || it.isWhitespace() }
                    .takeIf { it.isNotEmpty() }
                TYPE_BALANCE -> balance = value.firstOrNull()
                    ?.let { it.toInt() and 0xFF }
                    ?.takeIf { it in 0..100 }
                TYPE_GAME_MODE -> gameMode = when (value.firstOrNull()?.toInt()?.and(0xFF)) {
                    1 -> false
                    2 -> true
                    else -> null
                }
                TYPE_SLEEP_MODE -> sleepMode = when (value.firstOrNull()?.toInt()?.and(0xFF)) {
                    2, 0 -> true
                    1 -> false
                    else -> null
                }
            }
            index = valueEnd
        }
        return AdvState(battery, noise, touch, name, balance, gameMode, sleepMode, attributes)
    }

    /**
     * Old JieLi firmware stores mappings as `[ear(1/2), gesture(1..5), function]` triples.
     * Over-ear models (side `3` in the vendor panel) use the same triple for physical
     * buttons; those keep a packed id `(side shl 8) or key` so they cannot be confused with
     * the earbud gesture ids and can be written back on the same key.
     */
    private fun decodeTouchValue(value: ByteArray): TouchSettings? {
        if (value.isEmpty() || value.size % 3 != 0) return null
        val actions = LinkedHashMap<Int, Int>()
        for (offset in value.indices step 3) {
            val ear = value[offset].toInt() and 0xFF
            val gesture = value[offset + 1].toInt() and 0xFF
            val key = when {
                ear == 1 && gesture in 1..5 -> gesture * 2 - 1
                ear == 2 && gesture in 1..5 -> gesture * 2
                else -> (ear shl 8) or gesture
            }
            val function = value[offset + 2].toInt() and 0xFF
            actions[key] = if (function == 127) 0 else function
        }
        return actions.takeIf { it.isNotEmpty() }?.let(::TouchSettings)
    }

    /** Builds the ADV info value for [TYPE_NOISE_MODE]. */
    fun noiseValue(setting: AncSetting, deviceName: String? = null): ByteArray {
        // Mode only. Never invent a gain window: the level slider writes ADV type 11 with
        // the device-reported window, and everything else uses custom command 23.
        return AdvNoiseMode(setting.mode.advValueFor(deviceName), 0, 0, 0).encodeModeOnly()
    }
}
