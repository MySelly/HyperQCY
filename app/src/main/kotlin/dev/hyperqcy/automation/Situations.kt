package dev.hyperqcy.automation

import android.content.SharedPreferences
import dev.hyperqcy.protocol.NoiseMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Noise modes that follow what the user is doing. */
data class SituationSettings(
    /** Mode during a call, or null to leave it alone. */
    val callMode: NoiseMode? = null,
    val followMotion: Boolean = false,
    val walkingMode: NoiseMode = NoiseMode.TRANSPARENCY,
    /** Mode after the walk, or null for whatever it was before. */
    val stillMode: NoiseMode? = null,
) {
    companion object {
        const val PREFERENCES = "situations"
        private const val CALL = "call"
        private const val MOTION = "motion"
        private const val WALKING = "walking"
        private const val STILL = "still"

        fun load(prefs: SharedPreferences) = SituationSettings(
            callMode = mode(prefs.getString(CALL, null)),
            followMotion = prefs.getBoolean(MOTION, false),
            walkingMode = mode(prefs.getString(WALKING, null)) ?: NoiseMode.TRANSPARENCY,
            stillMode = mode(prefs.getString(STILL, null)),
        )

        fun save(prefs: SharedPreferences, settings: SituationSettings) {
            prefs.edit()
                .putString(CALL, settings.callMode?.name)
                .putBoolean(MOTION, settings.followMotion)
                .putString(WALKING, settings.walkingMode.name)
                .putString(STILL, settings.stillMode?.name)
                .apply()
        }

        /** Whether a backup entry is one of ours, with the right type. */
        fun accepts(key: String, value: Any): Boolean = when (key) {
            MOTION -> value is Boolean
            CALL, WALKING, STILL -> value is String && mode(value) != null
            else -> false
        }

        private fun mode(name: String?) = NoiseMode.entries.firstOrNull { it.name == name }
    }
}

/** Reading and setting the noise mode, as [SituationEngine] needs it. */
interface NoiseControl {
    fun noiseMode(): NoiseMode?
    suspend fun setNoiseMode(mode: NoiseMode)
}

/**
 * Changes the noise mode for a call or a walk and puts it back afterwards.
 *
 * A call comes before a walk. The mode is put back only if it is still the one set here: when
 * the user has changed it in the meantime, their choice stands.
 */
class SituationEngine(private val headset: NoiseControl) {
    private val lock = Mutex()
    private var settings = SituationSettings()
    private var inCall = false

    /** Null until the first walk: sitting still since the start is not a change. */
    private var walking: Boolean? = null

    private var before: NoiseMode? = null
    private var set: NoiseMode? = null
    private var wanted: NoiseMode? = null

    suspend fun onSettings(next: SituationSettings) = lock.withLock {
        settings = next
        if (!next.followMotion) walking = null
        evaluate(returning = true)
    }

    suspend fun onCall(active: Boolean) = lock.withLock {
        if (active == inCall) return@withLock
        inCall = active
        evaluate(returning = !active)
    }

    suspend fun onWalking(moving: Boolean) = lock.withLock {
        if (moving == walking || (!moving && walking == null)) return@withLock
        walking = moving
        evaluate(returning = !moving)
    }

    /** The headset came back after a drop: what was asked for may not have reached it. */
    suspend fun onConnected() = lock.withLock {
        wanted = null
        evaluate(returning = false)
    }

    private suspend fun evaluate(returning: Boolean) {
        val want = when {
            inCall && settings.callMode != null -> settings.callMode
            walking == true -> settings.walkingMode
            walking == false -> settings.stillMode
            else -> null
        }
        if (want == wanted && !(want == null && set != null)) return
        val current = headset.noiseMode()
        val changedByUser = set != null && current != set
        wanted = want
        if (changedByUser && returning) {
            // Going back is only right for what was changed here.
            before = null
            set = if (want == null) null else current
            return
        }
        if (want == null) {
            val back = before
            before = null
            set = null
            if (back != null && back != current) attempt { headset.setNoiseMode(back) }
            return
        }
        if (set == null || changedByUser) before = current
        if (want == current || attempt { headset.setNoiseMode(want) }) set = want else wanted = null
    }

    private suspend fun attempt(write: suspend () -> Unit): Boolean = try {
        write()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}

/**
 * Tells walking from sitting by the phone's step events.
 *
 * A few steps to the kitchen are not a walk, and a red light is not the end of one, so both
 * directions take a while.
 */
class WalkDetector {
    private val steps = ArrayDeque<Long>()
    private var lastStep: Long? = null

    var walking = false
        private set

    fun onStep(atMillis: Long): Boolean {
        lastStep = atMillis
        steps.addLast(atMillis)
        while (steps.isNotEmpty() && atMillis - steps.first() > WINDOW_MILLIS) steps.removeFirst()
        if (steps.size >= STEPS_TO_WALK) walking = true
        return walking
    }

    fun onTime(nowMillis: Long): Boolean {
        val last = lastStep
        if (walking && (last == null || nowMillis - last >= STILL_MILLIS)) {
            walking = false
            steps.clear()
        }
        return walking
    }

    companion object {
        const val STEPS_TO_WALK = 10
        const val WINDOW_MILLIS = 12_000L
        const val STILL_MILLIS = 60_000L
    }
}
