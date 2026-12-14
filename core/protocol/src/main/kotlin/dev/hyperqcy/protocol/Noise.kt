package dev.hyperqcy.protocol

/**
 * The noise-control modes QCY headsets expose.
 *
 * The wire numbering is not shared by every transport or command:
 *
 * * JieLi custom command `23` on the validated H3 path uses `1 = ANC, 2 = off,
 *   3 = transparency`;
 * * the simple A001 mode command `12` uses `0 = off, 1 = ANC, 3 = transparency`;
 * * the JieLi ADV info attribute numbers the same states `0 = off, 1 = ANC,
 *   2 = transparency`, with `3` as an adaptive ANC variant.
 *
 * [wireValue] is the H3 custom-command value, [simpleA001Value] the command-12 value,
 * and [advValue] the ADV info value.
 */
enum class NoiseMode(val wireValue: Int) {
    /** Active noise cancelling. */
    ANC(1),

    /** Pass-through / transparency. */
    TRANSPARENCY(3),

    /** Off ("JIANTING" in the A001 firmware strings). */
    OFF(2);

    /** Mode byte inside the H3 JieLi custom command `23`. */
    val customValue: Int
        get() = wireValue

    /** Simple QCY command 12 numbering; off is zero on the A001 path. */
    val simpleA001Value: Int
        get() = when (this) {
            ANC -> 1
            TRANSPARENCY -> 3
            OFF -> 0
        }

    /** Mode byte inside a JieLi ADV info noise attribute (type 11). */
    val advValue: Int
        get() = when (this) {
            ANC -> 1
            TRANSPARENCY -> 2
            OFF -> 0
        }

    companion object {
        /** Parses the validated H3 command-23 numbering. */
        fun fromWire(value: Int): NoiseMode? = entries.firstOrNull { it.wireValue == value }

        /** Parses the simple command-12 numbering (value 2 is Outdoor on some models). */
        fun fromSimpleA001(value: Int): NoiseMode? = when (value) {
            0 -> OFF
            1 -> ANC
            2, 3 -> TRANSPARENCY
            else -> null
        }

        /**
         * Parses the JieLi custom-command numbering. `2` is off, `3` transparency and
         * `0` is accepted as off for older builds that reuse the ADV numbering.
         */
        fun fromCustom(value: Int): NoiseMode? = when (value) {
            0, 2 -> OFF
            1 -> ANC
            3 -> TRANSPARENCY
            else -> null
        }

        /** Parses the ADV info numbering; `3` is adaptive ANC, presented as ANC. */
        fun fromAdv(value: Int): NoiseMode? = when (value) {
            0 -> OFF
            1, 3 -> ANC
            2 -> TRANSPARENCY
            else -> null
        }
    }
}

/**
 * Full ANC state as carried by [QcyCommandId.ANC_SETTING].
 *
 * @param mode active mode
 * @param subScene firmware sub-scene; 0 for off, 1 for the other modes on newer JieLi
 *   firmware
 * @param level cancellation strength (0..100 for A001, a small preset id on JieLi custom)
 */
data class AncSetting(
    val mode: NoiseMode,
    val subScene: Int = 0,
    val level: Int = 0,
) {
    init {
        require(subScene in 0..0xFF) { "sub-scene out of range: $subScene" }
        require(level in 0..0xFF) { "level out of range: $level" }
    }

    fun toCommand(): QcyCommand = QcyCommand(
        QcyCommandId.ANC_SETTING,
        byteArrayOf(mode.wireValue.toByte(), subScene.toByte(), level.toByte()),
    )

    companion object {
        fun fromPayload(payload: ByteArray): AncSetting? {
            if (payload.size < 3) return null
            val mode = NoiseMode.fromWire(payload[0].toInt() and 0xFF) ?: return null
            return AncSetting(
                mode = mode,
                subScene = payload[1].toInt() and 0xFF,
                level = payload[2].toInt() and 0xFF,
            )
        }
    }
}

