package dev.hyperqcy.apps

import dev.hyperqcy.protocol.NoiseMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Which app is on screen, as far as Android lets this one know. */
interface ForegroundApp {
    /** Package of the app on screen, or null when it is unknown or the screen is off. */
    fun current(): String?
}

/** The parts of the headset an [AppProfile] can change. */
interface AppProfileHeadset {
    fun noiseMode(): NoiseMode?
    fun gameMode(): Boolean?
    suspend fun setNoiseMode(mode: NoiseMode)
    suspend fun setGameMode(enabled: Boolean)

    /** The current equaliser, opaque to the engine; null when none was reported. */
    fun equalizer(): Any?
    suspend fun setCurve(name: String): Boolean
    suspend fun restoreEqualizer(saved: Any)

    /** The curve set last is not put back later: it is the user's normal one from now on. */
    suspend fun keepCurve()
}

/**
 * Applies the profile of the app on screen and puts the earlier settings back afterwards.
 *
 * Only what a profile changed is put back, and not even that when the user has changed it in
 * the meantime: the user's last choice always stands.
 */
class AppProfileEngine(
    private val store: AppProfileStore,
    private val foreground: ForegroundApp,
    private val headset: AppProfileHeadset,
    private val scope: CoroutineScope,
) {
    private val _profiles = MutableStateFlow(store.load())
    val profiles: StateFlow<List<AppProfile>> = _profiles.asStateFlow()

    /** The profile in effect now, for the UI. */
    private val _active = MutableStateFlow<AppProfile?>(null)
    val active: StateFlow<AppProfile?> = _active.asStateFlow()

    private var job: Job? = null

    /** The value before a profile changed it, with the value the profile set. */
    private data class Change<T>(val before: T, val set: T)

    private var noise: Change<NoiseMode>? = null
    private var game: Change<Boolean>? = null
    private var equalizerBefore: Any? = null

    private val hasChanges get() = noise != null || game != null || equalizerBefore != null

    /** Starts watching once [after] is true. Called on every connect. */
    fun start(after: StateFlow<Boolean>) {
        stop()
        job = scope.launch {
            after.first { it }
            while (isActive) {
                // Nothing to look for, so do not poll.
                if (!hasChanges && _active.value == null) _profiles.first { it.isNotEmpty() }
                tick()
                delay(TICK_MILLIS)
            }
        }
    }

    /**
     * Stops watching. What has to be put back is remembered, so a short drop in the middle of a
     * game does not leave the headset in game mode for good.
     */
    fun stop() {
        job?.cancel()
        job = null
        _active.value = null
    }

    fun save(profile: AppProfile) {
        val current = _profiles.value
        val index = current.indexOfFirst { it.packageName == profile.packageName }
        store(
            if (index >= 0) {
                current.toMutableList().also { it[index] = profile }
            } else {
                current + profile
            },
        )
    }

    fun delete(packageName: String) =
        store(_profiles.value.filterNot { it.packageName == packageName })

    /** Reads the stored profiles again after a backup was restored. */
    fun reload() {
        _profiles.value = store.load()
    }

    /** The user chose another curve by hand; the one from before the profile is history. */
    fun onEqualizerChangedByUser() {
        equalizerBefore = null
    }

    private fun store(profiles: List<AppProfile>) {
        store.save(profiles)
        _profiles.value = profiles
    }

    internal suspend fun tick() {
        val app = foreground.current() ?: return
        val profile = _profiles.value.firstOrNull { it.packageName == app && !it.changesNothing }
        val active = _active.value
        if (profile == active && (profile != null || !hasChanges)) return
        // Leaving a profile that is meant to stay makes its settings the normal ones.
        if (active != null && !active.restore && active.packageName != profile?.packageName) {
            noise = null
            game = null
            if (equalizerBefore != null) attempt { headset.keepCurve() }
            equalizerBefore = null
        }
        // Put back what the profile being left changed and the next one does not mention.
        if (profile?.noiseMode == null) putBackNoise()
        if (profile?.gameMode == null) putBackGame()
        if (profile?.curve == null) putBackEqualizer()
        profile?.let { apply(it) }
        _active.value = profile
    }

    private suspend fun apply(profile: AppProfile) {
        profile.noiseMode?.let { mode ->
            val before = noise?.before ?: headset.noiseMode()
            if (attempt { headset.setNoiseMode(mode) } && before != null) noise = Change(before, mode)
        }
        profile.gameMode?.let { enabled ->
            val before = game?.before ?: headset.gameMode()
            if (attempt { headset.setGameMode(enabled) } && before != null) game = Change(before, enabled)
        }
        profile.curve?.let { name ->
            val before = equalizerBefore ?: headset.equalizer()
            var written = false
            attempt { written = headset.setCurve(name) }
            if (written) equalizerBefore = before
        }
    }

    private suspend fun putBackNoise() {
        val change = noise ?: return
        noise = null
        if (headset.noiseMode() == change.set) attempt { headset.setNoiseMode(change.before) }
    }

    private suspend fun putBackGame() {
        val change = game ?: return
        game = null
        if (headset.gameMode() == change.set) attempt { headset.setGameMode(change.before) }
    }

    private suspend fun putBackEqualizer() {
        val before = equalizerBefore ?: return
        equalizerBefore = null
        attempt { headset.restoreEqualizer(before) }
    }

    /** A write the headset refused must not stop the others. */
    private suspend fun attempt(write: suspend () -> Unit): Boolean = try {
        write()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    private companion object {
        const val TICK_MILLIS = 3_000L
    }
}
