package dev.hyperqcy.eq

import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.EqShareKind
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.QuietListening
import dev.hyperqcy.protocol.SharedEq
import dev.hyperqcy.protocol.SoundShape
import dev.hyperqcy.protocol.heard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The equaliser of the connected headset, as [EqDirector] needs it. */
interface EqOutput {
    /** Bluetooth name, which decides the preset tables and the gain limit. */
    val deviceName: String?

    /** What the headset last reported or was sent, or null when it never said. */
    fun reported(): HeadsetEq?

    /** True when a graphic curve can be written although none was reported. */
    val takesGraphicUnseen: Boolean

    suspend fun write(eq: HeadsetEq)
}

/**
 * The one place that decides which curve the headset plays.
 *
 * Several things want a say: the curve the user chose, a curve tied to a noise mode, one tied to
 * an app, a comparison that is running, and the tone and quiet-listening corrections on top. If
 * each wrote to the headset by itself, each would read back the others' result and add to it
 * again. So the user's own curve is kept here, underneath, and what is sent is always worked out
 * from it afresh.
 *
 * While nothing is on top, the curve is written exactly as chosen and nothing is stored: the
 * headset's own memory is the only copy.
 */
class EqDirector(
    private val store: SoundSettingsStore,
    private val output: EqOutput,
    private val findCurve: (String) -> SharedEq?,
    private val limitDbFor: (String?) -> Int,
) {
    private val lock = Mutex()
    private var address: String? = null

    /**
     * False until the curve underneath has been looked up. Before that the headset's report may
     * hold corrections already, and must not be corrected again.
     */
    private var started = false

    /** The user's own curve, held only while the headset plays something else. */
    private var underneath: HeadsetEq? = null
    private var appCurve: SharedEq? = null
    private var noiseMode: NoiseMode? = null

    /** The user changed the curve by hand in this noise mode, so its own curve stays away. */
    private var modeCurveSetAside = false
    private var quietStep = 0
    private var preview: Preview? = null

    private class Preview(val eq: HeadsetEq, val shaped: Boolean)

    private val _settings = MutableStateFlow(SoundSettings())
    val settings: StateFlow<SoundSettings> = _settings.asStateFlow()

    private val _source = MutableStateFlow<HeadsetEq?>(null)

    /**
     * The curve before the app's corrections, for showing and editing, or null when the headset
     * plays the user's curve as it is.
     */
    val source: StateFlow<HeadsetEq?> = _source.asStateFlow()

    /** Shows [address]'s settings while the headset is still being set up. Nothing is written. */
    fun attach(address: String) {
        this.address = address
        _settings.value = store.load(address)
    }

    /**
     * Takes over after a connect, once the headset has reported its equaliser.
     *
     * A stored curve underneath means the headset still plays a corrected one, so the stored one
     * is the truth and the report is not.
     */
    suspend fun start(address: String, mode: NoiseMode?, volume: Double?) = lock.withLock {
        attach(address)
        // The user was quicker and has chosen a curve since the connect.
        if (!started) underneath = store.loadBase(address)?.takeIf(::fitsHeadset)
        started = true
        appCurve = null
        preview = null
        noiseMode = mode
        modeCurveSetAside = false
        quietStep = volume?.let { QuietListening.step(it) } ?: 0
        apply()
    }

    /** The connection is gone; what has to be put right is in the store. */
    fun stop() {
        started = false
        underneath = null
        appCurve = null
        preview = null
        _source.value = null
    }

    /** The user's own curve, whatever is playing. */
    fun chosen(): HeadsetEq? = underneath ?: output.reported()

    /** The curve the user sees and edits: a noise mode's or an app's while one is in use. */
    fun shown(): HeadsetEq? = _source.value ?: output.reported()

    /**
     * Makes [eq] the user's curve.
     *
     * With [byUser], an app's or a noise mode's curve steps aside: whoever moves a slider wants
     * to hear that slider.
     */
    suspend fun choose(eq: HeadsetEq, byUser: Boolean = true) = lock.withLock {
        val before = underneath
        val beforeSource = _source.value
        underneath = merged(eq)
        started = true
        preview = null
        if (byUser) {
            appCurve = null
            modeCurveSetAside = true
        }
        try {
            apply(always = true)
        } catch (e: Throwable) {
            underneath = before
            _source.value = beforeSource
            address?.let { store.saveBase(it, before) }
            throw e
        }
    }

    /** Fits [shared] to the connected headset and makes it the user's curve. */
    suspend fun choose(shared: SharedEq): Boolean {
        choose(fit(shared) ?: return false)
        return true
    }

    /** Plays [shared] for as long as an app is in use. False when it cannot be done now. */
    suspend fun useForApp(shared: SharedEq): Boolean = lock.withLock {
        if (!started || fit(shared) == null || chosen()?.isSpatialSound(output.deviceName) == true) return false
        appCurve = shared
        apply()
        true
    }

    suspend fun endApp() = lock.withLock {
        appCurve = null
        apply()
    }

    /** The app's curve stays after the app is closed, so it becomes the user's own. */
    suspend fun keepAppCurve() = lock.withLock {
        val eq = appCurve?.let(::fit) ?: return@withLock
        underneath = merged(eq)
        appCurve = null
        modeCurveSetAside = true
        apply()
    }

    /**
     * Plays [eq] until [endPreview]. [shaped] adds the corrections that normally apply.
     * False while Spatial Sound is on, because leaving it restarts the headset.
     */
    suspend fun preview(eq: HeadsetEq, shaped: Boolean): Boolean = lock.withLock {
        if (!started || chosen()?.isSpatialSound(output.deviceName) == true) return false
        preview = Preview(eq, shaped)
        apply()
        true
    }

    suspend fun endPreview() = lock.withLock {
        if (preview == null) return@withLock
        preview = null
        apply()
    }

    suspend fun onNoiseMode(mode: NoiseMode?) = lock.withLock {
        if (mode == null || mode == noiseMode) return@withLock
        noiseMode = mode
        modeCurveSetAside = false
        if (_settings.value.modeCurves.isNotEmpty()) apply()
    }

    suspend fun onVolume(volume: Double) = lock.withLock {
        val step = QuietListening.step(volume, quietStep)
        if (step == quietStep) return@withLock
        quietStep = step
        if (_settings.value.quietListening) apply()
    }

    suspend fun update(change: (SoundSettings) -> SoundSettings) = lock.withLock {
        val key = address ?: return@withLock
        val before = _settings.value
        val next = change(before)
        if (next == before) return@withLock
        store.save(key, next)
        _settings.value = next
        if (next.modeCurves != before.modeCurves) modeCurveSetAside = false
        apply()
    }

    /** Reads everything again after a backup was restored or a saved curve changed. */
    suspend fun refresh() = lock.withLock {
        _settings.value = store.load(address ?: return@withLock)
        apply()
    }

    /** [shared] on the bands of the connected headset, or null when it has no equaliser. */
    fun fit(shared: SharedEq): HeadsetEq? {
        val limitDb = limitDbFor(output.deviceName)
        return when (val reported = output.reported()) {
            is HeadsetEq.Parametric -> {
                val limit = limitDb * 100
                val bands = shared.parametricBands(limitCentiDb = limit)
                val master = if (shared.kind == EqShareKind.PARAMETRIC) {
                    shared.masterGainCentiDb.coerceIn(-limit, limit)
                } else {
                    0
                }
                HeadsetEq.Parametric(
                    reported.curves.map {
                        it.copy(index = EqPreset.CUSTOM_INDEX, masterGainCentiDb = master, bands = bands)
                    },
                )
            }
            is HeadsetEq.Graphic -> graphic(shared, limitDb)
            null -> if (output.takesGraphicUnseen) graphic(shared, limitDb) else null
        }
    }

    private fun graphic(shared: SharedEq, limitDb: Int) =
        HeadsetEq.Graphic(ClassicEqualizer(ClassicEqualizer.MODE_CUSTOM, shared.classicGains(limitDb)))

    private suspend fun apply(always: Boolean = false) {
        if (!started) return
        val key = address
        val own = chosen()
        if (key == null) {
            // Nowhere to remember what is underneath, so nothing goes on top.
            if (always && own != null) output.write(own)
            return
        }
        val name = output.deviceName
        val playing = preview
        val onTop = when {
            playing != null -> playing.eq
            own?.isSpatialSound(name) == true -> null
            else -> (appCurve ?: modeCurve())?.let(::fit)
        }
        val source = onTop ?: own ?: return
        val target = if (playing?.shaped == false) source else corrected(source)
        // Stored before the write: a process killed in between must not forget the user's curve.
        val keep = own?.takeIf { it != target }?.let(::replayable)
        if (keep != null) {
            underneath = keep
            store.saveBase(key, keep)
            // A comparison is not something to edit; the pages keep showing the user's curve.
            _source.value = if (playing != null) keep else onTop ?: keep
        }
        val reported = output.reported()
        when {
            always || reported == null -> output.write(target)
            target is HeadsetEq.Parametric && reported is HeadsetEq.Parametric ->
                (target.curves - reported.curves.toSet())
                    .takeIf { it.isNotEmpty() }
                    ?.let { output.write(HeadsetEq.Parametric(it)) }
            target != reported -> output.write(target)
        }
        if (keep == null) {
            if (underneath != null) store.saveBase(key, null)
            underneath = null
            _source.value = null
        }
    }

    /** [eq] with the tone and quiet-listening corrections that apply now. */
    fun corrected(eq: HeadsetEq): HeadsetEq {
        val settings = _settings.value
        val shape = SoundShape(settings.tone, if (settings.quietListening) quietStep else 0)
        return eq.shaped(shape, output.deviceName, limitDbFor(output.deviceName))
    }

    private fun modeCurve(): SharedEq? {
        if (modeCurveSetAside) return null
        return _settings.value.modeCurves[noiseMode]?.let(findCurve)
    }

    /** The H3S selects a preset by its bands, so the vendor's own have to be there to go back. */
    private fun replayable(eq: HeadsetEq): HeadsetEq {
        if (eq !is HeadsetEq.Parametric || !output.deviceName.orEmpty().contains("h3s", ignoreCase = true)) return eq
        return HeadsetEq.Parametric(eq.curves.map { it.heard(output.deviceName) })
    }

    /** An edit to one ear leaves the other as it is. */
    private fun merged(eq: HeadsetEq): HeadsetEq {
        val current = shown()
        if (eq !is HeadsetEq.Parametric || current !is HeadsetEq.Parametric) return eq
        val changed = eq.curves.associateBy(EqSettings::command)
        return HeadsetEq.Parametric(
            current.curves.map { changed[it.command] ?: it } +
                eq.curves.filter { new -> current.curves.none { it.command == new.command } },
        )
    }

    private fun fitsHeadset(stored: HeadsetEq): Boolean = when (val reported = output.reported()) {
        is HeadsetEq.Parametric ->
            stored is HeadsetEq.Parametric &&
                stored.curves.map { it.command }.toSet() == reported.curves.map { it.command }.toSet()
        is HeadsetEq.Graphic -> stored is HeadsetEq.Graphic
        null -> stored is HeadsetEq.Graphic && output.takesGraphicUnseen
    }
}
