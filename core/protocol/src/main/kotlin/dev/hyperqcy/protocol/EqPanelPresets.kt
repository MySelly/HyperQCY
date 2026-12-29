package dev.hyperqcy.protocol

import dev.hyperqcy.protocol.autoeq.AutoEq
import dev.hyperqcy.protocol.autoeq.AutoEqFilter
import dev.hyperqcy.protocol.autoeq.AutoEqFilterType
import kotlin.math.log10
import kotlin.math.roundToInt

/** One band of a vendor preset curve. [q] only matters on a parametric panel. */
data class EqCurveBand(
    val frequencyHz: Int,
    val gainDb: Float,
    val q: Float = 1f,
    val type: AutoEqFilterType = AutoEqFilterType.PEAKING,
)

/**
 * A named preset together with the curve the vendor control panel says it applies.
 *
 * The headset itself only stores a preset index and its own copy of the curve, so the app
 * cannot read a preset curve back while a preset is selected — the SDK equaliser reports
 * filler gains and the parametric EQ reports whatever the firmware keeps. These tables are
 * what the panel's `sys_eq` arrays carry, which is also what the stock app draws.
 *
 * Data source: the vendor control panels captured 2026-11-24 for the QCY H3
 * (`earphone_qcyh3`) and the QCY T13 ANC (`earphone_t13anc`). The H3 panel stores
 * parametric presets (`freq`/`q`/`eqs`/`mastergain`); the T13 panel stores plain ten-band
 * gain arrays. Preset order matches [EqPreset.DEFAULT_PRESETS].
 */
data class EqPresetCurve(
    val name: String,
    val bands: List<EqCurveBand>,
    val masterGainDb: Double = 0.0,
    val parametric: Boolean = false,
    /** Headset preset index this curve belongs to, when the panel does not number from 0. */
    val presetIndex: Int? = null,
) {
    init {
        require(bands.isNotEmpty()) { "a preset curve needs at least one band" }
    }

    /**
     * Response of the preset at [frequencyHz], in dB.
     *
     * Parametric presets are summed peaking biquads, the same magnitude equation AutoEq
     * uses; graphic presets are interpolated between band centres on a log-frequency axis,
     * which is how a graphic equaliser behaves between its fixed bands.
     */
    fun responseDb(frequencyHz: Double): Double {
        val hz = frequencyHz.coerceAtLeast(1.0)
        return masterGainDb + if (parametric) {
            bands.sumOf { band ->
                AutoEq.filterResponseDb(
                    AutoEqFilter(
                        type = band.type,
                        frequencyHz = band.frequencyHz.toDouble(),
                        gainDb = band.gainDb.toDouble(),
                        q = band.q.toDouble(),
                    ),
                    hz,
                )
            }
        } else {
            graphicResponseDb(hz)
        }
    }

    private fun graphicResponseDb(frequencyHz: Double): Double {
        val sorted = bands.sortedBy { it.frequencyHz }
        if (frequencyHz <= sorted.first().frequencyHz) return sorted.first().gainDb.toDouble()
        if (frequencyHz >= sorted.last().frequencyHz) return sorted.last().gainDb.toDouble()
        val upper = sorted.first { it.frequencyHz >= frequencyHz }
        val lower = sorted.last { it.frequencyHz <= frequencyHz }
        if (lower.frequencyHz == upper.frequencyHz) return lower.gainDb.toDouble()
        val x = log10(frequencyHz)
        val x0 = log10(lower.frequencyHz.toDouble())
        val x1 = log10(upper.frequencyHz.toDouble())
        val t = ((x - x0) / (x1 - x0)).coerceIn(0.0, 1.0)
        return lower.gainDb + (upper.gainDb - lower.gainDb) * t
    }
}

/** Preset curves and band layouts taken from the vendor control panels. */
object EqPanelPresets {
    /** The H3 panel's ten-band parametric layout: frequencies and the panel's Q values. */
    val H3_BAND_LAYOUT: List<EqCurveBand> = listOf(
        EqCurveBand(55, 0f, 0.4f),
        EqCurveBand(220, 0f, 1.2f),
        EqCurveBand(500, 0f, 1.5f),
        EqCurveBand(1_000, 0f, 1.5f),
        EqCurveBand(1_800, 0f, 1.2f),
        EqCurveBand(2_800, 0f, 0.8f),
        EqCurveBand(4_500, 0f, 1.2f),
        EqCurveBand(7_500, 0f, 1.2f),
        EqCurveBand(10_000, 0f, 1.2f),
        EqCurveBand(22_000, 0f, 1.2f),
    )

