package dev.hyperqcy.protocol.autoeq

import dev.hyperqcy.protocol.ClassicEqualizer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Biquad kinds used by AutoEq parametric profiles (Equalizer APO names). */
/**
 * Biquad shapes an equaliser band can use.
 *
 * AutoEq profiles only carry the first three; the QCY parametric panels also let a band be a
 * low-pass or high-pass ([LOW_PASS]/[HIGH_PASS]), which the curve preview needs to draw the
 * vendor's presets correctly.
 */
enum class AutoEqFilterType { PEAKING, LOW_SHELF, HIGH_SHELF, LOW_PASS, HIGH_PASS }

/** One biquad of an AutoEq parametric profile. */
data class AutoEqFilter(
    val type: AutoEqFilterType,
    val frequencyHz: Double,
    val gainDb: Double,
    val q: Double,
)

/**
 * A measured headphone correction curve, as published by the AutoEq project.
 *
 * The profile is a chain of biquad filters plus a preamp. AutoEq computes the filters for a
 * target curve from measurement data; this app evaluates that chain and fits the result onto
 * the fixed band grids QCY headsets actually have.
 */
data class AutoEqProfile(
    val name: String,
    val source: String,
    val preampDb: Double,
    val filters: List<AutoEqFilter>,
) {
    /**
     * Model name with the brand and the measurement variant stripped: `QCY H3 (ANC on)` and
     * `QCY H3` both give `h3`, so a profile can be suggested for the connected headset.
     */
    val modelKey: String
        get() = name
            .lowercase()
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .removePrefix("qcy ")
            .removeSuffix(" app")
            .trim()
}

/**
 * AutoEq profile parsing and response evaluation.
 *
 * The filter formulas and the response equation are ported from AutoEq's own PEQ model
 * (`autoeq/peq.py`), so the curve this app fits matches the one AutoEq publishes. Everything
 * here is pure: parsing and maths only, no device state.
 */
object AutoEq {

    /** AutoEq evaluates its filters at 48 kHz; the response model depends on it. */
    const val SAMPLE_RATE_HZ = 48_000.0

