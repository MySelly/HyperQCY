package dev.hyperqcy.protocol

import java.util.Calendar
import java.util.TimeZone

/**
 * Toggle writes use two different byte conventions on the same command family:
 *
 * * [ToggleCommand.Convention.ONE_TWO] — `[1=on, 2=off]`, the OpenQCY `Toggle` helper
 *   and the APK `RuerDataBean` / `DiyanshiDataBean` / `SleepDataBean` /
 * * `TestModeDataBean` builders (in-ear detection 6, game mode 9, monitor 10,
 *   test mode 13, sleep 16, LDAC 35, multipoint 36, wind 42).
 * * [ToggleCommand.Convention.ZERO_ONE] — `[1=on, 0=off]`, the APK `setSingleValue`
 *   style used by `PeidaiDataBean.getCMDBytes` (wear detection 44) and
 *   `DataBean.getFlashLightCMD` (light 5); also LED switch 53 per its documented
 *   `[0|1]` payload.
 *
 * Reports always mean "on" when the first payload byte is `1` (`BoolDataBean.isOn` /
 * `RuerDataBean`), so both conventions decode the same way: anything but 1 is off.
 */
object ToggleCommand {
    enum class Convention {
        /** `[1=on, 2=off]` — OpenQCY `Toggle`, `*DataBean` 1|2 builders. */
        ONE_TWO,

        /** `[1=on, 0=off]` — APK `setSingleValue` style. */
        ZERO_ONE,
    }

    /** `[cmd, 1, on ? 1 : 2]` — OpenQCY `Toggle` / `RuerDataBean` family. */
    fun oneTwo(command: Int, enabled: Boolean): QcyCommand =
        QcyCommand(command, byteArrayOf(if (enabled) 1 else 2))

    /** `[cmd, 1, on ? 1 : 0]` — `setSingleValue` / `PeidaiDataBean` / flashlight. */
    fun zeroOne(command: Int, enabled: Boolean): QcyCommand =
        QcyCommand(command, byteArrayOf(if (enabled) 1 else 0))

    fun encode(enabled: Boolean, convention: Convention): ByteArray =
        byteArrayOf(
            when (convention) {
                Convention.ONE_TWO -> if (enabled) 1 else 2
                Convention.ZERO_ONE -> if (enabled) 1 else 0
            },
        )

    fun toCommand(command: Int, enabled: Boolean, convention: Convention): QcyCommand =
        QcyCommand(command, encode(enabled, convention))

    /** Decodes a toggle report: `1` is on, every other byte is off. */
    fun isOn(payload: ByteArray): Boolean? =
        payload.firstOrNull()?.let { (it.toInt() and 0xFF) == 1 }
}

/** Boolean feature state shared by the toggle commands. */
data class ToggleState(val enabled: Boolean) {
    fun encode(convention: ToggleCommand.Convention = ToggleCommand.Convention.ONE_TWO): ByteArray =
        ToggleCommand.encode(enabled, convention)

    companion object {
        fun decode(payload: ByteArray): ToggleState? =
            ToggleCommand.isOn(payload)?.let { ToggleState(it) }
    }
}

/**
 * Wear detection ("佩戴") as carried by [QcyCommandId.WEARING_DETECTION].
 *
 * `PeidaiDataBean.getCMDBytes(enable, musicIndex, ancIndex[, toneEnable])` writes
 * `[0|1, music, anc(, tone)]` — the enable byte follows the 0|1 convention — while
 * OpenQCY `SetWearingDetection` writes the enable as 1|2 and the optional tone byte as
 * `0x01`/`0x02`. Both decode identically (`== 1` means on). [toCommand] emits the APK
 * enable convention and the OpenQCY tone convention, preserving the music and ANC
 * action bytes.
 *
 * The APK's builder always puts a length byte of 3 in front of the payload even when
 * the tone byte is present; HyperQCY's [QcyCommand] writes the true payload length.
 */
data class WearDetection(
    val enabled: Boolean,
    val musicAction: Int,
    val ancAction: Int,
    val toneEnable: Boolean? = null,
) {
    init {
        require(musicAction in 0..0xFF) { "music action out of range: $musicAction" }
        require(ancAction in 0..0xFF) { "anc action out of range: $ancAction" }
    }

    fun encode(): ByteArray {
        val tone = toneEnable
        return if (tone == null) {
            byteArrayOf(if (enabled) 1 else 0, musicAction.toByte(), ancAction.toByte())
        } else {
            byteArrayOf(
                if (enabled) 1 else 0,
                musicAction.toByte(),
                ancAction.toByte(),
                if (tone) 1 else 2,
            )
        }
    }

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.WEARING_DETECTION, encode())

    companion object {
        /** Parses the 3- or 4-byte report. */
        fun decode(payload: ByteArray): WearDetection? {
            if (payload.size != 3 && payload.size != 4) return null
            return WearDetection(
                enabled = payload[0].toInt() and 0xFF == 1,
                musicAction = payload[1].toInt() and 0xFF,
                ancAction = payload[2].toInt() and 0xFF,
                toneEnable = if (payload.size == 4) payload[3].toInt() and 0xFF == 1 else null,
            )
        }
    }
}