    /** The H3 panel's `sys_eq` presets. */
    val H3: List<EqPresetCurve> = listOf(
        parametric("Default", -5.5, listOf(55, 220, 500, 1_800, 2_800, 4_500, 7_500),
            listOf(0.4f, 0.8f, 0.7f, 1f, 0.8f, 1.3f, 1.2f),
            listOf(2.5f, -11f, 1f, 2.5f, 3f, 2f, 2.5f)),
        parametric("Pop", -5.5, listOf(55, 220, 500, 1_000, 1_800, 2_800, 7_500),
            listOf(0.4f, 1.2f, 1.5f, 1.5f, 1.2f, 0.8f, 1.2f),
            listOf(-3f, -12f, 1f, -1f, 2f, 3.5f, 3f)),
        parametric("Bass", -5.0, listOf(55, 220, 500, 1_000, 1_800, 2_800, 7_500),
            listOf(0.4f, 1.2f, 1.5f, 1.5f, 0.9f, 0.7f, 0.5f),
            listOf(6f, -9f, 1f, -1f, -3.5f, 0f, -4f)),
        parametric("Rock", -5.5, listOf(55, 220, 500, 1_000, 1_800, 2_800, 4_500, 7_500),
            listOf(0.4f, 0.7f, 0.7f, 1.5f, 0.7f, 0.8f, 0.7f, 0.7f),
            listOf(5.5f, -10f, 0f, -1f, 1.5f, 4f, 3f, 3f)),
        parametric("Soft", -5.5, listOf(55, 220, 500, 1_000, 1_800, 2_800, 7_500),
            listOf(0.7f, 1.2f, 1.5f, 1.5f, 1.2f, 0.8f, 1.2f),
            listOf(-1f, -12f, 1f, -1f, 2f, 2f, 2f)),
        parametric("Classic", -5.5, listOf(55, 220, 500, 1_000, 1_800, 2_800, 7_500),
            listOf(0.4f, 1.5f, 1.5f, 0.7f, 1.2f, 0.8f, 1.2f),
            listOf(4f, -5f, 1f, 2f, 2f, 2f, 3f)),
    )

