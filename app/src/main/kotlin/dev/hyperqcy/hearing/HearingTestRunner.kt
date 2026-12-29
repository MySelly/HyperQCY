package dev.hyperqcy.hearing

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import dev.hyperqcy.protocol.HearingTest
import dev.hyperqcy.protocol.HearingTone
import dev.hyperqcy.protocol.SharedEq
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Why the test could not go on. */
enum class HearingProblem { NO_HEADSET, SPATIAL_SOUND, NO_SOUND }

data class HearingState(
    val running: Boolean = false,
    val test: HearingTest = HearingTest(),
    /** The finished curve, waiting to be saved. */
    val result: SharedEq? = null,
    val problem: HearingProblem? = null,
)

/** What the test needs of the phone and the headset. */
interface HearingSetup {
    val model: String?

    /** Flat equaliser and the test volume; a problem means nothing was changed. */
    suspend fun prepare(): HearingProblem?

    /** Undoes [prepare]. */
    suspend fun restore()
}

/** Plays the tones of a [HearingTest] and collects the answers. */
class HearingTestRunner(
    private val scope: CoroutineScope,
    private val setup: HearingSetup,
    private val play: suspend (HearingTone) -> Unit = ::playTone,
    private val random: Random = Random.Default,
) {
    private val _state = MutableStateFlow(HearingState())
    val state: StateFlow<HearingState> = _state.asStateFlow()

    private var job: Job? = null

    /** A tone is playing or has just ended, so a press is an answer and not a guess. */
    private var listening = false
    private var answered = false

    fun start() {
        val previous = job
        if (previous?.isActive == true) return
        _state.value = HearingState(running = true)
        job = scope.launch {
            // One that was just stopped may still be putting the headset back.
            previous?.join()
            val problem = try {
                hold()
            } finally {
                listening = false
                withContext(NonCancellable) { setup.restore() }
            }
            _state.update { it.copy(running = false, problem = problem) }
        }
    }

    private suspend fun hold(): HearingProblem? {
        val problem = try {
            setup.prepare()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            HearingProblem.NO_HEADSET
        }
        if (problem != null) return problem
        return try {
            run()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            HearingProblem.NO_SOUND
        }
    }

    private suspend fun run() {
        while (!_state.value.test.finished) {
            // An uneven rhythm, so that nobody can answer in time with it.
            delay(random.nextLong(PAUSE_MILLIS.first, PAUSE_MILLIS.last))
            val tone = _state.value.test.tone ?: break
            answered = false
            listening = true
            play(tone)
            if (!answered) delay(ANSWER_MILLIS)
            listening = false
            _state.update { it.copy(test = if (answered) it.test.heard() else it.test.notHeard()) }
        }
        _state.update { it.copy(result = it.test.toCurve(setup.model)) }
    }

    fun heard() {
        if (listening) answered = true
    }

    fun stop() {
        job?.cancel()
        _state.value = HearingState()
    }

    private companion object {
        val PAUSE_MILLIS = 500L..1_800L
        const val ANSWER_MILLIS = 700L
    }
}

private const val SAMPLE_RATE = 48_000

/** Two soft-edged beeps: a pulsing tone is easier to tell from the ringing of a quiet room. */
internal fun toneSamples(tone: HearingTone, sampleRate: Int = SAMPLE_RATE): FloatArray {
    val beep = sampleRate * 300 / 1_000
    val gap = sampleRate * 150 / 1_000
    val edge = sampleRate * 25 / 1_000
    val peak = 10.0.pow(tone.levelDb / 20.0)
    return FloatArray(beep * 2 + gap) { i ->
        val at = if (i < beep) i else i - beep - gap
        if (at < 0) return@FloatArray 0f
        val envelope = min(1.0, min(at, beep - 1 - at) / edge.toDouble())
        val smooth = sin(envelope * PI / 2).pow(2)
        (peak * smooth * sin(2 * PI * tone.frequencyHz * at / sampleRate)).toFloat()
    }
}

/** @throws IllegalStateException when the phone cannot play it */
private suspend fun playTone(tone: HearingTone) {
    val samples = toneSamples(tone)
    val track = try {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * Float.SIZE_BYTES)
            .build()
    } catch (e: UnsupportedOperationException) {
        throw IllegalStateException(e)
    }
    try {
        track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        track.play()
        delay(samples.size * 1_000L / SAMPLE_RATE)
        // Bluetooth plays it a little later than it was handed over.
        delay(BLUETOOTH_DELAY_MILLIS)
    } finally {
        track.release()
    }
}

private const val BLUETOOTH_DELAY_MILLIS = 300L