/**
 * Auto power-off ([QcyCommandId.AUTO_POWER_OFF]).
 *
 * Write `PowerManagerDataBean.getPowerCMD(minutes)` = `[lo, hi, 0, 0]` (u16 LE minutes).
 * Report `[powerTime u16 LE, curTime u16 LE]`; `0xFFFF` means "never".
 */
data class AutoPowerOff(
    val minutes: Int,
    val currentMinutes: Int = 0,
) {
    init {
        require(minutes in 0..0xFFFF) { "minutes out of range: $minutes" }
        require(currentMinutes in 0..0xFFFF) { "current minutes out of range: $currentMinutes" }
    }

    /** True when the countdown is disabled. */
    val isNever: Boolean
        get() = minutes == NEVER

    fun encode(): ByteArray = byteArrayOf(
        minutes.toByte(),
        (minutes shr 8).toByte(),
        currentMinutes.toByte(),
        (currentMinutes shr 8).toByte(),
    )

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.AUTO_POWER_OFF, encode())

    companion object {
        /** u16 LE value meaning "never power off". */
        const val NEVER = 0xFFFF

        fun decode(payload: ByteArray): AutoPowerOff? {
            if (payload.size < 4) return null
            val power = (payload[0].toInt() and 0xFF) or ((payload[1].toInt() and 0xFF) shl 8)
            val current = (payload[2].toInt() and 0xFF) or ((payload[3].toInt() and 0xFF) shl 8)
            return AutoPowerOff(power, current)
        }
    }
}

/**
 * Power-off delay after the headset loses its connection
 * ([QcyCommandId.STANDBY], the vendor panel's "power off after disconnect").
 *
 * The H3S panel offers 5, 10, 30 and 60 minutes plus off, and its report is a u16 LE
 * minute count: the 2026-12-15 probe answered `05 00` (5 minutes). `0xFFFF` disables it.
 */
data class DisconnectPowerOff(val minutes: Int) {
    init {
        require(minutes in 0..0xFFFF) { "minutes out of range: $minutes" }
    }

    /** True when the headset never powers off on its own. */
    val isOff: Boolean
        get() = minutes == OFF

    fun encode(): ByteArray = byteArrayOf(
        minutes.toByte(),
        (minutes shr 8).toByte(),
    )

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.STANDBY, encode())

    companion object {
        /** u16 LE value meaning "do not power off". */
        const val OFF = 0xFFFF

        /** Choices the H3S panel lists, in order. */
        val PANEL_CHOICES = listOf(5, 10, 30, 60)

        fun decode(payload: ByteArray): DisconnectPowerOff? {
            if (payload.size < 2) return null
            val minutes = (payload[0].toInt() and 0xFF) or ((payload[1].toInt() and 0xFF) shl 8)
            return DisconnectPowerOff(minutes)
        }
    }
}

/**
 * Prompt (tone) volume ([QcyCommandId.TONE_VOLUME], APK "TONEVOLUME", OpenQCY
 * `SetPromptVolume`). Report `[current, max]` — hardware transcript `FF041D02040F`
 * decodes as current 4 / max 15; write sends `[current]`.
 */
data class PromptVolume(
    val current: Int,
    val max: Int = 100,
) {
    init {
        require(current in 0..0xFF) { "current out of range: $current" }
        require(max in 0..0xFF) { "max out of range: $max" }
    }

    /** Payload of the report: `[current, max]`. */
    fun encode(): ByteArray = byteArrayOf(current.toByte(), max.toByte())

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.TONE_VOLUME, byteArrayOf(current.toByte()))

    companion object {
        fun decode(payload: ByteArray): PromptVolume? {
            if (payload.isEmpty()) return null
            val current = payload[0].toInt() and 0xFF
            val max = if (payload.size >= 2 && payload[1].toInt() != 0) payload[1].toInt() and 0xFF else 100
            return PromptVolume(current, max)
        }
    }
}

/**
 * Voice prompt language ([QcyCommandId.VOICE_NAME], panel `promptModel`).
 *
 * The panel lists four-byte ASCII codes as hex — `4A4C3030` (`JL00`) English and `4A4C3031`
 * (`JL01`) Chinese; the generic panel uses `WQ00`/`WQ01`. The same bytes are written and
 * reported.
 */
enum class PromptLanguage(val code: String, val label: String) {
    ENGLISH("JL00", "English"),
    CHINESE("JL01", "Chinese");

    fun encode(): ByteArray = code.toByteArray(Charsets.US_ASCII)

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.VOICE_NAME, encode())

    companion object {
        fun decode(payload: ByteArray): PromptLanguage? {
            val text = payload.toString(Charsets.US_ASCII)
                .trim { it == '\u0000' || it.isWhitespace() }
            return entries.firstOrNull { language ->
                val shortCode = language.code.takeLast(2)
                text == language.code || text == "WQ$shortCode"
            }
        }
    }
}

/**
 * Stereo balance ([QcyCommandId.BALANCE], `BalanceDataBean.getBalanceCMD`).
 *
 * The wire byte is a percentage, not a raw 0..255 position: the vendor UI hands
 * `setBalanceValue` a 0..100 value (`EQInfoFragment` passes `progress * 100 / max` and its
 * reset button writes 50), `BalanceDataBean` casts it straight to a byte, and the readback
 * is scaled back with `curBalance * max / 100`. So [CENTRE] is 50 and a headset reporting
 * 50 is centred — reading 128 as centre, as HyperQCY used to, pinned the thumb to the far
 * left because 50 sits at a fifth of a 0..255 track.
 */
