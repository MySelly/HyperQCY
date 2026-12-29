package dev.hyperqcy.protocol

import dev.hyperqcy.protocol.autoeq.AutoEq
import dev.hyperqcy.protocol.autoeq.AutoEqFilter
import dev.hyperqcy.protocol.autoeq.AutoEqFilterType
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Bass, vocals and treble in whole decibels, on top of whatever curve is chosen. */
data class ToneSetting(val bassDb: Int = 0, val vocalDb: Int = 0, val trebleDb: Int = 0) {
    val isFlat: Boolean get() = bassDb == 0 && vocalDb == 0 && trebleDb == 0

    fun clamped() = ToneSetting(
        bassDb.coerceIn(-LIMIT_DB, LIMIT_DB),
        vocalDb.coerceIn(-LIMIT_DB, LIMIT_DB),
        trebleDb.coerceIn(-LIMIT_DB, LIMIT_DB),
    )

    companion object {
        const val LIMIT_DB = 6
    }
}

/**
 * How far the quiet-listening correction is turned up, in [STEPS] steps.
 *
 * Ears lose the lowest and highest notes first as the volume goes down. The correction is full
 * at a fifth of the volume range and gone at three fifths. It moves in a few steps with a
 * little stickiness between them, because every step is a write to the headset.
 */
object QuietListening {
    const val STEPS = 4
    private const val FULL_AT = 0.20
    private const val GONE_AT = 0.60
    private const val STICKINESS = 0.03

    fun step(volume: Double, current: Int? = null): Int {
        val exact = ((GONE_AT - volume) / (GONE_AT - FULL_AT)).coerceIn(0.0, 1.0) * STEPS
        val next = exact.roundToInt()
        if (current == null || current !in 0..STEPS || next == current) return next
        val slack = STICKINESS / (GONE_AT - FULL_AT) * STEPS
        // The ends are plain facts (silent, loud); only the way between them is sticky.
        if (exact == 0.0 || exact == STEPS.toDouble()) return next
        return if (abs(exact - current) < 0.5 + slack) current else next
    }
}

/** Everything the app puts on top of the chosen curve. */
data class SoundShape(val tone: ToneSetting = ToneSetting(), val quietStep: Int = 0) {
    val isNeutral: Boolean get() = tone.isFlat && quietStep == 0

    private val filters: List<AutoEqFilter> = buildList {
        val quiet = quietStep.coerceIn(0, QuietListening.STEPS) / QuietListening.STEPS.toDouble()
        add(AutoEqFilterType.LOW_SHELF, 120.0, tone.bassDb.toDouble(), 0.7)
        add(AutoEqFilterType.PEAKING, 1_800.0, tone.vocalDb.toDouble(), 0.8)
        add(AutoEqFilterType.HIGH_SHELF, 6_500.0, tone.trebleDb.toDouble(), 0.7)
        add(AutoEqFilterType.LOW_SHELF, 100.0, 5.0 * quiet, 0.6)
        add(AutoEqFilterType.HIGH_SHELF, 9_000.0, 2.5 * quiet, 0.7)
    }

    /** What the shape adds at [frequencyHz], in dB. */
    fun responseDb(frequencyHz: Double): Double = filters.sumOf { AutoEq.filterResponseDb(it, frequencyHz) }

    private fun MutableList<AutoEqFilter>.add(type: AutoEqFilterType, hz: Double, gain: Double, q: Double) {
        if (gain != 0.0) add(AutoEqFilter(type, hz, gain, q))
    }
}

/** The points curves are compared at: evenly spaced by ear, inside what headsets reproduce. */
private val SAMPLE_POINTS_HZ: List<Double> = List(48) { 40.0 * (16_000.0 / 40.0).pow(it / 47.0) }

/** The loudest point of a curve, in dB; above zero it can distort on loud music. */
fun EqPresetCurve.peakDb(): Double = SAMPLE_POINTS_HZ.maxOf(::responseDb)

/**
 * How loud the curve makes ordinary music, in dB relative to a flat one.
 *
 * Music carries roughly the same energy in every octave, so the average power over evenly
 * spaced octaves is a fair stand-in for loudness.
 */
fun EqPresetCurve.loudnessDb(): Double =
    10 * log10(SAMPLE_POINTS_HZ.filter { it in 80.0..12_000.0 }.map { 10.0.pow(responseDb(it) / 10) }.average())

