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

    /**
     * Mode byte for the ADV info noise attribute on [deviceName].
     *
     * The T13 ANC control panel numbers its modes through `ancindex` — ANC ON `65`,
     * Transparency `3`, ANC OFF `2` — and the vendor app writes that value as the mode
     * byte, so the generic 0/1/2 mapping showed OFF as Transparency on that model.
     */
    fun advValueFor(deviceName: String?): Int =
        if (isT13Family(deviceName)) {
            when (this) {
                ANC -> T13_ADV_ANC
                TRANSPARENCY -> T13_ADV_TRANSPARENCY
                OFF -> T13_ADV_OFF
            }
        } else {
            advValue
        }

    companion object {
        /** T13 panel `ancindex` values for its ADV noise mode byte. */
        const val T13_ADV_ANC = 0x41
        const val T13_ADV_TRANSPARENCY = 3
        const val T13_ADV_OFF = 2

        fun isT13Family(deviceName: String?): Boolean =
            deviceName.orEmpty().contains("t13", ignoreCase = true)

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

        /** Parses the generic ADV info numbering; `3` is adaptive ANC, presented as ANC. */
        fun fromAdv(value: Int): NoiseMode? = when (value) {
            0 -> OFF
            1, 3 -> ANC
            2 -> TRANSPARENCY
            else -> null
        }

        /**
         * Parses the ADV noise mode byte for [deviceName].
         *
         * T13-family firmware uses its panel's `ancindex` values instead (65 ANC, 3
         * transparency, 2 off); `0`/`1` are still accepted as off/ANC in case a firmware
         * revision follows the generic table.
         */
        fun fromAdv(value: Int, deviceName: String?): NoiseMode? =
            if (isT13Family(deviceName)) {
                when (value) {
                    T13_ADV_ANC, 1 -> ANC
                    T13_ADV_TRANSPARENCY -> TRANSPARENCY
                    T13_ADV_OFF, 0 -> OFF
                    else -> null
                }
            } else {
                fromAdv(value)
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
 * Scene ids are model-specific. The old H3 panel (captured 2026-11-24) lists
 * Noisy `0x0101xx`, Commuting `0x0102xx`, Indoor `0x0103xx`, Wind `0x0104`, Adaptive
 * `0x0105`; the newer H3S panel (captured 2026-12-15) lists Indoor `0x0101xx`,
 * Commuting `0x0102xx`, Outdoor `0x0103xx`, Wind `0x0104`, Adaptive `0x0105` — there is
 * no Noisy scene at all, and `subScene 3` means the opposite thing. Use [scenesFor] and
 * [fromSubScene] with the model name; the enum's raw ids are the H3 values.
 *
 * | scene       | H3 subScene | H3S subScene |
 * |-------------|-------------|--------------|
 * | ADAPTIVE    | 0x05        | 0x05         |
 * | NOISY       | 0x01        | —            |
 * | OUTDOOR     | —           | 0x03         |
 * | COMMUTING   | 0x02        | 0x02         |
 * | INDOOR      | 0x03        | 0x01         |
 * | ANTI_WIND   | 0x04        | 0x04         |
 *
 * Transparency uses `(sub 0x01, noise 0x04)` and normal/off `(0x00, 0x00)`.
 */
enum class AncScene(val subScene: Int, val noiseValue: Int, val label: String) {
    ADAPTIVE(0x05, 0x00, "Adaptive"),
    NOISY(0x01, 0x02, "Noisy"),
    OUTDOOR(0x03, 0x02, "Outdoor"),
    COMMUTING(0x02, 0x02, "Commuting"),
    INDOOR(0x03, 0x02, "Indoor"),
    ANTI_WIND(0x04, 0x00, "Anti-wind");

    companion object {
        /** Scenes the H3S panel lists, in its display order. */
        private val H3S_SCENES = listOf(ADAPTIVE, OUTDOOR, COMMUTING, INDOOR, ANTI_WIND)

        /** Scenes the H3 panel lists, in its display order. */
        private val H3_SCENES = listOf(ADAPTIVE, NOISY, COMMUTING, INDOOR, ANTI_WIND)

        /**
         * Scenes [deviceName]'s control panel offers.
         *
         * The newer H3S firmware renamed the "Noisy" scene to "Outdoor" and swapped the
         * indoor id, so a model-agnostic list would label the wrong scene. Unknown models
         * keep the H3 list, which is also what the A001 path has always used.
         */
        fun scenesFor(deviceName: String?): List<AncScene> =
            if (isH3S(deviceName)) H3S_SCENES else H3_SCENES

        /**
         * The sub-scene byte [deviceName] writes for [scene].
         *
         * [AncScene.subScene] holds the H3 numbering. The H3S swapped Indoor and Outdoor,
         * so writes have to go through this function rather than the enum's raw value.
         */
        fun subSceneFor(deviceName: String?, scene: AncScene): Int =
            if (!isH3S(deviceName)) {
                scene.subScene
            } else {
                when (scene) {
                    ADAPTIVE -> 0x05
                    OUTDOOR, INDOOR -> if (scene == OUTDOOR) 0x03 else 0x01
                    COMMUTING -> 0x02
                    ANTI_WIND -> 0x04
                    NOISY -> 0x01
                }
            }

        /** The scene [deviceName] uses for [subScene], or null when the model has none. */
        fun fromSubScene(deviceName: String?, subScene: Int): AncScene? {
            val value = subScene and 0xFF
            return scenesFor(deviceName).firstOrNull { subSceneFor(deviceName, it) == value }
        }

        /** H3-numbered lookup, kept for callers without a device name. */
        fun fromSubScene(subScene: Int): AncScene? =
            H3_SCENES.firstOrNull { it.subScene == (subScene and 0xFF) }

        /**
         * Highest strength value [deviceName] accepts for [scene].
         *
         * The H3S panel gives adjustable scenes a 0..2 level and leaves Adaptive and
         * Anti-wind without one; `0` means the strength slider is hidden. Every other
         * model keeps the 0..100 percentage the app has always written.
         */
        fun maxLevelFor(deviceName: String?, scene: AncScene): Int = when {
            !deviceName.orEmpty().lowercase().let { it.contains("h3s") } -> 100
            scene == ADAPTIVE || scene == ANTI_WIND -> 0
            else -> 2
        }

        /** `QCY H3S app` and its ANC variant both normalise to this. */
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

    /** Model-aware [sceneOf]: the H3S and H3 panels number two of the five scenes differently. */
    fun sceneOf(setting: AncSetting, deviceName: String?): AncScene? =
        if (setting.mode == NoiseMode.ANC) AncScene.fromSubScene(deviceName, setting.subScene) else null

    /** Builds the [AncSetting] for an [AncScene] (mode ANC), H3 numbering. */
    fun forScene(scene: AncScene): AncSetting =
        AncSetting(NoiseMode.ANC, subScene = scene.subScene, level = scene.noiseValue)

    /** Model-aware [forScene]: the H3S writes some scenes on different sub-scene ids. */
    fun forScene(scene: AncScene, deviceName: String?): AncSetting =
        AncSetting(
            NoiseMode.ANC,
            subScene = AncScene.subSceneFor(deviceName, scene),
            level = scene.noiseValue,
        )
}