data class Balance(val value: Int) {
    init {
        require(value in 0..100) { "balance out of range: $value" }
    }

    fun encode(): ByteArray = byteArrayOf(value.toByte())

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.BALANCE, encode())

    companion object {
        /** Percentage value that leaves both channels at full level. */
        const val CENTRE = 50

        fun decode(payload: ByteArray): Balance? =
            payload.firstOrNull()?.let { Balance((it.toInt() and 0xFF).coerceIn(0, 100)) }
    }
}

/**
 * Bluetooth pair name ([QcyCommandId.PAIR_NAME], `PairnameDataBean`).
 * Write the UTF-8 bytes of the name; the report is UTF-8 until NUL.
 */
data class PairName(val name: String) {
    fun encode(): ByteArray = name.toByteArray(Charsets.UTF_8)

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.PAIR_NAME, encode())

    companion object {
        fun decode(payload: ByteArray): PairName {
            val end = payload.indexOfFirst { it == 0.toByte() }.let { if (it < 0) payload.size else it }
            return PairName(String(payload, 0, end, Charsets.UTF_8))
        }
    }
}

/**
 * Ear volume ([QcyCommandId.VOLUME], APK `VolumeDataBean`).
 * Report `[left, right, max]`; write `getVoiceCMD(left, right)` = `[left, right, 0]`.
 */
data class Volume(
    val left: Int,
    val right: Int,
    val max: Int = 0,
) {
    init {
        require(left in 0..0xFF) { "left out of range: $left" }
        require(right in 0..0xFF) { "right out of range: $right" }
        require(max in 0..0xFF) { "max out of range: $max" }
    }

    /** Effective volume, matching `VolumeDataBean.getVolume`. */
    val effective: Int
        get() = maxOf(left, right)

    /** Report payload `[left, right, max]`. */
    fun encode(): ByteArray = byteArrayOf(left.toByte(), right.toByte(), max.toByte())

    fun toCommand(): QcyCommand =
        QcyCommand(QcyCommandId.VOLUME, byteArrayOf(left.toByte(), right.toByte(), 0))

    companion object {
        fun decode(payload: ByteArray): Volume? {
            if (payload.size < 3) return null
            return Volume(
                left = payload[0].toInt() and 0xFF,
                right = payload[1].toInt() and 0xFF,
                max = payload[2].toInt() and 0xFF,
            )
        }
    }
}

/** One RGB LED colour. */
data class RgbColor(val red: Int, val green: Int, val blue: Int) {
    init {
        require(red in 0..0xFF && green in 0..0xFF && blue in 0..0xFF) {
            "RGB component out of range: $red,$green,$blue"
        }
    }

    /** Packed `0xRRGGBB`, the form `LEDEffectDataBean.getColors` stores. */
    fun packed(): Int = (red shl 16) or (green shl 8) or blue

    companion object {
        fun fromPacked(value: Int): RgbColor = RgbColor(
            red = (value shr 16) and 0xFF,
            green = (value shr 8) and 0xFF,
            blue = value and 0xFF,
        )
    }
}

/**
 * LED effect ([QcyCommandId.LED_EFFECT], `LEDEffectDataBean`).
 * Report `[speed, bright, effectIndex, RGB triples…]`;
 * write `getLEDEffectCMD(speed, bright, effect, colors…)` = `[speed, bright, effect, RGB…]`.
 */
data class LedEffect(
    val speed: Int,
    val brightness: Int,
    val effectIndex: Int,
    val colors: List<RgbColor> = emptyList(),
) {
    init {
        require(speed in 0..0xFF) { "speed out of range: $speed" }
        require(brightness in 0..0xFF) { "brightness out of range: $brightness" }
        require(effectIndex in 0..0xFF) { "effect index out of range: $effectIndex" }
    }

    fun encode(): ByteArray {
        val result = ByteArray(3 + colors.size * 3)
        result[0] = speed.toByte()
        result[1] = brightness.toByte()
        result[2] = effectIndex.toByte()
        colors.forEachIndexed { i, color ->
            val offset = 3 + i * 3
            result[offset] = color.red.toByte()
            result[offset + 1] = color.green.toByte()
            result[offset + 2] = color.blue.toByte()
        }
        return result
    }

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.LED_EFFECT, encode())

    companion object {
        fun decode(payload: ByteArray): LedEffect? {
            if (payload.size < 3 || (payload.size - 3) % 3 != 0) return null
            val colors = (3 until payload.size step 3).map { offset ->
                RgbColor(
                    red = payload[offset].toInt() and 0xFF,
                    green = payload[offset + 1].toInt() and 0xFF,
                    blue = payload[offset + 2].toInt() and 0xFF,
                )
            }
            return LedEffect(
                speed = payload[0].toInt() and 0xFF,
                brightness = payload[1].toInt() and 0xFF,
                effectIndex = payload[2].toInt() and 0xFF,
                colors = colors,
            )
        }
    }
}