/**
 * The curve these settings make audible.
 *
 * While a preset is selected the reported bands can be anything; the vendor's own table is what
 * the headset plays.
 */
fun EqSettings.heard(deviceName: String?): EqSettings {
    if (index == EqPreset.CUSTOM_INDEX) return this
    val curve = EqPanelPresets.curveFor(deviceName, index) ?: return this
    return withCurve(index, curve)
}

/** The ten gains this equaliser makes audible, or null for a preset nobody has captured. */
fun ClassicEqualizer.heardGains(deviceName: String?): List<Int>? {
    if (isCustom) return gains.takeIf { !isPresetFill }
    val curve = EqPanelPresets.curveFor(deviceName, mode)
    if (curve != null && !curve.parametric && curve.bands.size == ClassicEqualizer.BAND_COUNT) {
        return curve.bands.map { it.gainDb.roundToInt() }
    }
    return gains.takeIf { !isPresetFill }
}

/**
 * Adds [shape] to a parametric curve by moving band gains, and lowers the master gain by as much
 * as the result got louder at its peak.
 *
 * The headset has no spare filters to put the shape in, so it is fitted: the gains that already
 * exist move until the response matches the sum. If the curve's own bands cannot follow, the
 * panel's ten-band grid is tried as well and the better fit wins.
 */
fun EqSettings.shaped(
    shape: SoundShape,
    deviceName: String?,
    limitCentiDb: Int,
    customIndex: Int = EqPreset.CUSTOM_INDEX,
): EqSettings {
    if (shape.isNeutral || bands.isEmpty()) return this
    val source = heard(deviceName)
    val base = source.asCurve()
    // The master gain stays out of the fit: it is level, not shape.
    val target = SAMPLE_POINTS_HZ.map { base.responseDb(it) - base.masterGainDb + shape.responseDb(it) }
    val own = fitGains(source.bands, target, limitCentiDb)
    val grid = EqPanelPresets.layoutFor(deviceName)
        ?.map { EqBand(it.frequencyHz, 0, (it.q * 100).roundToInt(), type = if (usesTypeByte) 2 else 0xFF) }
        ?.let { fitGains(it, target, limitCentiDb) }
    val fitted = if (grid != null && grid.errorDb + OWN_BANDS_PREFERENCE_DB < own.errorDb) grid else own

    val shapedCurve = copy(masterGainCentiDb = 0, bands = fitted.bands).asCurve()
    val basePeak = base.peakDb() - base.masterGainDb
    val louder = max(0.0, shapedCurve.peakDb() - max(0.0, basePeak))
    return copy(
        index = customIndex,
        masterGainCentiDb = (source.masterGainCentiDb - (louder * 100).roundToInt()).coerceAtLeast(MASTER_FLOOR_CENTI_DB),
        bands = fitted.bands,
    )
}

/** The same for a ten-band graphic equaliser, which has no master gain: all bands move down. */
fun shapedClassicGains(gains: List<Int>, shape: SoundShape, limitDb: Int): List<Int> {
    if (shape.isNeutral || gains.size != ClassicEqualizer.BAND_COUNT) return gains
    val raw = gains.mapIndexed { i, gain ->
        gain + shape.responseDb(ClassicEqualizer.BAND_FREQUENCIES_HZ[i].toDouble())
    }
    val louder = max(0.0, raw.max() - max(0.0, gains.max().toDouble()))
    val limit = max(limitDb, gains.maxOf { abs(it) }).coerceAtMost(ClassicEqualizer.GAIN_LIMIT_DB)
    return raw.map { (it - louder).roundToInt().coerceIn(-limit, limit) }
}

/** Lowers the louder of two curves so that comparing them compares sound, not volume. */
fun matchLoudness(first: EqSettings, second: EqSettings): Pair<EqSettings, EqSettings> {
    val difference = first.asCurve().loudnessDb() - second.asCurve().loudnessDb()
    val centi = (abs(difference) * 100).roundToInt()
    return if (difference > 0) first.quieter(centi) to second else first to second.quieter(centi)
}

private fun EqSettings.quieter(centiDb: Int) =
    if (centiDb == 0) this else copy(
        index = EqPreset.CUSTOM_INDEX,
        masterGainCentiDb = (masterGainCentiDb - centiDb).coerceAtLeast(MASTER_FLOOR_CENTI_DB),
    )