    /** The T13 ANC panel's `sys_eq` presets on the SDK's fixed ten octave bands. */
    val T13: List<EqPresetCurve> = listOf(
        graphic("Default", listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
        graphic("Pop", listOf(-6, 5, -3, -2, 5, 4, -4, 5, 4, 0)),
        graphic("Bass", listOf(4, 4, 3, 1, 0, 0, 0, 0, 0, 0)),
        graphic("Rock", listOf(5, 4, 4, 2, 1, 0, 0, 0, 0, 0)),
        graphic("Soft", listOf(-1, -3, -3, 2, 4, 4, 3, 1, -1, 0)),
        graphic("Classic", listOf(6, 4, -2, -1, -4, 5, 1, 0, 0, 0)),
    )


    /**
     * The H3S panel's `sysEQ` presets (captured 2026-12-15). These are the curves the
     * H3S firmware stores for its presets; the QCY Audio 1.2.3 panel file carries a
     * different curve set that the headset does not match, so keep this table.
     *
     * This is the newer parametric panel: every preset lists its own nine or ten bands
     * with filter types (0 high-pass, 2 peaking, 3 high-shelf) and a -4 dB master gain.
     * Selecting a preset sends this curve with the preset's index, which is what makes the
     * H3S apply the stored preset instead of keeping the current bands. The panel numbers
     * presets from 1, so each curve carries its [presetIndex].
     */
    val H3S: List<EqPresetCurve> = listOf(
        EqPresetCurve(
            name = "Default",
            bands = listOf(
                EqCurveBand(30, 0.0f, 0.8f, AutoEqFilterType.HIGH_PASS),
                EqCurveBand(170, -17.0f, 0.6f, AutoEqFilterType.PEAKING),
                EqCurveBand(300, -2.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(700, 2.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(1200, -2.5f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(2800, 3.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(5000, 3.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(10000, -6.0f, 3.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(11000, 2.0f, 2.0f, AutoEqFilterType.HIGH_SHELF),
            ),
            masterGainDb = -4.0,
            parametric = true,
            presetIndex = 1,
        ),
        EqPresetCurve(
            name = "Pop",
            bands = listOf(
                EqCurveBand(30, 0.0f, 0.5f, AutoEqFilterType.HIGH_PASS),
                EqCurveBand(170, -17.0f, 0.4f, AutoEqFilterType.PEAKING),
                EqCurveBand(300, -2.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(700, 2.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(1200, -2.5f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(2800, 4.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(5000, 0.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(10000, -6.0f, 3.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(11000, 2.0f, 2.0f, AutoEqFilterType.HIGH_SHELF),
            ),
            masterGainDb = -4.0,
            parametric = true,
            presetIndex = 2,
        ),
        EqPresetCurve(
            name = "Bass",
            bands = listOf(
                EqCurveBand(70, 5.0f, 0.6f, AutoEqFilterType.PEAKING),
                EqCurveBand(170, -17.0f, 0.6f, AutoEqFilterType.PEAKING),
                EqCurveBand(300, -2.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(700, 2.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(1200, -2.5f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(2800, 0.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(5000, -6.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(10000, -6.0f, 3.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(11000, 0.0f, 0.7f, AutoEqFilterType.PEAKING),
            ),
            masterGainDb = -4.0,
            parametric = true,
            presetIndex = 3,
        ),
        EqPresetCurve(
            name = "Rock",
            bands = listOf(
                EqCurveBand(70, 3.0f, 0.5f, AutoEqFilterType.PEAKING),
                EqCurveBand(170, -17.0f, 0.6f, AutoEqFilterType.PEAKING),
                EqCurveBand(300, -2.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(700, 0.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(1200, -2.5f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(2800, 4.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(5000, 0.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(10000, -3.0f, 3.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(11000, 2.0f, 2.0f, AutoEqFilterType.HIGH_SHELF),
            ),
            masterGainDb = -4.0,
            parametric = true,
            presetIndex = 4,
        ),
        EqPresetCurve(
            name = "Soft",
            bands = listOf(
                EqCurveBand(30, 0.0f, 0.5f, AutoEqFilterType.HIGH_PASS),
                EqCurveBand(170, -17.0f, 0.6f, AutoEqFilterType.PEAKING),
                EqCurveBand(300, -2.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(700, 2.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(1200, -2.5f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(2800, 0.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(5000, -5.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(10000, -6.0f, 3.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(11000, 0.0f, 0.7f, AutoEqFilterType.PEAKING),
            ),
            masterGainDb = -4.0,
            parametric = true,
            presetIndex = 5,
        ),
        EqPresetCurve(
            name = "Classic",
            bands = listOf(
                EqCurveBand(30, 0.0f, 1.0f, AutoEqFilterType.HIGH_PASS),
                EqCurveBand(170, -14.0f, 0.6f, AutoEqFilterType.PEAKING),
                EqCurveBand(300, -2.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(700, 2.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(1200, -2.5f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(2800, 3.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(5000, -3.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(10000, -6.0f, 3.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(11000, 2.0f, 2.0f, AutoEqFilterType.HIGH_SHELF),
            ),
            masterGainDb = -4.0,
            parametric = true,
            presetIndex = 6,
        ),
        EqPresetCurve(
            name = "Spatial Sound",
            bands = listOf(
                EqCurveBand(30, 0.0f, 0.7f, AutoEqFilterType.HIGH_PASS),
                EqCurveBand(45, -3.0f, 0.7f, AutoEqFilterType.PEAKING),
                EqCurveBand(120, -7.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(220, -13.0f, 0.7f, AutoEqFilterType.PEAKING),
                EqCurveBand(900, 2.0f, 1.5f, AutoEqFilterType.PEAKING),
                EqCurveBand(1300, -5.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(2800, 3.0f, 1.8f, AutoEqFilterType.PEAKING),
                EqCurveBand(6000, 2.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(7500, -15.0f, 3.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(11000, -4.0f, 2.5f, AutoEqFilterType.PEAKING),
            ),
            masterGainDb = -4.0,
            parametric = true,
            presetIndex = 10,
        ),
        EqPresetCurve(
            name = "Soft Dive",
            bands = listOf(
                EqCurveBand(30, 0.0f, 0.4f, AutoEqFilterType.HIGH_PASS),
                EqCurveBand(170, -17.0f, 0.6f, AutoEqFilterType.PEAKING),
                EqCurveBand(300, -2.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(700, 2.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(1200, -2.5f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(2800, 3.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(5000, -6.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(10000, -9.0f, 3.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(11000, 0.0f, 0.7f, AutoEqFilterType.PEAKING),
            ),
            masterGainDb = -4.0,
            parametric = true,
            presetIndex = 15,
        ),
        EqPresetCurve(
            name = "Original Sound Enhancement",
            bands = listOf(
                EqCurveBand(60, -7.0f, 0.4f, AutoEqFilterType.PEAKING),
                EqCurveBand(170, -17.0f, 0.6f, AutoEqFilterType.PEAKING),
                EqCurveBand(300, -2.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(700, 2.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(1200, -2.5f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(2800, 2.0f, 1.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(5000, -3.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(10000, -6.0f, 3.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(11000, 0.0f, 2.0f, AutoEqFilterType.PEAKING),
            ),
            masterGainDb = -4.0,
            parametric = true,
            presetIndex = 16,
        ),
        EqPresetCurve(
            name = "Pure Vocal",
            bands = listOf(
                EqCurveBand(30, 0.0f, 0.4f, AutoEqFilterType.HIGH_PASS),
                EqCurveBand(170, -17.0f, 0.6f, AutoEqFilterType.PEAKING),
                EqCurveBand(300, 5.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(700, 5.0f, 0.7f, AutoEqFilterType.PEAKING),
                EqCurveBand(1200, 0.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(2800, 4.0f, 0.7f, AutoEqFilterType.PEAKING),
                EqCurveBand(5000, -6.0f, 2.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(10000, -9.0f, 3.0f, AutoEqFilterType.PEAKING),
                EqCurveBand(11000, 0.0f, 0.7f, AutoEqFilterType.PEAKING),
            ),
            masterGainDb = -4.0,
            parametric = true,
            presetIndex = 17,
        ),
    )


    /** Preset curves for [deviceName], or an empty list for models without a captured panel. */
    fun forDevice(deviceName: String?): List<EqPresetCurve> {
        val name = deviceName.orEmpty().lowercase()
        return when {
            name.contains("t13") -> T13
            name.contains("h3s") -> H3S
            name.contains("h3") -> H3
            else -> emptyList()
        }
    }

    /** The panel's ten-band parametric layout for [deviceName], or null when not captured. */
    fun layoutFor(deviceName: String?): List<EqCurveBand>? {
        val name = deviceName.orEmpty().lowercase()
        return if (name.contains("h3")) H3_BAND_LAYOUT else null
    }

    /**
     * The preset curve for [presetIndex], or null when the index is the user curve
     * ([EqPreset.CUSTOM_INDEX]) or beyond the captured presets.
     */
    fun curveFor(deviceName: String?, presetIndex: Int): EqPresetCurve? {
        val value = presetIndex and 0xFF
        val table = forDevice(deviceName)
        return table.firstOrNull { it.presetIndex == value }
            ?: table.takeIf { curves -> curves.none { it.presetIndex != null } }?.getOrNull(value)
    }

    private fun parametric(
        name: String,
        masterGainDb: Double,
        frequencies: List<Int>,
        q: List<Float>,
        gains: List<Float>,
    ): EqPresetCurve = EqPresetCurve(
        name = name,
        bands = frequencies.indices.map { i ->
            EqCurveBand(frequencies[i], gains[i], q[i])
        },
        masterGainDb = masterGainDb,
        parametric = true,
    )

    private fun graphic(name: String, gains: List<Int>): EqPresetCurve = EqPresetCurve(
        name = name,
        bands = ClassicEqualizer.BAND_FREQUENCIES_HZ.indices.map { i ->
            EqCurveBand(ClassicEqualizer.BAND_FREQUENCIES_HZ[i], gains[i].toFloat())
        },
        parametric = false,
    )
}

/**
 * A headset-reported [EqSettings] as a preview curve.
 *
 * Band Q values are carried through, so the drawn shape is the parametric response the
 * device reports rather than a straight line between band centres. Sample the result with
 * [EqPresetCurve.responseDb].
 */
fun EqSettings.asCurve(name: String = "Current curve"): EqPresetCurve = EqPresetCurve(
    name = name,
    bands = bands.map { band ->
        EqCurveBand(
            frequencyHz = band.frequencyHz,
            gainDb = band.gainCentiDb / 100f,
            q = (band.qHundredths / 100f).takeIf { it > 0f } ?: 1f,
            type = band.type.filterType(),
        )
    },
    masterGainDb = masterGainCentiDb / 100.0,
    parametric = true,
)

/**
 * Writes [curve] into these settings under [index].
 *
 * Preset selection on the newer parametric panels sends the preset's bands, not just its
 * index: the H3S applies the stored curve when the bands match and ignores a bare index.
 */
fun EqSettings.withCurve(index: Int, curve: EqPresetCurve): EqSettings = copy(
    index = index and 0xFF,
    masterGainCentiDb = (curve.masterGainDb * 100).roundToInt(),
    bands = curve.bands.map { band ->
        EqBand(
            frequencyHz = band.frequencyHz,
            gainCentiDb = (band.gainDb * 100).roundToInt(),
            qHundredths = (band.q * 100).roundToInt().coerceAtLeast(1),
            type = band.type.wireType(),
        )
    },
)

/** Inverse of [filterType]: the vendor panel's band-type byte. */
internal fun AutoEqFilterType.wireType(): Int = when (this) {
    AutoEqFilterType.HIGH_PASS -> 0
    AutoEqFilterType.LOW_PASS -> 1
    AutoEqFilterType.PEAKING -> 2
    AutoEqFilterType.HIGH_SHELF -> 3
    AutoEqFilterType.LOW_SHELF -> 4
}

/**
 * Maps an [EqBand.type] byte to its biquad shape.
 *
 * The vendor parametric panels number the shapes 0 high-pass, 1 low-pass, 2 peaking,
 * 3 high-shelf, 4 low-shelf. Reads sometimes carry `0xFF` instead of a shape; those bands
 * are drawn as peaking, which is what a QCY parametric band is by default.
 */
internal fun Int.filterType(): AutoEqFilterType = when (this and 0xFF) {
    0 -> AutoEqFilterType.HIGH_PASS
    1 -> AutoEqFilterType.LOW_PASS
    3 -> AutoEqFilterType.HIGH_SHELF
    4 -> AutoEqFilterType.LOW_SHELF
    else -> AutoEqFilterType.PEAKING
}

/**
 * Rewrites [settings] on [layout]'s frequencies and Q values.
 *
 * The H3's panel exposes a ten-band parametric grid (55 Hz – 22 kHz) while a preset reports
 * whatever band layout the firmware stored — seven bands for most presets. This converts a
 * reported curve onto the full panel grid so every band the stock app offers is editable.
 *
 * The bands are fitted, not sampled: a band's neighbours still contribute at its centre, so
 * simply taking the total response as each gain double-counts the overlap. A few
 * Gauss–Seidel passes against the target response converge on gains that reproduce it. The
 * master gain is folded into the band gains because the rewritten curve starts at unity
 * master, and gains are clamped to `±limitCentiDb`, which is all the panel's range allows.
 */
fun EqSettings.onPanelLayout(
    layout: List<EqCurveBand>,
    limitCentiDb: Int = 800,
): EqSettings {
    val target = asCurve()
    val limitDb = limitCentiDb / 100.0
    val frequencies = layout.map { it.frequencyHz.toDouble() }
    val desired = frequencies.map { target.responseDb(it) }
    val gains = DoubleArray(layout.size)
    repeat(24) {
        for (i in layout.indices) {
            var response = 0.0
            for (j in layout.indices) {
                response += AutoEq.filterResponseDb(
                    AutoEqFilter(
                        type = AutoEqFilterType.PEAKING,
                        frequencyHz = frequencies[j],
                        gainDb = gains[j],
                        q = layout[j].q.toDouble(),
                    ),
                    frequencies[i],
                )
            }
            gains[i] = (gains[i] + desired[i] - response).coerceIn(-limitDb, limitDb)
        }
    }
    return copy(
        index = EqPreset.CUSTOM_INDEX,
        masterGainCentiDb = 0,
        bands = layout.mapIndexed { index, band ->
            EqBand(
                frequencyHz = band.frequencyHz,
                gainCentiDb = (gains[index] * 100).roundToInt().coerceIn(-limitCentiDb, limitCentiDb),
                qHundredths = (band.q * 100).roundToInt().coerceAtLeast(1),
            )
        },
    )
}