/**
 * Compactness / eartip-fit test ([QcyCommandId.COMPACTNESS], `CompactnessDataBean`).
 *
 * The only live writer in QCY 4.0.7 is `QCYConnectManager.setCompactnessEnable(mac, on)`,
 * which sends **three identical bytes** on cmd 17 — JieLi `sendCustomCMD([17, 3, on, on, on])`,
 * A001 `sendBleData(..., [-1, 5, 17, 3, on, on, on])`. The test always measures both ears.
 *
 * `CompactnessDataBean.getCompactnessCMD(left, right)` = `[left?1:2, right?1:2]` exists in
 * the APK but is never called; a per-ear write modelled on it does not match the wire.
 *
 * Report `[status, leftResult, rightResult]`: `status` 0 = ready, 2 = result. Result codes
 * map to the APK's `txt_compactness_result0..3` — 3 = "Good Fit", 2 and 1 = "Poor Fit",
 * anything else = "Test Failed".
 */
data class Compactness(
    val status: Int = 0,
    val leftResult: Int = 0,
    val rightResult: Int = 0,
) {
    companion object {
        const val STATUS_READY = 0
        const val STATUS_RESULT = 2

        /** Write payload `[on, on, on]` — `setCompactnessEnable`. */
        fun enableCommand(enabled: Boolean): QcyCommand {
            val on: Byte = if (enabled) 1 else 0
            return QcyCommand(QcyCommandId.COMPACTNESS, byteArrayOf(on, on, on))
        }

        fun decode(payload: ByteArray): Compactness? {
            if (payload.size < 3) return null
            return Compactness(
                status = payload[0].toInt() and 0xFF,
                leftResult = payload[1].toInt() and 0xFF,
                rightResult = payload[2].toInt() and 0xFF,
            )
        }
    }
}

/**
 * AI ANC state ([QcyCommandId.AI_ANC], `AIANCSettingDataBean`).
 * Report `[status, noiseScene, mode, subScene, noiseValue(, touchIndex)]`.
 * [QcyCommandId.AI_ANC_CFG] / [QcyCommandId.AI_ANC_CFG2] repeat the 5-byte shape
 * as a list (`AIANCConfigDataBean`).
 */
data class AiAncState(
    val status: Int,
    val noiseScene: Int,
    val mode: Int,
    val subScene: Int,
    val noiseValue: Int,
    val touchIndex: Int = 0,
) {
    fun encode(): ByteArray {
        val result = ByteArray(6)
        result[0] = status.toByte()
        result[1] = noiseScene.toByte()
        result[2] = mode.toByte()
        result[3] = subScene.toByte()
        result[4] = noiseValue.toByte()
        result[5] = touchIndex.toByte()
        return result
    }

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.AI_ANC, encode())

    /**
     * The 5-byte config-slot form used by command 86 writes (`setAIANCConfig`):
     * `[status, noiseScene, mode, subScene, noiseValue]`. No touch-index byte.
     */
    fun configCommand(): QcyCommand = QcyCommand(
        QcyCommandId.AI_ANC_CFG2,
        byteArrayOf(
            status.toByte(),
            noiseScene.toByte(),
            mode.toByte(),
            subScene.toByte(),
            noiseValue.toByte(),
        ),
    )

    companion object {
        /** `AIANCSettingDataBean` status 0: the adaptive process is still running. */
        const val STATUS_LEARNING = 0

        /** `AIANCSettingDataBean` status 4: AI ANC is off. */
        const val STATUS_DISABLED = 4

        /** `AIANCConfigDataBean` rejects anything shorter than this and parses exactly 9 slots. */
        const val CONFIG_LIST_BYTES = 45
        const val CONFIG_SLOT_COUNT = 9

        /**
         * `setAIANCEnable(mac, z)` — the APK always sends this fixed blob and never
         * preserves mode / subScene / noiseValue across the toggle.
         */
        fun enableCommand(enabled: Boolean): QcyCommand =
            AiAncState(
                status = if (enabled) STATUS_LEARNING else STATUS_DISABLED,
                noiseScene = 0,
                mode = 0,
                subScene = 0,
                noiseValue = 0,
                touchIndex = 1,
            ).toCommand()

        fun decode(payload: ByteArray): AiAncState? {
            if (payload.size < 5) return null
            return AiAncState(
                status = payload[0].toInt() and 0xFF,
                noiseScene = payload[1].toInt() and 0xFF,
                mode = payload[2].toInt() and 0xFF,
                subScene = payload[3].toInt() and 0xFF,
                noiseValue = payload[4].toInt() and 0xFF,
                touchIndex = if (payload.size > 5) payload[5].toInt() and 0xFF else 0,
            )
        }

        /** Parses the packed config-list payloads of commands 85 / 86. */
        fun decodeList(payload: ByteArray): List<AiAncState>? {
            if (payload.isEmpty() || payload.size % 5 != 0) return null
            return payload.toList().chunked(5).map { chunk ->
                decode(chunk.toByteArray()) ?: return null
            }
        }

        /**
         * `AIANCConfigDataBean.setReceiveData`: a payload shorter than 45 bytes is
         * rejected (null); an all-zero payload means "no config" and decodes as an
         * empty list; anything else parses exactly the first 45 bytes as 9 slots.
         */
        fun decodeConfigList(payload: ByteArray): List<AiAncState>? {
            if (payload.size < CONFIG_LIST_BYTES) return null
            if (payload.all { it == 0.toByte() }) return emptyList()
            return decodeList(payload.copyOf(CONFIG_LIST_BYTES))
        }
    }
}