/**
 * ANC cancellation scene, the sub-scene byte of [QcyCommandId.ANC_SETTING] while the
 * mode is ANC.
 *
 * Scene ids come from the vendor's own control-panel data for the H3
 * (`sysEQs`/ANC layout, captured 2026-11-24): the panel lists each scene as a
 * `[mode][scene][level]` command range —
 * Noisy `0x010100`–`0x010102`, Commuting `0x010200`–`0x010202`,
 * Indoor `0x010300`–`0x010302`, Wind `0x010400`, Adaptive `0x010500` — with
 * `0x010102` as the ANC default. That contradicts the OpenQCY name table
 * (which had Noisy/Indoor reversed); the vendor panel is authoritative for these models.
 *
 * | scene       | subScene | noiseValue |
 * |-------------|----------|------------|
 * | ADAPTIVE    | 0x05     | 0x00       |
 * | NOISY       | 0x01     | 0x02       |
 * | COMMUTING   | 0x02     | 0x02       |
 * | INDOOR      | 0x03     | 0x02       |
 * | ANTI_WIND   | 0x04     | 0x00       |
 *
 * Transparency uses `(sub 0x01, noise 0x04)` and normal/off `(0x00, 0x00)`.
 */
enum class AncScene(val subScene: Int, val noiseValue: Int, val label: String) {
    ADAPTIVE(0x05, 0x00, "Adaptive"),
    NOISY(0x01, 0x02, "Noisy"),
    COMMUTING(0x02, 0x02, "Commuting"),
    INDOOR(0x03, 0x02, "Indoor"),
    ANTI_WIND(0x04, 0x00, "Anti-wind");

    companion object {
        fun fromSubScene(subScene: Int): AncScene? = entries.firstOrNull { it.subScene == (subScene and 0xFF) }
    }
}

/** Commands related to noise control. */
object NoiseCommands {
    /** Switch mode without touching sub-scene or level. */
    fun setMode(mode: NoiseMode): QcyCommand =
        QcyCommand(QcyCommandId.NOISE_MODE, byteArrayOf(mode.simpleA001Value.toByte()))

    /** Set the full ANC state. */
    fun setAnc(setting: AncSetting): QcyCommand = setting.toCommand()

    /** Request the current noise level (device answers with [QcyCommandId.NOISE]). */
    fun requestLevel(): QcyCommand =
        QcyCommand(QcyCommandId.NOISE, byteArrayOf(0xFF.toByte()))

    /**
     * Full [QcyCommandId.ANC_SETTING] payload `[mode, subScene, noiseValue]` for one of
     * the [AncScene] presets (mode byte 1 = ANC).
     */
    fun ancScenePayload(scene: AncScene): ByteArray =
        byteArrayOf(NoiseMode.ANC.wireValue.toByte(), scene.subScene.toByte(), scene.noiseValue.toByte())

    /** The transparency payload `(3, 0x01, 0x04)` from the OpenQCY tables. */
    fun transparencyPayload(): ByteArray = byteArrayOf(3, 1, 4)

    /** The normal/off payload `(2, 0x00, 0x00)` from the OpenQCY tables. */
    fun offPayload(): ByteArray = byteArrayOf(2, 0, 0)

    /**
     * Parses the 3-byte [QcyCommandId.ANC_SETTING] payload, recognising the [AncScene]
     * triples as well as transparency and off. Returns null for unknown shapes.
     */
    fun parseAncSetting(payload: ByteArray): AncSetting? {
        if (payload.size < 3) return null
        val modeByte = payload[0].toInt() and 0xFF
        val subScene = payload[1].toInt() and 0xFF
        val noiseValue = payload[2].toInt() and 0xFF
        val mode = NoiseMode.fromWire(modeByte) ?: return null
        return AncSetting(mode = mode, subScene = subScene, level = noiseValue)
    }

    /** The [AncScene] of a parsed setting, when its mode is ANC and the sub-scene is known. */
    fun sceneOf(setting: AncSetting): AncScene? =
        if (setting.mode == NoiseMode.ANC) AncScene.fromSubScene(setting.subScene) else null

    /** Builds the [AncSetting] for an [AncScene] (mode ANC). */
    fun forScene(scene: AncScene): AncSetting =
        AncSetting(NoiseMode.ANC, subScene = scene.subScene, level = scene.noiseValue)
}