/** [matchLoudness] for ten-band gains, as far as whole steps and the band floor allow. */
fun matchClassicLoudness(first: List<Int>, second: List<Int>): Pair<List<Int>, List<Int>> {
    val difference = classicLoudness(first) - classicLoudness(second)
    val steps = abs(difference).roundToInt()
    fun List<Int>.quieter(): List<Int> {
        val room = (min() + ClassicEqualizer.GAIN_LIMIT_DB).coerceAtLeast(0)
        return map { it - steps.coerceAtMost(room) }
    }
    return if (difference > 0) first.quieter() to second else first to second.quieter()
}

private fun classicLoudness(gains: List<Int>): Double = EqPresetCurve(
    name = "",
    bands = gains.mapIndexed { i, gain -> EqCurveBand(ClassicEqualizer.BAND_FREQUENCIES_HZ[i], gain.toFloat()) },
).loudnessDb()

/** Our own floor; far enough down for any headroom, near enough that nothing goes silent. */
private const val MASTER_FLOOR_CENTI_DB = -2_000
private const val OWN_BANDS_PREFERENCE_DB = 0.25
private const val FIT_PASSES = 6

private class Fit(val bands: List<EqBand>, val errorDb: Double)

/**
 * Least squares over the sample points, linearised around the current gains and repeated, with a
 * small pull towards the starting gains so neighbouring bands do not fight each other.
 */
private fun fitGains(bands: List<EqBand>, target: List<Double>, limitCentiDb: Int): Fit {
    val filters = bands.map {
        AutoEqFilter(it.shape, it.frequencyHz.toDouble(), it.gainCentiDb / 100.0, max(0.1, it.qHundredths / 100.0))
    }
    val movable = filters.indices.filter { filters[it].type.hasGain }
    val start = filters.map { it.gainDb }
    val gains = start.toDoubleArray()
    fun response(i: Int, hz: Double, gain: Double = gains[i]) = AutoEq.filterResponseDb(filters[i].copy(gainDb = gain), hz)
    fun residuals() = SAMPLE_POINTS_HZ.mapIndexed { p, hz -> target[p] - filters.indices.sumOf { response(it, hz) } }

    if (movable.isNotEmpty()) {
        repeat(FIT_PASSES) {
            val residual = residuals()
            val slopes = movable.map { i ->
                SAMPLE_POINTS_HZ.map { hz -> response(i, hz, gains[i] + 0.5) - response(i, hz, gains[i] - 0.5) }
            }
            val n = movable.size
            val matrix = Array(n) { row ->
                DoubleArray(n + 1) { col ->
                    if (col == n) {
                        slopes[row].indices.sumOf { slopes[row][it] * residual[it] } +
                            RIDGE * (start[movable[row]] - gains[movable[row]])
                    } else {
                        slopes[row].indices.sumOf { slopes[row][it] * slopes[col][it] } + if (row == col) RIDGE else 0.0
                    }
                }
            }
            val move = solve(matrix)
            movable.forEachIndexed { k, i ->
                val limit = max(limitCentiDb / 100.0, abs(start[i]))
                gains[i] = (gains[i] + move[k]).coerceIn(-limit, limit)
            }
        }
    }
    val error = sqrt(residuals().map { it * it }.average())
    return Fit(
        bands.mapIndexed { i, band ->
            if (i in movable) band.copy(gainCentiDb = (gains[i] * 100).roundToInt()) else band
        },
        error,
    )
}

private const val RIDGE = 0.15

/** Gaussian elimination with pivoting; the ridge term keeps the matrix well away from singular. */
private fun solve(m: Array<DoubleArray>): DoubleArray {
    val n = m.size
    for (column in 0 until n) {
        val pivot = (column until n).maxBy { abs(m[it][column]) }
        m[column] = m[pivot].also { m[pivot] = m[column] }
        for (row in column + 1 until n) {
            val factor = m[row][column] / m[column][column]
            for (k in column..n) m[row][k] -= factor * m[column][k]
        }
    }
    val x = DoubleArray(n)
    for (row in n - 1 downTo 0) {
        x[row] = (m[row][n] - (row + 1 until n).sumOf { m[row][it] * x[it] }) / m[row][row]
    }
    return x
}

/** True when the audible curve is certain: the user's own, or a preset the vendor tables cover. */
fun EqSettings.isHeardKnown(deviceName: String?): Boolean =
    index == EqPreset.CUSTOM_INDEX || EqPanelPresets.curveFor(deviceName, index) != null