/**
 * AI ANC preview session ([QcyCommandId.AI_ANC_PREVIEW], `setAIANCPreview`).
 * Write-only 4-byte opcodes the device never answers: enter on opening the config
 * screen, apply on every change, exit on close.
 */
object AiAncPreview {
    const val ENTER = 1
    const val APPLY = 2
    const val EXIT = 3

    fun command(
        op: Int,
        mode: Int = 0,
        subScene: Int = 0,
        noiseValue: Int = 0,
    ): QcyCommand = QcyCommand(
        QcyCommandId.AI_ANC_PREVIEW,
        byteArrayOf(op.toByte(), mode.toByte(), subScene.toByte(), noiseValue.toByte()),
    )
}

/**
 * Music playback state ([QcyCommandId.MUSIC_STATE], `MusicStatusDataBean`):
 * musicID u32 LE `[0..3]`, isPlaying `[4]==1`, playMode `[5]`.
 */
data class MusicState(
    val musicId: Long,
    val isPlaying: Boolean,
    val playMode: Int,
) {
    fun encode(): ByteArray = byteArrayOf(
        musicId.toByte(),
        (musicId shr 8).toByte(),
        (musicId shr 16).toByte(),
        (musicId shr 24).toByte(),
        if (isPlaying) 1 else 0,
        playMode.toByte(),
    )

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.MUSIC_STATE, encode())

    companion object {
        fun decode(payload: ByteArray): MusicState? {
            if (payload.size < 6) return null
            val id = (payload[0].toLong() and 0xFF) or
                ((payload[1].toLong() and 0xFF) shl 8) or
                ((payload[2].toLong() and 0xFF) shl 16) or
                ((payload[3].toLong() and 0xFF) shl 24)
            return MusicState(
                musicId = id,
                isPlaying = payload[4].toInt() == 1,
                playMode = payload[5].toInt() and 0xFF,
            )
        }
    }
}

/**
 * Transport actions for [QcyCommandId.MUSIC_ACTION] (`PlayDataBean.getMusicControlCMD`).
 * Note these are NOT the [TouchAction] ids: the APK uses 1 play, 2 off/pause,
 * 3 previous, 4 next.
 */
enum class MusicAction(val wireId: Int, val label: String) {
    PLAY(1, "Play"),
    PAUSE(2, "Pause"),
    PREVIOUS(3, "Previous track"),
    NEXT(4, "Next track");

    fun toCommand(): QcyCommand =
        QcyCommand(QcyCommandId.MUSIC_ACTION, byteArrayOf(wireId.toByte()))

    companion object {
        fun fromWire(value: Int): MusicAction? = entries.firstOrNull { it.wireId == value }
    }
}

/**
 * Clock sync ([QcyCommandId.SYNC_TIME]): `[yy, mm, dd, hh, min, sec, weekdayBitmask]`.
 * The year is stored as an offset from 2000 and the weekday as a bit mask where bit 0
 * is Monday (as the QCYHeadsetClient sync-time writer emits).
 */
data class SyncTime(
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val second: Int,
    val weekdayMask: Int,
) {
    fun encode(): ByteArray = byteArrayOf(
        (year - 2000).toByte(),
        month.toByte(),
        day.toByte(),
        hour.toByte(),
        minute.toByte(),
        second.toByte(),
        weekdayMask.toByte(),
    )

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.SYNC_TIME, encode())

    companion object {
        /** Builds a sync payload from a calendar; Monday = bit 0 … Sunday = bit 6. */
        fun from(calendar: Calendar): SyncTime {
            val isoDay = calendar.get(Calendar.DAY_OF_WEEK) // Sunday = 1
            val mondayFirst = if (isoDay == Calendar.SUNDAY) 7 else isoDay - 1
            return SyncTime(
                year = calendar.get(Calendar.YEAR),
                month = calendar.get(Calendar.MONTH) + 1,
                day = calendar.get(Calendar.DAY_OF_MONTH),
                hour = calendar.get(Calendar.HOUR_OF_DAY),
                minute = calendar.get(Calendar.MINUTE),
                second = calendar.get(Calendar.SECOND),
                weekdayMask = 1 shl (mondayFirst - 1),
            )
        }

        /** Builds a sync payload for the current time in [timeZone]. */
        fun now(timeZone: TimeZone = TimeZone.getDefault()): SyncTime =
            from(Calendar.getInstance(timeZone))

        fun decode(payload: ByteArray): SyncTime? {
            if (payload.size < 7) return null
            return SyncTime(
                year = 2000 + (payload[0].toInt() and 0xFF),
                month = payload[1].toInt() and 0xFF,
                day = payload[2].toInt() and 0xFF,
                hour = payload[3].toInt() and 0xFF,
                minute = payload[4].toInt() and 0xFF,
                second = payload[5].toInt() and 0xFF,
                weekdayMask = payload[6].toInt() and 0xFF,
            )
        }
    }
}

