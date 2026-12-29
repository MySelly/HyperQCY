package dev.hyperqcy.eq

import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.EqPresetCurve
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.EqCurveBand
import dev.hyperqcy.protocol.EqPanelPresets
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.asCurve
import dev.hyperqcy.protocol.withCurve
import dev.hyperqcy.protocol.heard
import dev.hyperqcy.protocol.heardGains
import dev.hyperqcy.protocol.isHeardKnown
import dev.hyperqcy.protocol.matchClassicLoudness
import dev.hyperqcy.protocol.matchLoudness
import dev.hyperqcy.protocol.shaped
import dev.hyperqcy.protocol.shapedClassicGains
import dev.hyperqcy.protocol.SoundShape

/** A whole equaliser state, for whichever kind of equaliser the headset has. */
sealed interface HeadsetEq {
    /** One entry per command: a shared curve, or one for each ear. */
    data class Parametric(val curves: List<EqSettings>) : HeadsetEq

    data class Graphic(val eq: ClassicEqualizer) : HeadsetEq
}

/** The H3S preset that switches its Spatial Sound mode on. Writing over it restarts the headset. */
internal const val SPATIAL_PRESET = 10

internal fun HeadsetEq.isSpatialSound(deviceName: String?): Boolean =
    this is HeadsetEq.Parametric &&
        deviceName.orEmpty().contains("h3s", ignoreCase = true) &&
        curves.any { it.index == SPATIAL_PRESET }

internal fun EqSettings?.isSpatialSound(deviceName: String?): Boolean =
    this != null && HeadsetEq.Parametric(listOf(this)).isSpatialSound(deviceName)

/** Whether the app knows what this sounds like, and so what adding to it would do. */
internal fun HeadsetEq.canBeShaped(deviceName: String?): Boolean = when (this) {
    is HeadsetEq.Parametric -> !isSpatialSound(deviceName) && curves.all { it.isHeardKnown(deviceName) }
    is HeadsetEq.Graphic -> eq.heardGains(deviceName) != null
}

internal fun HeadsetEq.shaped(shape: SoundShape, deviceName: String?, limitDb: Int): HeadsetEq {
    if (shape.isNeutral || !canBeShaped(deviceName)) return this
    return when (this) {
        is HeadsetEq.Parametric -> HeadsetEq.Parametric(curves.map { it.shaped(shape, deviceName, limitDb * 100) })
        is HeadsetEq.Graphic -> {
            val gains = eq.heardGains(deviceName) ?: return this
            HeadsetEq.Graphic(ClassicEqualizer(ClassicEqualizer.MODE_CUSTOM, shapedClassicGains(gains, shape, limitDb)))
        }
    }
}

/** The same equaliser with nothing raised or lowered. */
internal fun HeadsetEq.flat(): HeadsetEq = when (this) {
    is HeadsetEq.Parametric -> HeadsetEq.Parametric(
        curves.map { curve ->
            curve.copy(
                index = EqPreset.CUSTOM_INDEX,
                masterGainCentiDb = 0,
                bands = curve.bands.map { it.copy(gainCentiDb = 0) },
            )
        },
    )
    is HeadsetEq.Graphic -> HeadsetEq.Graphic(ClassicEqualizer.flat())
}

/** Both at the loudness of the quieter one, so that a comparison is not won by volume. */
internal fun HeadsetEq.levelWith(other: HeadsetEq, deviceName: String?): Pair<HeadsetEq, HeadsetEq> {
    if (this is HeadsetEq.Parametric && other is HeadsetEq.Parametric && curves.size == other.curves.size) {
        val pairs = curves.zip(other.curves) { a, b -> matchLoudness(a.heard(deviceName), b.heard(deviceName)) }
        return HeadsetEq.Parametric(pairs.map { it.first }) to HeadsetEq.Parametric(pairs.map { it.second })
    }
    if (this is HeadsetEq.Graphic && other is HeadsetEq.Graphic) {
        val a = eq.heardGains(deviceName) ?: return this to other
        val b = other.eq.heardGains(deviceName) ?: return this to other
        val (first, second) = matchClassicLoudness(a, b)
        return HeadsetEq.Graphic(ClassicEqualizer(ClassicEqualizer.MODE_CUSTOM, first)) to
            HeadsetEq.Graphic(ClassicEqualizer(ClassicEqualizer.MODE_CUSTOM, second))
    }
    return this to other
}

/**
 * Selects preset [index] on this curve.
 *
 * The H3S applies a preset only when its bands are sent with the index; it kept the previous
 * curve when only the index byte changed.
 */
internal fun EqSettings.selecting(deviceName: String?, index: Int): EqSettings {
    if (!deviceName.orEmpty().contains("h3s", ignoreCase = true)) return withPreset(index)
    val curve = EqPanelPresets.curveFor(deviceName, index)
    return when {
        curve != null -> withCurve(index, curve)
        EqPreset.isCustom(deviceName, index) && bands.isNotEmpty() -> withCurve(EqPreset.CUSTOM_INDEX, asCurve())
        else -> withPreset(index)
    }
}

/** The graphic equaliser with preset [index]; the custom slot keeps known gains or starts flat. */
internal fun ClassicEqualizer?.selecting(index: Int): ClassicEqualizer = when {
    (index and 0xFF) != ClassicEqualizer.MODE_CUSTOM -> (this ?: ClassicEqualizer.flat()).presetSelection(index)
    // The preset filler would be stored as a literal +127 dB boost.
    this == null || isPresetFill -> ClassicEqualizer.flat()
    else -> withMode(ClassicEqualizer.MODE_CUSTOM)
}

/** The curve as something to draw, or null when nobody knows it. */
internal fun HeadsetEq.heardCurve(deviceName: String?): EqPresetCurve? = when (this) {
    is HeadsetEq.Parametric -> curves.firstOrNull()?.takeIf { it.isHeardKnown(deviceName) }?.heard(deviceName)?.asCurve()
    is HeadsetEq.Graphic -> eq.heardGains(deviceName)?.let(::graphicCurve)
}

internal fun graphicCurve(gains: List<Int>) = EqPresetCurve(
    name = "",
    bands = gains.mapIndexed { i, gain ->
        EqCurveBand(ClassicEqualizer.BAND_FREQUENCIES_HZ[i], gain.toFloat())
    },
)

/** Text form for storage: the bytes the headset itself would be sent. */
internal object HeadsetEqCodec {
    fun encode(eq: HeadsetEq): String = when (eq) {
        is HeadsetEq.Parametric -> "p;" + eq.curves.joinToString(";") { "${it.command}:${it.payload().hex()}" }
        is HeadsetEq.Graphic -> "g;${eq.eq.mode};" + eq.eq.gains.joinToString(",")
    }

    fun decode(text: String): HeadsetEq? = runCatching {
        val parts = text.split(';')
        when (parts.first()) {
            "p" -> HeadsetEq.Parametric(
                parts.drop(1).map { part ->
                    val (command, payload) = part.split(':')
                    requireNotNull(EqSettings.decode(command.toInt(), payload.unhex()))
                }.also { require(it.isNotEmpty()) },
            )
            "g" -> {
                val gains = parts[2].split(',').map(String::toInt)
                require(gains.size == ClassicEqualizer.BAND_COUNT)
                HeadsetEq.Graphic(ClassicEqualizer(parts[1].toInt() and 0xFF, gains))
            }
            else -> null
        }
    }.getOrNull()

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    private fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
