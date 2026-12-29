package dev.hyperqcy.protocol

import kotlin.math.max
import kotlin.math.roundToInt

/** One tone to play: [levelDb] is relative to digital full scale. */
data class HearingTone(val frequencyHz: Int, val levelDb: Int)

/**
 * A listening test that finds the quietest tone someone hears at each frequency.
 *
 * Every frequency is climbed twice: once in large steps to find the region, then again from
 * somewhat below that in small steps. Only the second climb counts, because the first one is
 * mostly reaction time. It says which notes this person hears less of *through this headset*
 * and nothing about how healthy their hearing is: neither the headset nor the room is
 * calibrated.
 *
 * Immutable; [heard] and [notHeard] give the next state.
 */
data class HearingTest(
    val frequencyIndex: Int = 0,
    val fine: Boolean = false,
    val levelDb: Int = FLOOR_DB,
    /** Threshold per finished frequency, in dB below full scale. */
    val thresholds: Map<Int, Int> = emptyMap(),
    /** Frequencies that were not heard even at the loudest safe level. */
    val inaudible: Set<Int> = emptySet(),
) {
    val finished: Boolean get() = frequencyIndex >= FREQUENCIES_HZ.size

    /** What to play now, or null when done. */
    val tone: HearingTone? get() = FREQUENCIES_HZ.getOrNull(frequencyIndex)?.let { HearingTone(it, levelDb) }

    /** 0..1 over the whole test. */
    val progress: Float
        get() = ((frequencyIndex + if (fine) 0.5f else 0f) / FREQUENCIES_HZ.size).coerceIn(0f, 1f)

    /** The person pressed the button on the current tone. */
    fun heard(): HearingTest {
        val tone = tone ?: return this
        return if (!fine) {
            copy(fine = true, levelDb = max(FLOOR_DB, levelDb - BACK_OFF_DB))
        } else {
            next(tone.frequencyHz, levelDb)
        }
    }

    /** The tone went by without an answer: louder, or on to the next frequency at the ceiling. */
    fun notHeard(): HearingTest {
        val tone = tone ?: return this
        if (levelDb >= CEILING_DB) {
            return next(tone.frequencyHz, CEILING_DB).copy(inaudible = inaudible + tone.frequencyHz)
        }
        return copy(levelDb = (levelDb + if (fine) FINE_STEP_DB else COARSE_STEP_DB).coerceAtMost(CEILING_DB))
    }

    private fun next(frequencyHz: Int, threshold: Int) = copy(
        frequencyIndex = frequencyIndex + 1,
        fine = false,
        levelDb = FLOOR_DB,
        thresholds = thresholds + (frequencyHz to threshold),
    )

    /**
     * The personal curve, on the ten octave bands every headset can be fitted to.
     *
     * Each threshold is compared with what an average young ear needs at that frequency, the
     * overall level is taken out, and half of what is left becomes gain. Half, because a note
     * that is hard to hear when quiet is much less so at listening level.
     */
    fun toCurve(model: String? = null): SharedEq? {
        if (!finished || thresholds.size < FREQUENCIES_HZ.size) return null
        val excess = FREQUENCIES_HZ.associateWith { thresholds.getValue(it) - AVERAGE_THRESHOLD_DB.getValue(it) }
        val mean = excess.values.average()
        val tested = excess.mapValues { (hz, value) ->
            val most = if (hz < 250) MOST_BASS_GAIN_DB else MOST_GAIN_DB
            ((value - mean) / 2).coerceIn(-MOST_GAIN_DB, most)
        }
        val gains = ClassicEqualizer.BAND_FREQUENCIES_HZ.map { hz ->
            when {
                // Below the lowest tone nothing was measured, so its correction fades out.
                hz < 60 -> tested.getValue(125) / 2
                hz < 125 -> tested.getValue(125) * 0.75
                hz > 8_000 -> tested.getValue(12_500)
                else -> tested.getValue(FREQUENCIES_HZ.minBy { kotlin.math.abs(it - hz) })
            }
        }
        return SharedEq(
            model = model,
            kind = EqShareKind.GRAPHIC,
            bands = gains.mapIndexed { i, gain ->
                SharedEqBand(ClassicEqualizer.BAND_FREQUENCIES_HZ[i], (gain * 2).roundToInt() * 50)
            },
        )
    }

    companion object {
        val FREQUENCIES_HZ = listOf(1_000, 2_000, 4_000, 8_000, 12_500, 500, 250, 125)

        /** Below anything audible at the test volume. */
        const val FLOOR_DB = -84

        /** The loudest tone ever played. The test volume keeps this at a comfortable level. */
        const val CEILING_DB = -18
        const val COARSE_STEP_DB = 6
        const val FINE_STEP_DB = 2
        const val BACK_OFF_DB = 12
        private const val MOST_GAIN_DB = 6.0
        private const val MOST_BASS_GAIN_DB = 4.0

        /** Normal threshold of hearing per ISO 226, dB SPL. Only the differences matter. */
        private val AVERAGE_THRESHOLD_DB = mapOf(
            125 to 22.1, 250 to 11.4, 500 to 4.4, 1_000 to 2.4,
            2_000 to -1.3, 4_000 to -5.4, 8_000 to 12.6, 12_500 to 12.3,
        )
    }
}