/**
 * Firmware version ([QcyCommandId.VERSION], `VersionDataBean`): 6 bytes with the left
 * earbud version `x.y.z` in `[0..2]` and the right in `[3..5]`. A 3-byte payload is a
 * single shared version.
 */
data class FirmwareVersion(
    val left: Triple<Int, Int, Int>,
    val right: Triple<Int, Int, Int>? = null,
) {
    val leftString: String
        get() = "${left.first}.${left.second}.${left.third}"

    val rightString: String?
        get() = right?.let { "${it.first}.${it.second}.${it.third}" }

    companion object {
        fun decode(payload: ByteArray): FirmwareVersion? {
            if (payload.size < 3) return null
            val left = Triple(
                payload[0].toInt() and 0xFF,
                payload[1].toInt() and 0xFF,
                payload[2].toInt() and 0xFF,
            )
            val right = if (payload.size >= 6) {
                Triple(
                    payload[3].toInt() and 0xFF,
                    payload[4].toInt() and 0xFF,
                    payload[5].toInt() and 0xFF,
                )
            } else {
                null
            }
            return FirmwareVersion(left, right)
        }
    }
}

/**
 * Hearing-health reading ([QcyCommandId.HEAR_HEALTH]). The APK decodes the 4-byte
 * report into one integer with a mixed-endian shuffle
 * (`SingleDataBean` + the `getDataBean` special case): byte0 is the most significant
 * byte, then byte1, then byte3, then byte2.
 */
data class HearHealth(val value: Long) {
    fun encode(): ByteArray = byteArrayOf(
        (value shr 24).toByte(),
        (value shr 16).toByte(),
        (value shr 8).toByte(),
        value.toByte(),
    )

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.HEAR_HEALTH, encode())

    companion object {
        fun decode(payload: ByteArray): HearHealth? {
            if (payload.size < 4) return null
            val value = ((payload[0].toLong() and 0xFF) shl 24) or
                ((payload[1].toLong() and 0xFF) shl 16) or
                ((payload[3].toLong() and 0xFF) shl 8) or
                (payload[2].toLong() and 0xFF)
            return HearHealth(value)
        }
    }
}

/**
 * Game-mode config blob ([QcyCommandId.GAME_CONFIG], panel type 112
 * `GameModeConfigActivity`).
 *
 * The APK writes two independent 0|1 flags in one shot:
 * `[gameModeEnabled, tipEnabled]`. The second flag is a real toggle on the config
 * screen (the checkable row labelled by the server-defined `confTip` field), not a
 * reserved byte — HyperQCY used to hardcode it to 0 and silently force it off.
 */
data class GameConfig(
    val enabled: Boolean,
    val tipEnabled: Boolean = false,
) {
    fun encode(): ByteArray = byteArrayOf(
        if (enabled) 1 else 0,
        if (tipEnabled) 1 else 0,
    )

    fun toCommand(): QcyCommand = QcyCommand(QcyCommandId.GAME_CONFIG, encode())

    companion object {
        fun decode(payload: ByteArray): GameConfig? {
            if (payload.size < 2) return null
            return GameConfig(
                enabled = payload[0].toInt() == 1,
                tipEnabled = payload[1].toInt() == 1,
            )
        }
    }
}

/**
 * Command builders for the settings that are plain bytes on the wire: the one-byte
 * panel values and the simple toggles. Each documents its convention.
 */
object SettingsCommands {
    /** `[cmd, 1, value]` — `setSingleValue` wrapper for the panel-defined modes. */
    fun singleValue(command: Int, value: Int): QcyCommand {
        require(value in 0..0xFF) { "value out of range: $value" }
        return QcyCommand(command, byteArrayOf(value.toByte()))
    }

    /** In-ear detection ([QcyCommandId.IN_EAR_DETECTION]) — ONE_TWO (`RuerDataBean`). */
    fun inEarDetection(enabled: Boolean): QcyCommand =
        ToggleCommand.oneTwo(QcyCommandId.IN_EAR_DETECTION, enabled)

    /** Game mode ([QcyCommandId.GAME_MODE]) — ONE_TWO (`DiyanshiDataBean` / OpenQCY). */
    fun gameMode(enabled: Boolean): QcyCommand =
        ToggleCommand.oneTwo(QcyCommandId.GAME_MODE, enabled)

    /** Game mode on firmware that expects 0|1 instead of 1|2. */
    fun gameModeZeroOne(enabled: Boolean): QcyCommand =
        ToggleCommand.zeroOne(QcyCommandId.GAME_MODE, enabled)

    /**
     * Game-mode config blob ([QcyCommandId.GAME_CONFIG]): `[enabled?1:0, tip?1:0]`.
     * Both bytes are live toggles on the APK's type-112 screen — see [GameConfig].
     */
    fun gameConfig(enabled: Boolean, tipEnabled: Boolean = false): QcyCommand =
        GameConfig(enabled, tipEnabled).toCommand()

    /** Monitor / transparency toggle ([QcyCommandId.MONITOR]) — ONE_TWO. */
    fun monitor(enabled: Boolean): QcyCommand =
        ToggleCommand.oneTwo(QcyCommandId.MONITOR, enabled)