    private val FILTER_LINE = Regex(
        """^Filter\s+\d+:\s+(ON|OFF)\s+(\w+)\s+Fc\s+([0-9.]+)\s*Hz\s+Gain\s+(-?[0-9.]+)\s*dB\s+Q\s+([0-9.]+)$""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Parses an AutoEq `… ParametricEQ.txt` file.
     *
     * @param source measurement source shown in the UI (e.g. `Regan Cipher`)
     * @return null when the text contains no usable filters
     */
    fun parse(name: String, source: String, text: String): AutoEqProfile? {
        var preamp = 0.0
        val filters = mutableListOf<AutoEqFilter>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            when {
                line.startsWith("Preamp:", ignoreCase = true) -> {
                    preamp = line.substringAfter(':')
                        .removeSuffix("dB")
                        .trim()
                        .toDoubleOrNull()
                        ?: return null
                }

                line.startsWith("Filter", ignoreCase = true) -> {
                    parseFilter(line)?.let(filters::add)
                }
            }
        }
        if (filters.isEmpty()) return null
        return AutoEqProfile(name = name, source = source, preampDb = preamp, filters = filters)
    }

    private fun parseFilter(line: String): AutoEqFilter? {
        val match = FILTER_LINE.find(line) ?: return null
        if (!match.groupValues[1].equals("ON", ignoreCase = true)) return null
        val type = when (match.groupValues[2].uppercase()) {
            "PK" -> AutoEqFilterType.PEAKING
            "LSC", "LS" -> AutoEqFilterType.LOW_SHELF
            "HSC", "HS" -> AutoEqFilterType.HIGH_SHELF
            else -> return null
        }
        return AutoEqFilter(
            type = type,
            frequencyHz = match.groupValues[3].toDouble(),
            gainDb = match.groupValues[4].toDouble(),
            q = match.groupValues[5].toDouble(),
        )
    }

    /** Magnitude response of one biquad at [frequencyHz], in dB. */
    fun filterResponseDb(filter: AutoEqFilter, frequencyHz: Double): Double {
        val a = 10.0.pow(filter.gainDb / 40.0)
        val w0 = 2 * PI * filter.frequencyHz / SAMPLE_RATE_HZ
        val alpha = sin(w0) / (2 * filter.q)
        val cosW0 = cos(w0)

        val coefficients = when (filter.type) {
            AutoEqFilterType.PEAKING -> {
                val a0 = 1 + alpha / a
                doubleArrayOf(
                    (1 + alpha * a) / a0,          // b0
                    (-2 * cosW0) / a0,             // b1
                    (1 - alpha * a) / a0,          // b2
                    (-2 * cosW0) / a0,             // a1
                    (1 - alpha / a) / a0,          // a2
                )
            }

            AutoEqFilterType.LOW_SHELF -> {
                // Ported from AutoEq's LowShelf.biquad_coefficients; the signs differ from
                // the high shelf, which is what makes one lift the bass and the other the
                // treble.
                val rootA = sqrt(a)
                val a0 = (a + 1) + (a - 1) * cosW0 + 2 * rootA * alpha
                doubleArrayOf(
                    a * ((a + 1) - (a - 1) * cosW0 + 2 * rootA * alpha) / a0,
                    2 * a * ((a - 1) - (a + 1) * cosW0) / a0,
                    a * ((a + 1) - (a - 1) * cosW0 - 2 * rootA * alpha) / a0,
                    -2 * ((a - 1) + (a + 1) * cosW0) / a0,
                    ((a + 1) + (a - 1) * cosW0 - 2 * rootA * alpha) / a0,
                )
            }

            AutoEqFilterType.HIGH_SHELF -> {
                val rootA = sqrt(a)
                val a0 = (a + 1) - (a - 1) * cosW0 + 2 * rootA * alpha
                doubleArrayOf(
                    a * ((a + 1) + (a - 1) * cosW0 + 2 * rootA * alpha) / a0,
                    -2 * a * ((a - 1) + (a + 1) * cosW0) / a0,
                    a * ((a + 1) + (a - 1) * cosW0 - 2 * rootA * alpha) / a0,
                    2 * ((a - 1) - (a + 1) * cosW0) / a0,
                    ((a + 1) - (a - 1) * cosW0 - 2 * rootA * alpha) / a0,
                )
            }

            AutoEqFilterType.LOW_PASS -> {
                // RBJ cookbook low-pass; the band gain is unused, as on the vendor panels.
                val a0 = 1 + alpha
                doubleArrayOf(
                    (1 - cosW0) / 2 / a0,
                    (1 - cosW0) / a0,
                    (1 - cosW0) / 2 / a0,
                    -2 * cosW0 / a0,
                    (1 - alpha) / a0,
                )
            }

            AutoEqFilterType.HIGH_PASS -> {
                val a0 = 1 + alpha
                doubleArrayOf(
                    (1 + cosW0) / 2 / a0,
                    -(1 + cosW0) / a0,
                    (1 + cosW0) / 2 / a0,
                    -2 * cosW0 / a0,
                    (1 - alpha) / a0,
                )
            }
        }
        val b0 = coefficients[0]
        val b1 = coefficients[1]
        val b2 = coefficients[2]
        val a1 = coefficients[3]
        val a2 = coefficients[4]

        // AutoEq's magnitude equation, with a0 normalised to 1.
        val w = 2 * PI * frequencyHz / SAMPLE_RATE_HZ
        val phi = 4 * sin(w / 2).pow(2)
        val numerator = (b0 + b1 + b2).pow(2) +
            (b0 * b2 * phi - (b1 * (b0 + b2) + 4 * b0 * b2)) * phi
        val denominator = (1 + a1 + a2).pow(2) +
            (a2 * phi - (a1 * (1 + a2) + 4 * a2)) * phi
        if (denominator <= 0.0 || numerator <= 0.0) return 0.0
        return 10 * log10(numerator / denominator)
    }

    /**
     * Response of the whole chain at [frequencyHz], without the preamp.
     *
     * The preamp only scales the curve to avoid digital clipping, and the headset's own
     * equaliser has a fixed per-band range instead, so the fit below works on the shape.
     */
    fun responseDb(profile: AutoEqProfile, frequencyHz: Double): Double =
        profile.filters.sumOf { filterResponseDb(it, frequencyHz) }

    /**
     * Fits [profile] onto fixed [frequenciesHz] bands in whole decibels.
     *
     * Gains that would exceed [limitDb] are shifted down as a group, so a loud correction loses
     * level rather than its shape; the result is clamped into `±limitDb`.
     */
    fun bandGains(
        profile: AutoEqProfile,
        frequenciesHz: List<Int> = ClassicEqualizer.BAND_FREQUENCIES_HZ.toList(),
        limitDb: Int = ClassicEqualizer.GAIN_LIMIT_DB,
    ): List<Int> {
        val fitted = fit(profile, frequenciesHz, limitDb.toDouble())
        return fitted.map { it.roundToInt().coerceIn(-limitDb, limitDb) }
    }

    /**
     * Fits [profile] onto arbitrary bands in hundredths of a decibel, the unit a QCY
     * parametric equaliser carries. Bands are clamped to `±limitCentiDb`.
     */
    fun bandGainsCentiDb(
        profile: AutoEqProfile,
        frequenciesHz: List<Int>,
        limitCentiDb: Int = 1_270,
    ): List<Int> {
        val fitted = fit(profile, frequenciesHz, limitCentiDb / 100.0)
        return fitted.map { (it * 100).roundToInt().coerceIn(-limitCentiDb, limitCentiDb) }
    }

    private fun fit(profile: AutoEqProfile, frequenciesHz: List<Int>, limitDb: Double): List<Double> {
        if (frequenciesHz.isEmpty()) return emptyList()
        val raw = frequenciesHz.map { responseDb(profile, it.toDouble()) }
        val peak = raw.maxOrNull() ?: 0.0
        val shift = (peak - limitDb).coerceAtLeast(0.0)
        return raw.map { it - shift }
    }
}
