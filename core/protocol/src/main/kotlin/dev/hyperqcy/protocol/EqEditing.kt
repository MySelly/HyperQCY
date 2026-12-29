package dev.hyperqcy.protocol

import dev.hyperqcy.protocol.autoeq.AutoEqFilterType
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** The ranges the band editor offers. Narrower than what the wire format can carry. */
object EqBandLimits {
    val FREQUENCY_HZ = 20..20_000

    /** Q 0.1 – 10, in hundredths. */
    val Q_HUNDREDTHS = 10..1_000

    /** The largest band count any captured control panel uses. */
    const val MAX_BANDS = 10
}

/** The band's shape, however the headset spelled it. */
val EqBand.shape: AutoEqFilterType get() = type.filterType()

/** True for shapes whose gain does something; the pass filters only have a corner and a Q. */
val AutoEqFilterType.hasGain: Boolean
    get() = this != AutoEqFilterType.LOW_PASS && this != AutoEqFilterType.HIGH_PASS

/** The same band with another shape, in the byte the vendor panels use. */
fun EqBand.withShape(shape: AutoEqFilterType): EqBand = copy(type = shape.wireType())

/**
 * Replaces one band as a user-tuned curve, held inside the editor's ranges.
 *
 * The shape is only kept on commands that carry it: a v1 record has no type byte, so a shelf
 * written there would come back as a peak and the drawing would be wrong from then on.
 */
fun EqSettings.withBand(
    bandIndex: Int,
    band: EqBand,
    limitCentiDb: Int,
    customIndex: Int = EqPreset.CUSTOM_INDEX,
): EqSettings {
    if (bandIndex !in bands.indices) return this
    return copy(
        index = customIndex,
        bands = bands.toMutableList().also { it[bandIndex] = band.cleaned(limitCentiDb, usesTypeByte) },
    )
}

/** Drops one band; the last one stays, because an empty curve cannot be written. */
fun EqSettings.withoutBand(bandIndex: Int, customIndex: Int = EqPreset.CUSTOM_INDEX): EqSettings {
    if (bandIndex !in bands.indices || bands.size <= 1) return this
    return copy(index = customIndex, bands = bands.filterIndexed { index, _ -> index != bandIndex })
}

/** True while another band fits. */
val EqSettings.canAddBand: Boolean get() = bands.size < EqBandLimits.MAX_BANDS

/**
 * Adds a flat peaking band in the widest gap, so it changes nothing until it is tuned and
 * lands where the curve has the least control.
 */
fun EqSettings.withNewBand(customIndex: Int = EqPreset.CUSTOM_INDEX): EqSettings {
    if (!canAddBand) return this
    val edges = (listOf(EqBandLimits.FREQUENCY_HZ.first, EqBandLimits.FREQUENCY_HZ.last) + bands.map { it.frequencyHz })
        .map { it.coerceIn(EqBandLimits.FREQUENCY_HZ) }
        .sorted()
    val (low, high) = edges.zipWithNext().maxBy { (a, b) -> ln(b.toDouble() / a) }
    val centre = exp((ln(low.toDouble()) + ln(high.toDouble())) / 2)
    val band = EqBand(
        frequencyHz = roundedFrequency(centre),
        gainCentiDb = 0,
        qHundredths = 100,
        type = if (usesTypeByte) AutoEqFilterType.PEAKING.wireType() else 0xFF,
    )
    return copy(index = customIndex, bands = (bands + band).sortedBy { it.frequencyHz })
}

/** Two significant digits, which is as fine as anyone reads a band's frequency. */
fun roundedFrequency(hz: Double): Int {
    val magnitude = 10.0.pow(kotlin.math.floor(kotlin.math.log10(hz.coerceAtLeast(1.0))) - 1)
    return ((hz / magnitude).roundToInt() * magnitude).roundToInt().coerceIn(EqBandLimits.FREQUENCY_HZ)
}

private fun EqBand.cleaned(limitCentiDb: Int, typed: Boolean) = EqBand(
    frequencyHz = frequencyHz.coerceIn(EqBandLimits.FREQUENCY_HZ),
    gainCentiDb = gainCentiDb.coerceIn(-limitCentiDb, limitCentiDb),
    qHundredths = qHundredths.coerceIn(EqBandLimits.Q_HUNDREDTHS),
    type = if (typed) type else 0xFF,
)