    /** Sleep mode ([QcyCommandId.SLEEP_MODE]) — ONE_TWO. */
    fun sleepMode(enabled: Boolean): QcyCommand =
        ToggleCommand.oneTwo(QcyCommandId.SLEEP_MODE, enabled)

    /** Test mode ([QcyCommandId.TEST_MODE]) — ONE_TWO (`TestModeDataBean`). */
    fun testMode(enabled: Boolean): QcyCommand =
        ToggleCommand.oneTwo(QcyCommandId.TEST_MODE, enabled)

    /** LDAC ([QcyCommandId.LDAC]) — ONE_TWO (OpenQCY `SetLdac`). */
    fun ldac(enabled: Boolean): QcyCommand =
        ToggleCommand.oneTwo(QcyCommandId.LDAC, enabled)

    /** Multipoint ([QcyCommandId.MORE_DEVICE]) — ONE_TWO (OpenQCY `SetMultipoint`). */
    fun multipoint(enabled: Boolean): QcyCommand =
        ToggleCommand.oneTwo(QcyCommandId.MORE_DEVICE, enabled)

    /** Wind detection ([QcyCommandId.WIND_DETECTION]) — ONE_TWO (OpenQCY 0x2A). */
    fun windDetection(enabled: Boolean): QcyCommand =
        ToggleCommand.oneTwo(QcyCommandId.WIND_DETECTION, enabled)

    /** LED switch ([QcyCommandId.LED_SWITCH]) — ZERO_ONE, documented `[0|1]`. */
    fun ledSwitch(enabled: Boolean): QcyCommand =
        ToggleCommand.zeroOne(QcyCommandId.LED_SWITCH, enabled)

    /** Spatial audio ([QcyCommandId.SPACE_AUDIO]) — ZERO_ONE (`setSingleValue`). */
    fun spaceAudio(enabled: Boolean): QcyCommand =
        ToggleCommand.zeroOne(QcyCommandId.SPACE_AUDIO, enabled)

    /**
     * Spatial audio mode ([QcyCommandId.SPACE_AUDIO_MODE]), one byte.
     *
     * The value's meaning and how many modes exist are defined by the headset's
     * control panel, not by the protocol; the APK only addresses this id through
     * panel entries.
     */
    fun spaceAudioMode(value: Int): QcyCommand = singleValue(QcyCommandId.SPACE_AUDIO_MODE, value)

    /** Music / sound mode ([QcyCommandId.MUSIC_MODE]), one byte. */
    fun musicMode(value: Int): QcyCommand = singleValue(QcyCommandId.MUSIC_MODE, value)

    /** Environment adaptation ([QcyCommandId.ENV_ADAPTATION]), one byte. */
    fun envAdaptation(value: Int): QcyCommand = singleValue(QcyCommandId.ENV_ADAPTATION, value)

    /** Focus mode ([QcyCommandId.FOCUS_MODE]), one byte. */
    fun focusMode(value: Int): QcyCommand = singleValue(QcyCommandId.FOCUS_MODE, value)

    /** In-ear sensitivity ([QcyCommandId.INEAR_SENSITIVITY]), one byte. */
    fun inEarSensitivity(value: Int): QcyCommand = singleValue(QcyCommandId.INEAR_SENSITIVITY, value)

    /** LED mode id ([QcyCommandId.LED_MODE]), one byte. */
    fun ledMode(value: Int): QcyCommand = singleValue(QcyCommandId.LED_MODE, value)

    /**
     * Play mode ([QcyCommandId.PLAY_MODE]), one byte.
     *
     * Panel-defined like [spaceAudioMode]: the APK ships no label table for it, so
     * the app presents raw device values.
     */
    fun playMode(value: Int): QcyCommand = singleValue(QcyCommandId.PLAY_MODE, value)

    /** TWS enable ([QcyCommandId.TWS_ENABLE]), one byte. */
    fun twsEnable(value: Int): QcyCommand = singleValue(QcyCommandId.TWS_ENABLE, value)

    /** Play a prompt tone ([QcyCommandId.TONE_PLAY]), one byte id. */
    fun tonePlay(value: Int): QcyCommand = singleValue(QcyCommandId.TONE_PLAY, value)

    /** Max EQ band count ([QcyCommandId.MAXEQ_COUNT]), one byte. */
    fun maxEqCount(value: Int): QcyCommand = singleValue(QcyCommandId.MAXEQ_COUNT, value)

    /** Prompt volume write: `[current]` ([QcyCommandId.TONE_VOLUME]). */
    fun promptVolume(current: Int): QcyCommand = PromptVolume(current).toCommand()

    /** Auto power-off write ([QcyCommandId.AUTO_POWER_OFF]); [AutoPowerOff.NEVER] disables. */
    fun autoPowerOff(minutes: Int): QcyCommand = AutoPowerOff(minutes).toCommand()

    /** Power-off delay after a disconnect write ([QcyCommandId.STANDBY]). */
    fun disconnectPowerOff(minutes: Int): QcyCommand = DisconnectPowerOff(minutes).toCommand()

    /** Balance write ([QcyCommandId.BALANCE]). */
    fun balance(value: Int): QcyCommand = Balance(value).toCommand()

    /** Pair name write ([QcyCommandId.PAIR_NAME]). */
    fun pairName(name: String): QcyCommand = PairName(name).toCommand()

    /** Volume write ([QcyCommandId.VOLUME]): `[left, right, 0]`. */
    fun volume(left: Int, right: Int): QcyCommand = Volume(left, right).toCommand()

    /** Wear detection write ([QcyCommandId.WEARING_DETECTION]). */
    fun wearDetection(setting: WearDetection): QcyCommand = setting.toCommand()

    /** LED effect write ([QcyCommandId.LED_EFFECT]). */
    fun ledEffect(effect: LedEffect): QcyCommand = effect.toCommand()

    /** Key / touch function map ([QcyCommandId.KEY_FUNCTION]) — same pairs as [TouchSettings]. */
    fun keyFunctions(settings: TouchSettings): QcyCommand =
        QcyCommand(QcyCommandId.KEY_FUNCTION, settings.encode())

    /**
     * Head-gesture master enable ([QcyCommandId.HEAD_ACTION]) — one byte, `1` on /
     * `0` off, exactly what `setSingleValue(mac, 80, enabled ? 1 : 0)` writes.
     */
    fun headActionEnable(enabled: Boolean): QcyCommand =
        singleValue(QcyCommandId.HEAD_ACTION, if (enabled) 1 else 0)

    /**
     * One head-gesture assignment ([QcyCommandId.SENSOR_CONFIG]) — `[eventId, funCmd]`.
     *
     * The APK writes a **single pair per change** (`setHeadAction` →
     * `setBytesValue(mac, 81, [eventID, funCmd])`) and then re-requests cmd 81 so the
     * device's own map comes back authoritative. Never send the whole map.
     */
    fun headAction(eventId: Int, funCmd: Int): QcyCommand {
        require(eventId in 0..0xFF) { "event id out of range: $eventId" }
        require(funCmd in 0..0xFF) { "function id out of range: $funCmd" }
        return QcyCommand(
            QcyCommandId.SENSOR_CONFIG,
            byteArrayOf(eventId.toByte(), funCmd.toByte()),
        )
    }

    /** Clock sync ([QcyCommandId.SYNC_TIME]). */
    fun syncTime(time: SyncTime): QcyCommand = time.toCommand()

    /**
     * Factory commands (`DataBean.getResetDefaultCMD` / `getClearPairCMD` /
     * `getFactoryResetCMD`): a zero-length payload on commands 1, 2 and 3.
     */
    fun resetDefault(): QcyCommand = QcyCommand(QcyCommandId.RESET_DEFAULT, byteArrayOf(0))

    /** Clear pairing ([QcyCommandId.CLEAR_PAIR]). */
    fun clearPairing(): QcyCommand = QcyCommand(QcyCommandId.CLEAR_PAIR, byteArrayOf(0))

    /** Factory reset ([QcyCommandId.FACTORY_RESET]). */
    fun factoryReset(): QcyCommand = QcyCommand(QcyCommandId.FACTORY_RESET, byteArrayOf(0))

    /** Flashlight / case LED flash ([QcyCommandId.LIGHT]) — ZERO_ONE. */
    fun flashlight(on: Boolean): QcyCommand =
        ToggleCommand.zeroOne(QcyCommandId.LIGHT, on)

    /** Alarm add ([QcyCommandId.ALARM]) — `[1, id, enable, hour, minute, cycle, 5]`. */
    fun addAlarm(alarm: Alarm): QcyCommand = alarm.toAddCommand()

    /** Alarm edit ([QcyCommandId.ALARM]) — `[3, …]`. Also used for the enable toggle. */
    fun editAlarm(alarm: Alarm): QcyCommand = alarm.toEditCommand()

    /** Alarm delete ([QcyCommandId.ALARM]) — `[2, id, 0, 0, 0, 0, 0]`. */
    fun deleteAlarm(id: Int): QcyCommand = Alarm.deleteCommand(id)

    /**
     * Paired-phone action ([QcyCommandId.PHONE_INFO]) — `[action, mac(6)]`, the body
     * `QCYConnectManager.setPhoneBTAction` builds. See [PairedPhone.Action].
     */
    fun phoneAction(action: PairedPhone.Action, mac: String): QcyCommand =
        PairedPhone.actionCommand(action, mac)

    /** Connect a paired phone ([PairedPhone.Action.CONNECT]). */
    fun connectPhone(mac: String): QcyCommand = PairedPhone.connectCommand(mac)

    /** Unpair a phone ([PairedPhone.Action.DELETE]). */
    fun deletePhone(mac: String): QcyCommand = PairedPhone.deleteCommand(mac)

    /** Drop a phone's active link without unpairing ([PairedPhone.Action.DISCONNECT]). */
    fun disconnectPhone(mac: String): QcyCommand = PairedPhone.disconnectCommand(mac)

    /** Ask the device to push command [command] ([QcyCommandId.REQUEST_DATA]). */
    fun request(command: Int): QcyCommand =
        QcyCommand(QcyCommandId.REQUEST_DATA, byteArrayOf(command.toByte()))

    /** Decodes any one-byte report; used for the panel-defined single-value features. */
    fun decodeSingleValue(payload: ByteArray): Int? =
        payload.firstOrNull()?.let { it.toInt() and 0xFF }
}