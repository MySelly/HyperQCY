package dev.hyperqcy

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.hyperqcy.apps.AppProfileEngine
import dev.hyperqcy.apps.AppProfileHeadset
import dev.hyperqcy.apps.AppProfileStore
import dev.hyperqcy.apps.ForegroundAppReader
import dev.hyperqcy.autoeq.AutoEqStore
import dev.hyperqcy.automation.DeviceAutomation
import dev.hyperqcy.automation.DeviceAutomationEngine
import dev.hyperqcy.automation.NoiseControl
import dev.hyperqcy.automation.PhoneSignals
import dev.hyperqcy.automation.SituationEngine
import dev.hyperqcy.automation.SituationSettings
import dev.hyperqcy.backup.FullBackup
import dev.hyperqcy.bluetooth.BleScanner
import dev.hyperqcy.bluetooth.ConnectionState
import dev.hyperqcy.bluetooth.DiscoveredDevice
import dev.hyperqcy.bluetooth.QcySession
import dev.hyperqcy.bluetooth.Transport
import dev.hyperqcy.bluetooth.UnsupportedHeadsetException
import dev.hyperqcy.bluetooth.resolveHeadsetEndpoints
import dev.hyperqcy.designsystem.AppearanceSettings
import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.diagnostics.AdvProbeEntry
import dev.hyperqcy.diagnostics.ProbeDiff
import dev.hyperqcy.diagnostics.ProbeEntry
import dev.hyperqcy.diagnostics.ProbePush
import dev.hyperqcy.diagnostics.ProbeRun
import dev.hyperqcy.diagnostics.ProbeScope
import dev.hyperqcy.diagnostics.SavedProbeReport
import dev.hyperqcy.diagnostics.advProbeEntry
import dev.hyperqcy.diagnostics.advProbeTypes
import dev.hyperqcy.diagnostics.buildProbeReport
import dev.hyperqcy.diagnostics.commandProbeEntry
import dev.hyperqcy.diagnostics.diffProbeReports
import dev.hyperqcy.diagnostics.listProbeReports
import dev.hyperqcy.diagnostics.parseProbeReport
import dev.hyperqcy.diagnostics.probeCommands
import dev.hyperqcy.diagnostics.probeReportName
import dev.hyperqcy.diagnostics.readProbeReport
import dev.hyperqcy.diagnostics.writeProbeReport
import dev.hyperqcy.eq.EqDirector
import dev.hyperqcy.eq.EqLibrary
import dev.hyperqcy.eq.EqOutput
import dev.hyperqcy.eq.HeadsetEq
import dev.hyperqcy.eq.SoundSettings
import dev.hyperqcy.eq.SoundSettingsStore
import dev.hyperqcy.eq.flat
import dev.hyperqcy.eq.levelWith
import dev.hyperqcy.eq.selecting
import dev.hyperqcy.hearing.HearingProblem
import dev.hyperqcy.hearing.HearingSetup
import dev.hyperqcy.hearing.HearingTestRunner
import dev.hyperqcy.integration.IntegrationSettings
import dev.hyperqcy.integration.IntegrationStore
import dev.hyperqcy.monitor.ConnectionKeepAliveService
import dev.hyperqcy.protocol.AiAncState
import dev.hyperqcy.protocol.Alarm
import dev.hyperqcy.protocol.AncScene
import dev.hyperqcy.protocol.AncSetting
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.EqBand
import dev.hyperqcy.protocol.EqPanelPresets
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.H3Commands
import dev.hyperqcy.protocol.HearingTest
import dev.hyperqcy.protocol.JieLiAdvInfo
import dev.hyperqcy.protocol.LedEffect
import dev.hyperqcy.protocol.MusicAction
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.RcspFrame
import dev.hyperqcy.protocol.RcspPacket
import dev.hyperqcy.protocol.SharedEq
import dev.hyperqcy.protocol.ToneSetting
import dev.hyperqcy.protocol.TouchAction
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.protocol.WearDetection
import dev.hyperqcy.protocol.autoeq.AutoEq
import dev.hyperqcy.protocol.autoeq.AutoEqProfile
import dev.hyperqcy.protocol.autoeq.QcyAutoEqProfiles
import dev.hyperqcy.protocol.onPanelLayout
import dev.hyperqcy.protocol.withBand
import dev.hyperqcy.protocol.withNewBand
import dev.hyperqcy.protocol.withoutBand
import dev.hyperqcy.scenes.Scene
import dev.hyperqcy.scenes.SceneStore
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Spacing between firmware-probe reads; some firmware drops a burst of answers. */
private const val PROBE_COMMAND_GAP_MILLIS = 40L

/** How long to wait for the status-handshake replies the probe provokes before the sweep. */
private const val PROBE_PROVOKE_WAIT_MILLIS = 700L

/**
 * How long "Applying…" stays up after the last action finishes. Long enough to bridge the gap
 * between a write and the re-read that follows it, short enough not to linger.
 */
private const val BUSY_SETTLE_MILLIS = 400L


/** How long a request from outside the app may take to reach the remembered headset. */
private const val REQUEST_CONNECT_TIMEOUT_MILLIS = 25_000L

/** How long such a request waits for the settings that are applied on every connect. */
private const val REQUEST_SETTLE_TIMEOUT_MILLIS = 8_000L

/** The headset connected last, remembered so the session can be re-opened after a restart. */
private const val LAST_DEVICE_PREFERENCES = "hyperqcy_last_device"
private const val KEY_LAST_CONTROL_ADDRESS = "control_address"
private const val KEY_LAST_CONTROL_NAME = "control_name"
private const val KEY_LAST_MEDIA_ADDRESS = "media_address"
private const val KEY_LAST_MEDIA_NAME = "media_name"
private const val KEY_LAST_FAMILY = "family"
private const val KEY_LAST_NEW_JIELI = "new_jieli"
private const val KEY_LAST_HAS_NEW_JIELI = "has_new_jieli"

/** Let the first frame and the runtime-permission result settle before connecting. */
private const val AUTO_CONNECT_STARTUP_DELAY_MILLIS = 700L

/** Minimum gap between automatic reconnect attempts, so resumes do not hammer the radio. */
private const val AUTO_CONNECT_RETRY_MILLIS = 20_000L

/** How long a saved AutoEq profile waits for the headset to report which equaliser it has. */
private const val AUTO_EQ_REPORT_TIMEOUT_MILLIS = 3_000L

/** Lets the per-ear curves that follow the first equaliser report arrive as well. */
private const val AUTO_EQ_SETTLE_MILLIS = 300L

/** Longer than a step through the noise modes with the headset's button. */
private const val MODE_SETTLE_MILLIS = 600L

/** Long enough for the volume keys to come to rest. */
private const val VOLUME_SETTLE_MILLIS = 1_000L

/** Media volume the hearing test holds, as a share of the most. */
private const val HEARING_TEST_VOLUME = 0.35

private const val TAG = "HyperQcy"

/**
 * Equaliser range the vendor's control panel declares for [deviceName]: ±6 dB on the T13
 * family (T13 ANC panel, `mindb`/`maxdb` 6) and ±8 dB on the H3. Fitting AutoEQ to the
 * model's own range keeps the curve's shape instead of writing past what the UI allows.
 */
internal fun autoEqLimitDbFor(deviceName: String?): Int =
    if (deviceName.orEmpty().contains("t13", ignoreCase = true)) 6 else 8

/** Outcome of applying an AutoEq profile, shown on the AutoEQ page. */
sealed interface AutoEqStatus {
    /** [bandCount] bands were written; [classic] means the 10-band SDK equaliser. */
    data class Applied(val profileName: String, val bandCount: Int, val classic: Boolean) : AutoEqStatus

    /** The headset reported neither a parametric nor a graphic equaliser. */
    data class Unavailable(val profileName: String) : AutoEqStatus
}

/** One side of an A/B comparison. */
sealed interface ComparedCurve {
    /** The curve the user has now. */
    data object Current : ComparedCurve
    data object Flat : ComparedCurve
    data class Saved(val name: String) : ComparedCurve
}

/** The saved headset's audio identity. */
data class RememberedHeadset(val address: String, val name: String?)

/**
 * Owns the headset session and everything the app does with it.
 *
 * In the app there is one instance per process, kept by [HyperQcyApplication], not by the
 * screen: the notification, the Quick Settings tile, the widget and the companion service all
 * need the session while no activity exists.
 *
 * Every feature the headset has not reported stays `null`, which is what the pages use
 * to hide unsupported controls instead of guessing.
 */
class MainViewModel internal constructor(
    application: Application,
    private val session: QcySession,
) : AndroidViewModel(application) {

    /** The constructor the default view model factory looks for. */
    constructor(application: Application) : this(application, QcySession(application))

    private val scanner = BleScanner(application)

    /** Named curves the user saved; the same list for every headset. */
    val eqLibrary = EqLibrary(application)

    /** Every equaliser write goes through here, whoever asks for it. */
    private val equalizerDirector = EqDirector(
        store = SoundSettingsStore(
            application.getSharedPreferences(SoundSettingsStore.PREFERENCES, Context.MODE_PRIVATE),
            application.getSharedPreferences(SoundSettingsStore.BASE_PREFERENCES, Context.MODE_PRIVATE),
        ),
        output = SessionEqualizer(),
        findCurve = { eqLibrary.find(it)?.shared },
        limitDbFor = ::autoEqLimitDbFor,
    )

    /** Tone, quiet listening and the curves per noise mode, for the connected headset. */
    val soundSettings: StateFlow<SoundSettings> = equalizerDirector.settings

    /** Phone-side automation (sleep timer, noise schedule, alerts, per-device profile). */
    private val automation =
        DeviceAutomationEngine(application, session, equalizerDirector, viewModelScope)
    val automationState = automation.state

    val connectionState = session.connectionState
    val transport = session.transport
    val battery = session.battery

    /** Model name the headset reports once connected (advertisements often omit it). */
    val reportedName = session.reportedName
    val noiseMode = session.noiseMode
    val ancSetting = session.ancSetting

    // These show the curve the user chose. What the headset reports can hold the app's own
    // corrections on top, and editing that would add them a second time.
    val equalizer = session.equalizer.beforeCorrections()
    val equalizerLeft = session.equalizerLeft.beforeCorrections()
    val equalizerRight = session.equalizerRight.beforeCorrections()

    /** Ten-band SDK equaliser, for models whose panel has no parametric EQ (e.g. T13 ANC). */
    val classicEq: StateFlow<ClassicEqualizer?> =
        combine(session.classicEq, equalizerDirector.source) { reported, source ->
            if (reported == null) null else (source as? HeadsetEq.Graphic)?.eq ?: reported
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val touchSettings = session.touchSettings
    val gameMode = session.gameMode
    val gameConfig = session.gameConfig
    val inEarDetection = session.inEarDetection
    val wearDetection = session.wearDetection
    val sleepMode = session.sleepMode
    val touchControls = session.touchControls
    val promptLanguage = session.promptLanguage
    val monitor = session.monitor
    val ldac = session.ldac
    val multipoint = session.multipoint
    val windDetection = session.windDetection
    val promptVolume = session.promptVolume
    val autoPowerOff = session.autoPowerOff
    val disconnectPowerOff = session.disconnectPowerOff
    val balance = session.balance
    val pairName = session.pairName
    val volume = session.volume
    val ledEffect = session.ledEffect
    val ledSwitch = session.ledSwitch
    val musicState = session.musicState
    val spaceAudio = session.spaceAudio
    val spaceAudioMode = session.spaceAudioMode
    val musicMode = session.musicMode
    val envAdaptation = session.envAdaptation
    val focusMode = session.focusMode
    val hearHealth = session.hearHealth
    val inEarSensitivity = session.inEarSensitivity
    val playMode = session.playMode
    val maxEqCount = session.maxEqCount
    val headActionEnabled = session.headActionEnabled
    val headActions = session.headActions
    val compactness = session.compactness
    val aiAnc = session.aiAnc
    val aiAncDefaults = session.aiAncDefaults
    val aiAncConfigs = session.aiAncConfigs
    val aiPick = session.aiPick
    val touchTestEvent = session.touchTestEvent

    /** Every cmd-13 report, repeats included, for the touch-check screen. */
    val touchTestReports = session.touchTestReports
    val firmwareVersion = session.firmwareVersion
    val alarms = session.alarms
    val pairedPhones = session.pairedPhones
    val phoneActionStatus = session.phoneActionStatus

    private val _devices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val devices: StateFlow<List<DiscoveredDevice>> = _devices.asStateFlow()

    private val _connectedDevice = MutableStateFlow<DiscoveredDevice?>(null)
    val connectedDevice: StateFlow<DiscoveredDevice?> = _connectedDevice.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    /** True while an automatic reconnect is opening the saved headset. */
    private val _reconnecting = MutableStateFlow(false)
    val reconnecting: StateFlow<Boolean> = _reconnecting.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    /** In-flight [launch] actions; "Applying…" is on while this is above zero. */
    private var busyOps = 0
    /** Delayed clear that keeps the state from strobing between back-to-back actions. */
    private var busySettleJob: Job? = null

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val appearancePrefs = getApplication<Application>()
        .getSharedPreferences(AppearanceStore.PREFERENCES, Context.MODE_PRIVATE)

    private val integrationPrefs = getApplication<Application>()
        .getSharedPreferences(IntegrationStore.PREFERENCES, Context.MODE_PRIVATE)

    private val _integrations = MutableStateFlow(IntegrationStore.read(integrationPrefs))

    /** How the app behaves on the phone while its screen is closed. */
    val integrations: StateFlow<IntegrationSettings> = _integrations.asStateFlow()

    fun setIntegrations(settings: IntegrationSettings) {
        IntegrationStore.write(integrationPrefs, settings)
        _integrations.value = settings
    }

    /** Settings that follow the app on screen, and what they are doing now. */
    val appProfiles = AppProfileEngine(
        store = AppProfileStore(application),
        foreground = ForegroundAppReader(application),
        headset = AppProfileTarget(),
        scope = viewModelScope,
    )

    /** Groups of settings to change at one tap. */
    val scenes = SceneStore(application) { application.appText(it) }

    private val signals = PhoneSignals(application)

    /** Whether walking can be noticed on this phone, and whether the user allowed it. */
    val hasStepSensor: Boolean get() = signals.hasStepSensor
    val maySeeSteps: Boolean get() = signals.maySeeSteps

    private val situationPrefs =
        application.getSharedPreferences(SituationSettings.PREFERENCES, Context.MODE_PRIVATE)
    private val _situations = MutableStateFlow(SituationSettings.load(situationPrefs))

    /** Noise modes for calls and walks. */
    val situations: StateFlow<SituationSettings> = _situations.asStateFlow()
    private val situationEngine = SituationEngine(NoiseTarget())

    /** Runs again when the step permission was granted, which nothing announces. */
    private val stepPermissionCheck = MutableStateFlow(0)

    val hearingTest = HearingTestRunner(viewModelScope, HearingTarget())

    private val lastDevicePrefs = getApplication<Application>()
        .getSharedPreferences(LAST_DEVICE_PREFERENCES, Context.MODE_PRIVATE)

    /** The automatic reconnect attempt in flight, if any. */
    private var autoConnectJob: Job? = null

    /** The connection the user started from the device list, while it is being opened. */
    private var connectJob: Job? = null

    private val _connecting = MutableStateFlow(false)

    /**
     * True while the app is trying to reach a headset, whoever started it: the user, the
     * launch-time reconnect, or the session after a drop. This is when [cancelConnect] applies.
     */
    val connecting: StateFlow<Boolean> = combine(
        connectionState,
        session.active,
        _reconnecting,
        _connecting,
    ) { state, active, reconnecting, connecting ->
        state !is ConnectionState.Connected &&
            (state == ConnectionState.Connecting || active || reconnecting || connecting)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** When [ensureConnection] last tried, so resume events do not repeat it immediately. */
    private var lastAutoConnectMillis: Long? = null

    private val _appearance = MutableStateFlow(AppearanceStore.read(appearancePrefs))
    val appearance: StateFlow<AppearanceSettings> = _appearance.asStateFlow()

    /** Applies and stores the whole appearance; the choice survives the next launch. */
    fun setAppearance(settings: AppearanceSettings) {
        AppearanceStore.write(appearancePrefs, settings)
        _appearance.value = settings
    }

    private val _uiLanguage = MutableStateFlow(
        UiLanguage.fromStored(appearancePrefs.getString(AppearanceStore.KEY_UI_LANGUAGE, null)),
    )
    val uiLanguage: StateFlow<UiLanguage> = _uiLanguage.asStateFlow()

    /** Switches the UI language; the choice survives the next launch. */
    fun setUiLanguage(language: UiLanguage) {
        appearancePrefs.edit().putString(AppearanceStore.KEY_UI_LANGUAGE, language.name).apply()
        _uiLanguage.value = language
    }

    private var scanJob: Job? = null

    /** Control endpoint and display name the automation engine is keyed by. */
    private var automationTarget: Pair<String, String>? = null

    // --- state the init block below touches ---
    // Declared before `init`: Kotlin runs initializers in declaration order, and the
    // connection-state collector emits its current value synchronously when it starts, so
    // anything it writes must already exist by then.

    /** Bundled AutoEq correction profiles for QCY models. */
    val autoEqProfiles: List<AutoEqProfile> = QcyAutoEqProfiles.profiles

    private val _autoEqStatus = MutableStateFlow<AutoEqStatus?>(null)
    val autoEqStatus: StateFlow<AutoEqStatus?> = _autoEqStatus.asStateFlow()

    /** The profile saved for the connected headset, if any; reapplied on every connect. */
    private val _savedAutoEqProfile = MutableStateFlow<String?>(null)
    val savedAutoEqProfile: StateFlow<String?> = _savedAutoEqProfile.asStateFlow()

    private var soundStartJob: Job? = null

    /** Watches noise mode, volume, calls and steps while the headset accepts writes. */
    private var signalJob: Job? = null

    /** Set between the app's screen being closed and it being opened again. */
    private var screenClosed = false

    /** Report files on disk, newest first, for the compare pickers. */
    private val _savedProbeReports = MutableStateFlow<List<SavedProbeReport>>(emptyList())
    val savedProbeReports: StateFlow<List<SavedProbeReport>> = _savedProbeReports.asStateFlow()

    /**
     * Watches for the remembered headset coming back.
     *
     * QcySession retries a dropped link a few times, but a headset that was off or in its case
     * comes back later than that. Android announces every new ACL link; when it is the saved
     * headset, the session is re-opened without the user touching the app.
     */
    private val aclReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
            val device = intent.getParcelableExtra(
                BluetoothDevice.EXTRA_DEVICE,
                BluetoothDevice::class.java,
            ) ?: return
            if (!isRememberedEndpoint(device)) return
            if (screenClosed && !_integrations.value.keepConnected) return
            ensureConnection()
        }
    }

    /** True when [device] is the saved control or audio identity of the last headset. */
    @SuppressLint("MissingPermission") // Without the permission the name reads as null below.
    private fun isRememberedEndpoint(device: BluetoothDevice): Boolean {
        val address = runCatching { device.address }.getOrNull()
        val control = lastDevicePrefs.getString(KEY_LAST_CONTROL_ADDRESS, null)
        if (control == null) return false
        if (address != null && (address.equals(control, true) ||
                address.equals(lastDevicePrefs.getString(KEY_LAST_MEDIA_ADDRESS, null), true))
        ) {
            return true
        }
        // Addresses can be random per boot on some firmware; fall back to the model name.
        val savedName = lastDevicePrefs.getString(KEY_LAST_CONTROL_NAME, null) ?: return false
        val arrivingName = runCatching { device.name }.getOrNull() ?: return false
        val savedKey = BleScanner.baseKeyOf(savedName)
        return savedKey.isNotEmpty() && savedKey == BleScanner.baseKeyOf(arrivingName)
    }

    init {
        // A protected system broadcast, so it can stay unexported.
        getApplication<Application>().registerReceiver(
            aclReceiver,
            IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED),
            Context.RECEIVER_NOT_EXPORTED,
        )
        // Hold the process up for as long as a session is open. Without this Android caches the
        // app seconds after the UI leaves the foreground and later kills it, which silently ends
        // the GATT session and every notification the headset pushes.
        // It stays up through a short drop too: a process that gets frozen between two
        // reconnect attempts never makes the second one, and Android may refuse to start the
        // service again while the app is in the background.
        viewModelScope.launch {
            combine(connectionState, session.active) { state, active ->
                active || state is ConnectionState.Connected
            }.distinctUntilChanged().collect { open ->
                if (open) {
                    ConnectionKeepAliveService.start(
                        getApplication(),
                        automationTarget?.second.orEmpty(),
                    )
                } else {
                    ConnectionKeepAliveService.stop(getApplication())
                }
            }
        }
        // Load the stored settings as soon as the link is up, because the settings pages open
        // then. A session that drops and is re-opened by QcySession's reconnect loop goes
        // through these states again, so [automationTarget] has to outlive the drop.
        viewModelScope.launch {
            connectionState.collect { state ->
                when (state) {
                    is ConnectionState.Connected -> {
                        automationTarget?.let { (address, name) ->
                            automation.attach(address, name)
                            equalizerDirector.attach(address)
                        }
                        _savedAutoEqProfile.value = savedAutoEqProfileName(state.address)
                    }
                    ConnectionState.Disconnected,
                    is ConnectionState.Failed,
                    -> {
                        _savedAutoEqProfile.value = null
                        automation.detach()
                    }
                    ConnectionState.Connecting -> Unit
                }
            }
        }
        // Write to the headset only once the protocol is set up, after every (re)connect.
        viewModelScope.launch {
            session.ready.collect { ready ->
                soundStartJob?.cancel()
                soundStartJob = null
                signalJob?.cancel()
                signalJob = null
                if (ready) {
                    val started = startSound()
                    soundStartJob = started
                    automationTarget?.let { (address, name) ->
                        automation.start(address, name, after = started)
                    }
                    // Its writes come last: what the app on screen asks for wins over the
                    // settings that are applied on every connect.
                    appProfiles.start(after = automation.settled)
                    signalJob = followSignals()
                } else {
                    hearingTest.stop()
                    appProfiles.stop()
                    automation.stop()
                    equalizerDirector.stop()
                }
            }
        }
        // A saved curve can be in use for a noise mode while it is changed or deleted.
        viewModelScope.launch {
            eqLibrary.curves.drop(1).collect { attempt { equalizerDirector.refresh() } }
        }
        viewModelScope.launch {
            situations.collect { situationEngine.onSettings(it) }
        }
        // Android drops the GATT link along with the process, so after the app is swiped away
        // the headset is still paired but no longer controlled. Re-open the last session on
        // launch; an explicit disconnect or "Forget" clears the saved headset and opts out.
        ensureConnection()
        refreshSavedProbeReports()
    }

    // --- scanning / connection ---

    fun toggleScan() {
        if (scanJob?.isActive == true) stopScan() else startScan()
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _scanning.value = false
    }

    /**
     * Opens the control session.
     *
     * When the headset advertises a separate audio identity, the two scan rows resolve to the
     * same pair: the companion address serves the GATT session, the classic address serves
     * audio, which the system brings up on its own.
     */
    fun connect(device: DiscoveredDevice) {
        // A manual choice wins over the automatic reconnect, which may still be in flight.
        cancelConnectJobs()
        stopScan()
        val named = device.withBestName()
        val endpoints = resolveHeadsetEndpoints(named, _devices.value)
        val control = endpoints.control
        val media = endpoints.media
        // The control endpoint is the companion when the headset advertises one, so this key
        // is the same no matter which of the two scan rows the user tapped.
        automationTarget = control.address to named.displayName
        _connecting.value = true
        val job = launchAction {
            session.connect(
                address = control.address,
                name = control.name ?: named.displayName,
                newJieLi = control.advertisement?.isNewJieLi,
                family = control.family,
            )
            _connectedDevice.value = named
            rememberSession(control, media)
        }
        connectJob = job
        job.invokeOnCompletion {
            viewModelScope.launch { if (connectJob === job) _connecting.value = false }
        }
    }

    /**
     * Stops trying to reach a headset, whoever started it.
     *
     * Unlike [disconnect] this keeps the remembered headset: giving up on a headset that is
     * out of range now says nothing about the next launch.
     */
    fun cancelConnect() {
        cancelConnectJobs()
        // Otherwise the next resume event would start all over right away.
        lastAutoConnectMillis = SystemClock.elapsedRealtime()
        runCatching { session.disconnect() }
    }

    private fun cancelConnectJobs() {
        autoConnectJob?.cancel()
        autoConnectJob = null
        connectJob?.cancel()
        connectJob = null
        _connecting.value = false
    }

    /**
     * Re-opens the session for the headset that was connected when the app was last used.
     *
     * Called on launch and again whenever the app returns to the foreground, at most once per
     * [AUTO_CONNECT_RETRY_MILLIS]. It stays silent: a headset that is off or out of range must
     * not produce an error dialog over the device list. An explicit [disconnect] or
     * [forgetDevice] clears the remembered headset, so neither auto-connects afterwards.
     */
    fun ensureConnection() {
        if (autoConnectJob?.isActive == true) return
        val now = SystemClock.elapsedRealtime()
        val last = lastAutoConnectMillis
        if (last != null && now - last < AUTO_CONNECT_RETRY_MILLIS) return
        lastAutoConnectMillis = now
        autoConnectJob = viewModelScope.launch {
            try {
                autoConnectRemembered()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A headset that is off or out of range must not raise an error on startup;
                // the user can still connect by hand from the device list.
            }
        }
    }

    private suspend fun autoConnectRemembered() {
        if (_busy.value || scanJob?.isActive == true) return
        // After a drop the session retries by itself; only step in once it has given up.
        combine(session.ready, session.active) { ready, active -> ready || !active }.first { it }
        if (!isLinkIdle()) return
        val preferences = lastDevicePrefs
        val controlAddress = preferences.getString(KEY_LAST_CONTROL_ADDRESS, null) ?: return
        val controlName = preferences.getString(KEY_LAST_CONTROL_NAME, null)
        val mediaAddress = preferences.getString(KEY_LAST_MEDIA_ADDRESS, null)
        val mediaName = preferences.getString(KEY_LAST_MEDIA_NAME, null)
        val hasNewJieLi = preferences.getBoolean(KEY_LAST_HAS_NEW_JIELI, false)
        val newJieLi = if (hasNewJieLi) preferences.getBoolean(KEY_LAST_NEW_JIELI, false) else null
        val family = preferences.getString(KEY_LAST_FAMILY, null)
            ?.let { stored -> dev.hyperqcy.protocol.QcyFamily.entries.firstOrNull { it.name == stored } }

        val bluetoothOn = runCatching {
            getApplication<Application>()
                .getSystemService(android.bluetooth.BluetoothManager::class.java)
                ?.adapter
                ?.isEnabled == true
        }.getOrDefault(false)
        if (!bluetoothOn) return

        delay(AUTO_CONNECT_STARTUP_DELAY_MILLIS)
        // The user may have connected, started a scan or left in the meantime.
        if (_busy.value || scanJob?.isActive == true) return
        if (!isLinkIdle()) return
        if (lastDevicePrefs.getString(KEY_LAST_CONTROL_ADDRESS, null) != controlAddress) return

        val control = rememberedDevice(controlAddress, controlName)
        val media = mediaAddress
            ?.takeIf { !it.equals(controlAddress, ignoreCase = true) }
            ?.let { rememberedDevice(it, mediaName) }
            ?: rememberedDevice(controlAddress, controlName)

        automationTarget = control.address to control.displayName
        if (_devices.value.isEmpty()) {
            // Show the remembered headset while the scan list is otherwise empty.
            _devices.value = listOf(control, media).distinctBy { it.address }
        }

        _reconnecting.value = true
        try {
            session.connect(
                address = control.address,
                name = control.name ?: control.displayName,
                newJieLi = newJieLi,
                family = family,
            )
            _connectedDevice.value = control
        } finally {
            _reconnecting.value = false
        }
    }

    /** An earlier failed attempt leaves the link in `Failed`, which is as free as `Disconnected`. */
    private fun isLinkIdle(): Boolean = when (session.connectionState.value) {
        ConnectionState.Disconnected, is ConnectionState.Failed -> true
        ConnectionState.Connecting, is ConnectionState.Connected -> false
    }

    /** A scan result rebuilt from storage, with no advertisement to parse. */
    private fun rememberedDevice(address: String, name: String?): DiscoveredDevice =
        DiscoveredDevice(
            address = address,
            name = name,
            rssi = Int.MIN_VALUE,
            serviceUuids = emptyList(),
            manufacturerData = emptyMap(),
            lastSeenMillis = System.currentTimeMillis(),
            isBonded = true,
        )

    /** Saves the pair so the next launch can re-open the same endpoints. */
    private fun rememberSession(control: DiscoveredDevice, media: DiscoveredDevice?) {
        val newJieLi = control.advertisement?.isNewJieLi
        lastDevicePrefs.edit()
            .putString(KEY_LAST_CONTROL_ADDRESS, control.address)
            .putString(KEY_LAST_CONTROL_NAME, control.name)
            .putString(KEY_LAST_MEDIA_ADDRESS, media?.address)
            .putString(KEY_LAST_MEDIA_NAME, media?.name)
            .putString(KEY_LAST_FAMILY, control.family?.name)
            .putBoolean(KEY_LAST_NEW_JIELI, newJieLi == true)
            .putBoolean(KEY_LAST_HAS_NEW_JIELI, newJieLi != null)
            .apply()
    }

    /** Forgets the saved headset so the app does not reconnect to it by itself. */
    private fun forgetRememberedSession() {
        lastDevicePrefs.edit().clear().apply()
    }

    /**
     * Fills in a name the advertisement did not carry.
     *
     * Early scan results often have no name at all; taking the placeholder "QCY headset" at
     * face value would also make the H3 look like an unnamed device, which disables its
     * button map. A named scan result for the same address, or the bonded device's system
     * name, is authoritative.
     */
    @SuppressLint("MissingPermission") // Without the permission the scan result's name is kept.
    private fun DiscoveredDevice.withBestName(): DiscoveredDevice {
        if (!name.isNullOrBlank()) return this
        val known = _devices.value
            .firstOrNull { it.address.equals(address, ignoreCase = true) }
            ?.name
            ?.takeIf { it.isNotBlank() }
        val system = runCatching {
            getApplication<Application>()
                .getSystemService(android.bluetooth.BluetoothManager::class.java)
                ?.adapter
                ?.getRemoteDevice(address)
                ?.name
        }.getOrNull()?.takeIf { it.isNotBlank() }
        return copy(name = known ?: system ?: name)
    }

    fun disconnect() {
        cancelConnectJobs()
        forgetRememberedSession()
        runCatching { session.disconnect() }
        automationTarget = null
        _connectedDevice.value = null
        _devices.value = emptyList()
    }

    /**
     * Drops the current headset and stops background reconnection.
     * TODO: real unpair — `removeBond` is a hidden API, so the system bond remains.
     */
    fun forgetDevice() = disconnect()

    // --- noise control ---

    fun setNoiseMode(mode: NoiseMode) = launch { session.setNoiseMode(mode) }

    /**
     * Sets [mode] from outside the app: the notification, the tile or the widget.
     *
     * The process may have been started just for this, so the remembered headset is connected
     * first and the settings applied on connect are let through before the user's choice.
     * Returns false when no headset could be reached in time.
     */
    suspend fun requestNoiseMode(mode: NoiseMode): Boolean {
        if (!session.ready.value) {
            if (isLinkIdle()) {
                // The user asked for this one, so the gap between automatic tries is no reason
                // to do nothing.
                lastAutoConnectMillis = null
                ensureConnection()
            }
            withTimeoutOrNull(REQUEST_CONNECT_TIMEOUT_MILLIS) { session.ready.first { it } }
                ?: return false
            withTimeoutOrNull(REQUEST_SETTLE_TIMEOUT_MILLIS) { automation.settled.first { it } }
        }
        return runCatching { session.setNoiseMode(mode) }
            .onFailure { if (it is CancellationException) throw it }
            .isSuccess
    }

    fun setAncScene(scene: AncScene) = launch { session.setAncScene(scene) }

    fun setAncLevel(level: Int) {
        val clamped = level.coerceIn(0, 100)
        // An unreported ANC setting is not a reason to refuse the write: models such as the
        // T13 ANC can be driven with a scene even when the read never answered.
        launch { session.setAncLevel(clamped) }
    }

    fun setAnc(setting: AncSetting) = launch { session.setAnc(setting) }

    fun setMonitor(enabled: Boolean) = launch { session.setMonitor(enabled) }
    fun setWindDetection(enabled: Boolean) = launch { session.setWindDetection(enabled) }
    fun setEnvAdaptation(value: Int) = launch { session.setEnvAdaptation(value) }
    fun setFocusMode(value: Int) = launch { session.setFocusMode(value) }
    fun setSpaceAudio(enabled: Boolean) = launch { session.setSpaceAudio(enabled) }
    fun setSpaceAudioMode(value: Int) = launch { session.setSpaceAudioMode(value) }

    // --- sound ---

    fun setEqualizer(setting: EqSettings) = chooseEq(HeadsetEq.Parametric(listOf(setting)))

    /** Makes [eq] the user's curve; a saved AutoEQ profile would undo it on the next connect. */
    private fun chooseEq(eq: HeadsetEq) {
        clearSavedAutoEq()
        launch { equalizerDirector.choose(eq) }
    }

    private val eqDeviceName: String?
        get() = reportedName.value ?: connectedDevice.value?.displayName

    /** Applies a band-gain change to [target] — shared, left, or right, as reported. */
    fun setEqBand(target: EqSettings, index: Int, gainCentiDb: Int) {
        setEqualizer(target.withBandGain(index, gainCentiDb))
    }

    fun setEqPreset(target: EqSettings, index: Int) {
        setEqualizer(target.selecting(eqDeviceName, index))
    }

    fun setEqMasterGain(target: EqSettings, centiDb: Int) {
        setEqualizer(target.copy(index = EqPreset.CUSTOM_INDEX, masterGainCentiDb = centiDb))
    }

    /** Standard preset, flat bands, zero master gain. */
    fun resetEqualizer(target: EqSettings) {
        chooseEq(HeadsetEq.Parametric(listOf(target)).flat())
    }

    // --- SDK graphic equaliser (models without a parametric EQ, e.g. T13 ANC) ---

    fun setClassicEqPreset(index: Int) {
        chooseEq(HeadsetEq.Graphic(shownGraphicEq().selecting(index)))
    }

    private fun shownGraphicEq(): ClassicEqualizer? = (equalizerDirector.shown() as? HeadsetEq.Graphic)?.eq

    fun setClassicEqBand(index: Int, gainDb: Int, baseGains: List<Int>? = null) {
        // The page passes the curve it draws: for a preset the headset reports filler only.
        val base = baseGains?.takeIf { it.size == ClassicEqualizer.BAND_COUNT }
            ?: shownGraphicEq()?.takeUnless { it.isPresetFill }?.gains
            ?: ClassicEqualizer.flat().gains
        val curve = ClassicEqualizer(
            ClassicEqualizer.MODE_CUSTOM,
            base.map { it.coerceIn(-ClassicEqualizer.GAIN_LIMIT_DB, ClassicEqualizer.GAIN_LIMIT_DB) },
        )
        chooseEq(HeadsetEq.Graphic(curve.withBandGain(index, gainDb)))
    }

    /**
     * Rewrites [target] on [deviceName]'s panel ten-band parametric grid (the H3 panel:
     * 55 Hz – 22 kHz). The vendor panel's layout is the whole EQ surface for that model;
     * a preset reports fewer bands, so this opens the remaining bands for editing.
     */
    fun usePanelEqLayout(target: EqSettings, deviceName: String?) {
        val layout = EqPanelPresets.layoutFor(deviceName) ?: return
        setEqualizer(target.onPanelLayout(layout))
    }

    fun resetClassicEq() = chooseEq(HeadsetEq.Graphic(ClassicEqualizer.flat()))

    /** Changes one band outright; the custom curve can place it anywhere. */
    fun setEqBandShape(target: EqSettings, index: Int, band: EqBand) =
        setEqualizer(target.withBand(index, band, autoEqLimitDbFor(eqDeviceName) * 100))

    fun addEqBand(target: EqSettings) = setEqualizer(target.withNewBand())

    fun removeEqBand(target: EqSettings, index: Int) = setEqualizer(target.withoutBand(index))

    // --- sound: what the app adds on top ---

    /** Bass, vocals and treble, on top of whatever curve is in use. */
    fun setTone(tone: ToneSetting) = changeSound { it.copy(tone = tone.clamped()) }

    fun setQuietListening(enabled: Boolean) = changeSound { it.copy(quietListening = enabled) }

    /** Uses the saved curve [name] in [mode]; null goes back to the normal curve there. */
    fun setModeCurve(mode: NoiseMode, name: String?) = changeSound {
        it.copy(modeCurves = if (name == null) it.modeCurves - mode else it.modeCurves + (mode to name))
    }

    private fun changeSound(change: (SoundSettings) -> SoundSettings) = launch {
        equalizerDirector.onVolume(signals.volume())
        equalizerDirector.update(change)
    }

    // --- sound: comparison ---

    /** The curve [side] stands for on this headset, or null when it no longer exists. */
    private fun curveOf(side: ComparedCurve): HeadsetEq? {
        val own = equalizerDirector.chosen()
        return when (side) {
            ComparedCurve.Current -> own
            ComparedCurve.Flat -> own?.flat()
            is ComparedCurve.Saved -> eqLibrary.find(side.name)?.let { equalizerDirector.fit(it.shared) }
        }
    }

    /** Plays one of two curves, both equally loud when [sameLoudness] is set. */
    fun playComparison(first: ComparedCurve, second: ComparedCurve, playSecond: Boolean, sameLoudness: Boolean) =
        launch {
            val a = curveOf(first)?.let(equalizerDirector::corrected) ?: return@launch
            val b = curveOf(second)?.let(equalizerDirector::corrected) ?: return@launch
            val (left, right) = if (sameLoudness) a.levelWith(b, eqDeviceName) else a to b
            equalizerDirector.preview(if (playSecond) right else left, shaped = false)
        }

    /** Back to the user's curve, as the compare page is left. */
    fun endComparison() {
        viewModelScope.launch { attempt { equalizerDirector.endPreview() } }
    }

    /** Makes the curve that won the comparison the user's own. */
    fun keepCompared(side: ComparedCurve) {
        if (side == ComparedCurve.Current) return endComparison()
        val eq = curveOf(side) ?: return
        chooseEq(eq)
    }

    // --- scenes ---

    /**
     * Applies [scene] in one go. What this headset does not have is passed over, and game mode
     * comes last because some models restart for it.
     */
    fun applyScene(scene: Scene) = launch {
        val curve = scene.curve?.let(eqLibrary::find)
        if (curve != null) clearSavedAutoEq()
        scene.noiseMode?.let { mode ->
            if (mode == NoiseMode.ANC && scene.ancScene != null) {
                // Models name their scenes differently; one this model lacks becomes plain ANC.
                val supported = scene.ancScene.takeIf { it in AncScene.scenesFor(eqDeviceName) }
                if (supported != null) session.setAncScene(supported) else session.setNoiseMode(mode)
            } else {
                session.setNoiseMode(mode)
            }
        }
        if (curve != null) equalizerDirector.choose(curve.shared)
        scene.touchControls?.let { if (session.touchControls.value != null) session.setTouchControls(it) }
        val game = currentGameMode()
        if (scene.gameMode != null && game != null && game != scene.gameMode) writeGameMode(scene.gameMode)
    }

    // --- calls and walks ---

    fun setSituations(settings: SituationSettings) {
        SituationSettings.save(situationPrefs, settings)
        _situations.value = settings
    }

    /** Call after the step permission was answered. */
    fun onStepPermissionChanged() {
        stepPermissionCheck.update { it + 1 }
    }

    /**
     * Restores the user's curve and the corrections on top after a connect, then the saved
     * AutoEQ profile. The equaliser report decides what can be written, so it is waited for.
     */
    private fun startSound(): Job = viewModelScope.launch {
        session.awaitEqualizerReport(AUTO_EQ_REPORT_TIMEOUT_MILLIS)
        delay(AUTO_EQ_SETTLE_MILLIS)
        if (session.transport.value == null) return@launch
        automationTarget?.first?.let { address ->
            attempt { equalizerDirector.start(address, currentNoiseMode(), signals.volume()) }
        }
        reapplySavedAutoEq()
    }

    @OptIn(FlowPreview::class)
    private fun followSignals(): Job = viewModelScope.launch {
        launch {
            // The headset passes through other modes on the way when a button steps through them.
            combine(session.ancSetting, session.noiseMode) { anc, mode -> anc?.mode ?: mode }
                .distinctUntilChanged()
                .debounce(MODE_SETTLE_MILLIS)
                .collect { attempt { equalizerDirector.onNoiseMode(it) } }
        }
        launch {
            soundSettings.map { it.quietListening }.distinctUntilChanged().collectLatest { on ->
                if (!on) return@collectLatest
                signals.volumes().debounce(VOLUME_SETTLE_MILLIS)
                    .collect { attempt { equalizerDirector.onVolume(it) } }
            }
        }
        launch {
            // What is applied on every connect comes first, so that it is what is put back.
            automation.settled.first { it }
            situationEngine.onConnected()
            launch {
                situations.map { it.callMode != null }.distinctUntilChanged().collectLatest { on ->
                    if (on) signals.calls().collect { situationEngine.onCall(it) }
                }
            }
            combine(situations.map { it.followMotion }, stepPermissionCheck) { on, _ -> on }
                .collectLatest { on ->
                    if (on) signals.walking().collect { situationEngine.onWalking(it) }
                }
        }
    }

    private fun currentNoiseMode(): NoiseMode? = session.ancSetting.value?.mode ?: session.noiseMode.value

    private fun currentGameMode(): Boolean? = session.gameMode.value ?: session.gameConfig.value?.enabled

    private suspend fun writeGameMode(enabled: Boolean) {
        val config = session.gameConfig.value
        if (session.gameMode.value == null && config != null) {
            session.setGameConfig(enabled, config.tipEnabled)
        } else {
            session.setGameMode(enabled)
        }
    }

    /** Runs a write nobody asked for just now: a dropped link is not worth a message. */
    private suspend fun attempt(write: suspend () -> Unit) {
        try {
            write()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "automatic write failed", e)
        }
    }

    private inner class NoiseTarget : NoiseControl {
        override fun noiseMode(): NoiseMode? = currentNoiseMode()
        override suspend fun setNoiseMode(mode: NoiseMode) = session.setNoiseMode(mode)
    }

    private inner class HearingTarget : HearingSetup {
        private var volumeBefore: Int? = null

        override val model: String? get() = eqDeviceName

        override suspend fun prepare(): HearingProblem? {
            val own = equalizerDirector.chosen() ?: return HearingProblem.NO_HEADSET
            if (!signals.playsOverBluetooth) return HearingProblem.NO_HEADSET
            if (!equalizerDirector.preview(own.flat(), shaped = false)) return HearingProblem.SPATIAL_SOUND
            volumeBefore = signals.holdVolume(HEARING_TEST_VOLUME)
            return null
        }

        override suspend fun restore() {
            volumeBefore?.let(signals::restoreVolume)
            volumeBefore = null
            attempt { equalizerDirector.endPreview() }
        }
    }

    /** The equaliser of the open session. */
    private inner class SessionEqualizer : EqOutput {
        override val deviceName: String? get() = eqDeviceName

        override fun reported(): HeadsetEq? =
            parametricEqualizers().takeIf { it.isNotEmpty() }?.let(HeadsetEq::Parametric)
                ?: session.classicEq.value?.let(HeadsetEq::Graphic)

        // The H3 family always has a parametric one; without a report it is just late.
        override val takesGraphicUnseen: Boolean
            get() = session.transport.value == Transport.JIELI && EqPanelPresets.layoutFor(deviceName) == null

        override suspend fun write(eq: HeadsetEq) {
            when (eq) {
                is HeadsetEq.Parametric -> eq.curves.forEach { session.setEqualizer(it) }
                is HeadsetEq.Graphic ->
                    if (eq.eq.isCustom) {
                        session.setClassicEqCurve(eq.eq.gains)
                    } else {
                        session.setClassicEqPreset(eq.eq.mode)
                    }
            }
        }
    }

    private fun StateFlow<EqSettings?>.beforeCorrections(): StateFlow<EqSettings?> =
        combine(this, equalizerDirector.source) { reported, source ->
            (source as? HeadsetEq.Parametric)?.curves?.firstOrNull { it.command == reported?.command } ?: reported
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Writes a community-shared curve to the headset's equaliser.
     *
     * Parametric headsets receive the shared bands directly (or a ten-band approximation
     * when the sender used a graphic equaliser); graphic headsets receive the curve sampled
     * at their fixed octave bands, shifted and clamped to their gain limit. No settings
     * outside the equaliser are touched.
     */
    fun importSharedEq(shared: SharedEq) {
        clearSavedAutoEq()
        launch { equalizerDirector.choose(shared) }
    }

    private fun parametricEqualizers(): List<EqSettings> = listOfNotNull(
        session.equalizer.value,
        session.equalizerLeft.value,
        session.equalizerRight.value,
    ).distinctBy { it.command }

    /** The session as [AppProfileEngine] sees it. */
    private inner class AppProfileTarget : AppProfileHeadset {
        override fun noiseMode(): NoiseMode? = currentNoiseMode()

        override fun gameMode(): Boolean? = currentGameMode()

        override suspend fun setNoiseMode(mode: NoiseMode) = session.setNoiseMode(mode)

        override suspend fun setGameMode(enabled: Boolean) = writeGameMode(enabled)

        // The director keeps the user's curve underneath while the app's one is in use.
        override fun equalizer(): Any? = equalizerDirector.chosen()

        override suspend fun setCurve(name: String): Boolean {
            val curve = eqLibrary.find(name) ?: return false
            return equalizerDirector.useForApp(curve.shared)
        }

        override suspend fun restoreEqualizer(saved: Any) = equalizerDirector.endApp()

        override suspend fun keepCurve() = equalizerDirector.keepAppCurve()
    }

    // --- backup ---

    /** Every setting the app keeps, as the text of a backup file. */
    fun exportBackup(): String = FullBackup.export(getApplication())

    /**
     * Replaces the app's settings with those in [text] and starts using them at once.
     * Returns false, changing nothing, when [text] is not a HyperQCY backup.
     */
    fun restoreBackup(text: String): Boolean {
        if (!FullBackup.restore(getApplication(), text)) return false
        _appearance.value = AppearanceStore.read(appearancePrefs)
        _uiLanguage.value =
            UiLanguage.fromStored(appearancePrefs.getString(AppearanceStore.KEY_UI_LANGUAGE, null))
        _integrations.value = IntegrationStore.read(integrationPrefs)
        eqLibrary.reload()
        appProfiles.reload()
        automation.reload()
        scenes.reload()
        setSituations(SituationSettings.load(situationPrefs))
        viewModelScope.launch { attempt { equalizerDirector.refresh() } }
        _savedAutoEqProfile.value =
            (connectionState.value as? ConnectionState.Connected)?.let { savedAutoEqProfileName(it.address) }
        return true
    }

    // --- outside the app's screen ---

    /** Classic Bluetooth address and name of the remembered headset, for the companion link. */
    fun rememberedHeadset(): RememberedHeadset? {
        val control = lastDevicePrefs.getString(KEY_LAST_CONTROL_ADDRESS, null) ?: return null
        val media = lastDevicePrefs.getString(KEY_LAST_MEDIA_ADDRESS, null)
        return RememberedHeadset(
            address = media ?: control,
            name = lastDevicePrefs.getString(KEY_LAST_MEDIA_NAME, null)
                ?: lastDevicePrefs.getString(KEY_LAST_CONTROL_NAME, null),
        )
    }

    /** The key per-headset data is stored under, or null while no headset is in use. */
    val headsetKey: String? get() = automationTarget?.first

    /** The app's screen was opened. */
    fun onScreenOpened() {
        screenClosed = false
    }

    /**
     * The app's screen was closed for good. The session stays open for the notification, the
     * tile and the widget unless the user turned that off.
     */
    fun onScreenClosed() {
        screenClosed = true
        stopScan()
        if (_integrations.value.keepConnected) return
        cancelConnect()
        // Opening the app again must connect straight away.
        lastAutoConnectMillis = null
    }

    fun requestClassicEq() = launch { session.requestClassicEq() }

    fun setMusicMode(value: Int) = launch { session.setMusicMode(value) }
    fun setPlayMode(value: Int) = launch { session.setPlayMode(value) }
    fun musicControl(action: MusicAction) = launch { session.musicControl(action) }
    fun setLdac(enabled: Boolean) = launch { session.setLdac(enabled) }

    fun setMultipoint(enabled: Boolean) = launch { session.setMultipoint(enabled) }

    fun setCompactnessEnabled(enabled: Boolean) = launch {
        session.setCompactnessEnabled(enabled)
    }

    fun setAiAncEnabled(enabled: Boolean) = launch { session.setAiAncEnabled(enabled) }

    fun setAiAncConfig(entry: AiAncState) = launch { session.setAiAncConfig(entry) }

    fun resetAiAncConfigs() = launch { session.resetAiAncConfigs() }

    fun enterAiAncPreview() = launch { session.enterAiAncPreview() }

    fun previewAiAnc(mode: Int, subScene: Int, noiseValue: Int) = launch {
        session.previewAiAnc(mode, subScene, noiseValue)
    }

    fun exitAiAncPreview() = launch { session.exitAiAncPreview() }

    fun refreshAiAnc() = launch { session.requestAiAncConfig() }

    fun setAiPick(enabled: Boolean, index: Int) = launch { session.setAiPick(enabled, index) }

    fun addAlarm(hour: Int, minute: Int, cycle: Int) = launch {
        session.addAlarm(hour, minute, cycle)
    }

    fun editAlarm(alarm: Alarm) = launch { session.editAlarm(alarm) }

    fun setAlarmEnabled(id: Int, enabled: Boolean) = launch {
        session.setAlarmEnabled(id, enabled)
    }

    fun deleteAlarm(id: Int) = launch { session.deleteAlarm(id) }

    fun connectPairedPhone(mac: String) = launch { session.connectPairedPhone(mac) }

    fun disconnectPairedPhone(mac: String) = launch { session.disconnectPairedPhone(mac) }

    fun deletePairedPhone(mac: String) = launch { session.deletePairedPhone(mac) }

    fun clearPhoneActionStatus() = session.clearPhoneActionStatus()

    fun setBalance(value: Int) = launch { session.setBalance(value) }
    fun setPromptVolume(current: Int) = launch { session.setPromptVolume(current) }
    fun setVolume(left: Int, right: Int) = launch { session.setVolume(left, right) }

    // --- touch ---

    fun setTouchAction(gestureId: Int, action: TouchAction) = launch {
        session.setTouchAction(gestureId, action)
    }

    fun setTouchSettings(settings: TouchSettings) = launch { session.setTouchSettings(settings) }

    fun setHeadActionEnabled(enabled: Boolean) = launch { session.setHeadActionEnabled(enabled) }

    fun setHeadAction(eventId: Int, funCmd: Int) = launch { session.setHeadAction(eventId, funCmd) }

    fun setTouchTest(enabled: Boolean) = launch { session.setTouchTest(enabled) }

    // --- detection ---

    fun setWearDetection(setting: WearDetection) = launch { session.setWearDetection(setting) }
    fun setInEarDetection(enabled: Boolean) = launch { session.setInEarDetection(enabled) }
    fun setInEarSensitivity(value: Int) = launch { session.setInEarSensitivity(value) }

    // --- modes / power ---

    fun setGameMode(enabled: Boolean) = launch { session.setGameMode(enabled) }
    fun setGameConfig(enabled: Boolean, tipEnabled: Boolean) = launch {
        session.setGameConfig(enabled, tipEnabled)
    }
    fun setSleepMode(enabled: Boolean) = launch { session.setSleepMode(enabled) }
    fun setTouchControls(enabled: Boolean) = launch { session.setTouchControls(enabled) }
    fun setPromptLanguage(language: dev.hyperqcy.protocol.PromptLanguage) = launch {
        session.setPromptLanguage(language)
    }
    fun setAutoPowerOff(minutes: Int) = launch { session.setAutoPowerOff(minutes) }

    /** Command 31: power-off delay after a disconnect (H3S: 5/10/30/60 min or off). */
    fun setDisconnectPowerOff(minutes: Int) = launch { session.setDisconnectPowerOff(minutes) }

    // --- LED / case ---

    fun setLedSwitch(enabled: Boolean) = launch { session.setLedSwitch(enabled) }
    fun setLedEffect(effect: LedEffect) = launch { session.setLedEffect(effect) }
    fun flashlight(on: Boolean) = launch { session.flashlight(on) }

    // --- more ---

    fun setPairName(name: String) = launch { session.setPairName(name) }
    fun resetDefault() = launch { session.resetDefault() }
    fun clearPairing() = launch { session.clearPairing() }
    fun factoryReset() = launch { session.factoryReset() }

    fun refresh() = launch { session.refresh() }

    /**
     * Re-reads the battery level without the busy indicator, so the UI can call it whenever it
     * comes to the foreground and the displayed percentage never lags the headset.
     */
    fun refreshBattery() = viewModelScope.launch { session.refreshBattery() }

    // --- phone features (enforced by the app, not the headset) ---

    fun updateAutomation(config: DeviceAutomation) = automation.update(config)

    fun saveAutomationProfile() = automation.saveProfile()

    fun clearAutomationProfile() = automation.clearProfile()

    // --- firmware probe (read-only diagnostics) ---

    private val _probe = MutableStateFlow(ProbeRun())
    val probeState: StateFlow<ProbeRun> = _probe.asStateFlow()
    private var probeJob: Job? = null

    /** Differences between the newest report and the one before it, when both parse. */
    private val _probeDiff = MutableStateFlow<ProbeDiff?>(null)
    val probeDiff: StateFlow<ProbeDiff?> = _probeDiff.asStateFlow()

    /** The previous completed run's report, kept so the next run can be diffed against it. */
    private var previousProbeReport: Pair<String, String>? = null

    /**
     * Probes every command id with a read request and writes a raw-frame report.
     *
     * Runs sequentially on purpose: some firmware drops answers to a tight burst, and the
     * probe is meant to be a faithful record of what this headset does answer.
     */
    fun startFirmwareProbe(scope: ProbeScope) {
        if (probeJob?.isActive == true) return
        previousProbeReport = _probe.value.reportText
            ?.let { "the previous run" to it }
        val device = _connectedDevice.value
        val connected = connectionState.value as? ConnectionState.Connected
        val thorough = scope == ProbeScope.ALL
        val ids = probeCommands(scope)
        // ADV-era firmware keeps much of its state in typed attributes; the sweep names one
        // type per request, so the ones that answer are the ones the firmware really carries.
        val advTypes = if (thorough && session.transport.value == Transport.JIELI) {
            advProbeTypes(true)
        } else {
            emptyList()
        }
        val started = Date()
        val transportName = when (session.transport.value) {
            Transport.JIELI -> "JieLi RCSP"
            Transport.A001 -> "QCY A001"
            null -> "unknown"
        }
        _probe.value = ProbeRun(
            running = true,
            scope = scope,
            total = ids.size + advTypes.size,
            transport = transportName,
        )
        probeJob = viewModelScope.launch {
            val entries = mutableListOf<ProbeEntry>()
            val advEntries = mutableListOf<AdvProbeEntry>()
            val pushes = mutableListOf<ProbePush>()
            var answered = 0
            var acknowledged = 0
            // H3-class firmware reports most state as unprompted status frames rather than
            // answers to FE 01 reads, so record those too. Custom-opcode frames are probe
            // answers already counted per id; empty frames are bare ACKs.
            val pushCollector = session.jieLiPackets?.let { packets ->
                launch(start = CoroutineStart.UNDISPATCHED) {
                    packets.collect { packet ->
                        if (packet.isCommand || packet.opCode == RcspFrame.OPCODE_CUSTOM) {
                            return@collect
                        }
                        if (packet.payload.isEmpty()) return@collect
                        val hex = hexOf(RcspFrame.encode(packet))
                        val existing = pushes.indexOfFirst { it.frameHex == hex }
                        if (existing >= 0) {
                            pushes[existing] = pushes[existing].copy(
                                count = pushes[existing].count + 1,
                            )
                        } else {
                            pushes += ProbePush(
                                opcode = packet.opCode,
                                frameHex = hex,
                                decoded = describeReport(packet),
                            )
                        }
                        _probe.update { it.copy(pushes = pushes.toList()) }
                    }
                }
            }
            // H3-class firmware pushes its state only while it has a reason to, and the
            // status handshake normally runs at connect time — before the probe exists. Send
            // that same read-only handshake again here so the pushes above have something to
            // capture, and give the replies time to arrive before the sweep starts.
            if (session.transport.value == Transport.JIELI) {
                runCatching { session.provokeReports() }
                delay(PROBE_PROVOKE_WAIT_MILLIS)
            }
            try {
                for ((index, id) in ids.withIndex()) {
                    if (!isActive) break
                    // A throw means the link dropped (or the transport is gone); stop rather
                    // than record every remaining id as unanswered.
                    val probe = runCatching { session.probeCommand(id) }.getOrNull() ?: break
                    entries += commandProbeEntry(id, probe)
                    if (probe.answered) answered++
                    if (probe.acknowledged) acknowledged++
                    _probe.update {
                        it.copy(
                            processed = index + 1,
                            answered = answered,
                            acknowledged = acknowledged,
                            entries = entries.toList(),
                        )
                    }
                    delay(PROBE_COMMAND_GAP_MILLIS)
                }
                for ((index, type) in advTypes.withIndex()) {
                    if (!isActive) break
                    val probe = runCatching { session.probeAdvAttribute(type) }.getOrNull() ?: break
                    advEntries += advProbeEntry(probe)
                    _probe.update {
                        it.copy(
                            processed = ids.size + index + 1,
                            advEntries = advEntries.toList(),
                        )
                    }
                    delay(PROBE_COMMAND_GAP_MILLIS)
                }
            } finally {
                pushCollector?.cancel()
                val report = buildProbeReport(
                    deviceName = device?.displayName ?: "QCY headset",
                    address = connected?.address.orEmpty(),
                    firmware = firmwareVersion.value?.leftString,
                    transport = transportName,
                    scope = scope,
                    startedAt = started,
                    entries = entries.toList(),
                    advEntries = advEntries.toList(),
                    pushes = pushes.toList(),
                )
                val file = writeProbeReport(getApplication(), report, started)
                _probe.update {
                    it.copy(
                        running = false,
                        reportPath = file?.displayPath,
                        reportText = report,
                    )
                }
                updateProbeDiff(previousProbeReport, file?.name ?: "this run", report)
                previousProbeReport = (file?.name ?: "this run") to report
                refreshSavedProbeReports()
            }
        }
    }

    fun stopFirmwareProbe() {
        probeJob?.cancel()
    }

    /**
     * Compares two saved reports; the result appears on the probe page.
     *
     * Comparing the run before a setting was changed with the run after it is how an ADV
     * attribute type gets named: whatever moved belongs to that setting.
     */
    fun compareProbeReports(beforePath: String, afterPath: String) {
        val context = getApplication<Application>()
        val beforeText = readProbeReport(context, beforePath)
        val afterText = readProbeReport(context, afterPath)
        if (beforeText == null || afterText == null) {
            _probeDiff.value = null
            return
        }
        val before = parseProbeReport(beforeText)
        val after = parseProbeReport(afterText)
        _probeDiff.value = if (before != null && after != null) {
            diffProbeReports(
                before,
                after,
                probeReportName(beforePath),
                probeReportName(afterPath),
            )
        } else {
            null
        }
    }

    /** Reloads the report list shown by the compare pickers. */
    fun refreshSavedProbeReports() {
        _savedProbeReports.value = listProbeReports(getApplication())
    }

    private fun updateProbeDiff(
        before: Pair<String, String>?,
        afterName: String,
        afterText: String,
    ) {
        if (before == null) {
            _probeDiff.value = null
            return
        }
        val beforeSnapshot = parseProbeReport(before.second)
        val afterSnapshot = parseProbeReport(afterText)
        _probeDiff.value = if (beforeSnapshot != null && afterSnapshot != null) {
            diffProbeReports(beforeSnapshot, afterSnapshot, before.first, afterName)
        } else {
            null
        }
    }

    /** Re-reads the touch map when the headset has not reported it yet. */
    fun reloadTouchSettings() = launch { session.requestKeyFunctions() }

    // --- AutoEQ (its state is declared near the top, before init) ---


    /**
     * Fits [profile] onto the equaliser the connected headset reports and writes it.
     *
     * Parametric equalisers get the curve sampled at each reported band (hundredths of a
     * decibel); models without one get the ten-band SDK graphic equaliser. Both are clamped
     * to what the device accepts, with the whole curve shifted down rather than clipped so
     * its shape survives.
     */
    fun applyAutoEq(profile: AutoEqProfile) {
        launch {
            appProfiles.onEqualizerChangedByUser()
            val status = applyAutoEqToHeadset(profile, byUser = true)
            _autoEqStatus.value = status
            // A profile the user chose is remembered for this headset and reapplied the next
            // time it connects; any manual EQ edit clears it again.
            if (status is AutoEqStatus.Applied) saveAutoEqProfile(profile.name)
        }
    }

    /** Stops reapplying the saved profile after a reconnect. */
    fun clearSavedAutoEq() {
        autoEqDeviceKeys().forEach { AutoEqStore.clear(getApplication(), it) }
        _savedAutoEqProfile.value = null
        appProfiles.onEqualizerChangedByUser()
    }

    private fun saveAutoEqProfile(profileName: String) {
        val key = autoEqDeviceKeys().firstOrNull() ?: return
        AutoEqStore.setProfile(getApplication(), key, profileName)
        _savedAutoEqProfile.value = profileName
    }

    /**
     * Addresses this headset is known by: the control endpoint used for storage and the
     * address the GATT session actually opened on. They differ when the session had to fall
     * back to the companion advertised next to the scanned identity.
     */
    private fun autoEqDeviceKeys(): List<String> = listOfNotNull(
        automationTarget?.first,
        (connectionState.value as? ConnectionState.Connected)?.address,
    ).distinct()

    /**
     * Writes [profile] onto whatever equaliser the headset reports, without touching the
     * saved choice. Returns the outcome for the status row.
     */
    private suspend fun applyAutoEqToHeadset(profile: AutoEqProfile, byUser: Boolean): AutoEqStatus {
        val limitDb = autoEqLimitDbFor(eqDeviceName)
        // The user's own bands, without the corrections that may be on top of them.
        val parametric = (equalizerDirector.chosen() as? HeadsetEq.Parametric)?.curves.orEmpty()
        if (parametric.isNotEmpty()) {
            val updated = parametric.map { target ->
                val frequencies = target.bands.map { it.frequencyHz }
                val gains = AutoEq.bandGainsCentiDb(
                    profile,
                    frequencies,
                    limitCentiDb = limitDb * 100,
                )
                target.copy(
                    index = EqPreset.CUSTOM_INDEX,
                    bands = target.bands.mapIndexed { index, band ->
                        band.copy(gainCentiDb = gains.getOrElse(index) { band.gainCentiDb })
                    },
                )
            }
            equalizerDirector.choose(HeadsetEq.Parametric(updated), byUser)
            return AutoEqStatus.Applied(
                profileName = profile.name,
                bandCount = parametric.first().bands.size,
                classic = false,
            )
        }

        // A JieLi headset without a reported SDK curve still takes the write — the vendor
        // app sends it without a read too — so the graphic path does not require a report.
        val classic = session.classicEq.value
        if (classic != null || session.transport.value == Transport.JIELI) {
            val gains = AutoEq.bandGains(profile, limitDb = limitDb)
            val curve = ClassicEqualizer(ClassicEqualizer.MODE_CUSTOM, gains)
            equalizerDirector.choose(HeadsetEq.Graphic(curve), byUser)
            return AutoEqStatus.Applied(
                profileName = profile.name,
                bandCount = gains.size,
                classic = true,
            )
        }

        return AutoEqStatus.Unavailable(profile.name)
    }

    /** Name of the profile saved for the headset connected at [address], if any. */
    private fun savedAutoEqProfileName(address: String): String? =
        (listOf(address) + autoEqDeviceKeys()).distinct()
            .firstNotNullOfOrNull { AutoEqStore.profileName(getApplication(), it) }

    /** Reapplies the profile saved for the connected headset, if there is one. */
    private suspend fun reapplySavedAutoEq() {
        val address = (connectionState.value as? ConnectionState.Connected)?.address ?: return
        val savedName = savedAutoEqProfileName(address)
        val profile = autoEqProfiles.firstOrNull { it.name == savedName } ?: return
        attempt { _autoEqStatus.value = applyAutoEqToHeadset(profile, byUser = false) }
    }

    fun clearError() {
        _error.value = null
    }

    // --- internals ---

    private fun hexOf(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    /**
     * Human-readable content of a device-initiated status frame, or null if unknown.
     *
     * On H3-class firmware the button map arrives in the `GET_ADV_INFO` reply on opcode `C1`,
     * in the same ADV-info attribute format older firmware uses. Anything outside that opcode
     * is left undecoded rather than guessed at.
     */
    private fun describeReport(packet: RcspPacket): String? {
        if (packet.opCode != RcspFrame.OPCODE_STATUS) return null
        val adv = JieLiAdvInfo.parse(packet.payload)
        val parts = buildList {
            adv.battery?.let { battery ->
                if (battery.isAggregate || !battery.hasCase) {
                    add("battery ${battery.leftPercent}%")
                } else {
                    add(
                        "battery L${battery.leftPercent}% R${battery.rightPercent}% " +
                            "case ${battery.casePercent}%",
                    )
                }
            }
            if (adv.battery == null) {
                H3Commands.batteryPercent(packet.payload)?.let { add("battery $it%") }
            }
            adv.noise?.let { noise ->
                val mode = noise.noiseModeFor(reportedName.value)?.name ?: "mode ${noise.mode}"
                add("noise $mode at ${noise.levelPercent}%")
            }
            adv.touchSettings?.let { touch ->
                if (touch.actions.isNotEmpty()) {
                    val map = touch.actions.entries.sortedBy { it.key }
                        .joinToString { (key, function) -> "0x%04X→%d".format(key, function) }
                    add("button map $map")
                }
            }
            adv.attributes[JieLiAdvInfo.TYPE_DEVICE_NAME]?.let { value ->
                val name = value.toString(Charsets.UTF_8).trim { it == '\u0000' || it == ' ' }
                if (name.isNotEmpty()) add("name \"$name\"")
            }
            // Attributes this app does not decode yet are printed raw: they are the only
            // lead the probe can give on a feature the stock control panel never exposes.
            val decodedTypes = setOf(
                JieLiAdvInfo.TYPE_BATTERY,
                JieLiAdvInfo.TYPE_DEVICE_NAME,
                JieLiAdvInfo.TYPE_NOISE_MODE,
                JieLiAdvInfo.TYPE_TOUCH_SETTINGS,
            )
            adv.attributes
                .filterKeys { it !in decodedTypes }
                .toSortedMap()
                .forEach { (type, value) -> add("attr $type=${hexOf(value)}") }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString("; ")
    }

    /**
     * Runs a user action and keeps the "Applying…" state steady for its duration.
     *
     * Actions overlap: a slider commit, the re-read that follows it and the next tap can all
     * be in flight together. Toggling a plain boolean for each one made the top bar blink
     * between the device name and "Applying…" several times a second, which read as the whole
     * screen flickering. [busyOps] counts the actions instead, and [busySettleJob] keeps the
     * state visible for a short tail so consecutive actions join into one uninterrupted
     * "Applying…" rather than a strobe.
     */
    private fun launch(block: suspend () -> Unit) {
        launchAction(block)
    }

    /** Same as [launch], for the one action that has to be cancellable. */
    private fun launchAction(block: suspend () -> Unit): Job =
        viewModelScope.launch {
            busyOps++
            busySettleJob?.cancel()
            busySettleJob = null
            _busy.value = true
            _error.value = null
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = friendlyMessage(e)
            } finally {
                busyOps--
                if (busyOps <= 0) {
                    busyOps = 0
                    busySettleJob = viewModelScope.launch {
                        delay(BUSY_SETTLE_MILLIS)
                        if (busyOps == 0) _busy.value = false
                    }
                }
            }
        }

    private fun startScan() {
        // Scanning is an explicit user action; do not open the remembered session underneath it.
        autoConnectJob?.cancel()
        autoConnectJob = null
        _error.value = null
        _devices.value = scanner.bondedQcyDevices()
        scanJob = viewModelScope.launch {
            _scanning.value = true
            try {
                scanner.scan().collect { device ->
                    _devices.update { current ->
                        val existing = current.firstOrNull { it.address == device.address }
                        // A later advertisement can arrive without a name or without its
                        // service list; keep whatever the earlier result already knew so the
                        // headset never regresses to "QCY headset".
                        val merged = device.copy(
                            name = device.name?.takeIf { it.isNotBlank() } ?: existing?.name,
                            serviceUuids = device.serviceUuids.ifEmpty { existing?.serviceUuids.orEmpty() },
                            manufacturerData = device.manufacturerData
                                .ifEmpty { existing?.manufacturerData.orEmpty() },
                            isBonded = device.isBonded || existing?.isBonded == true,
                        )
                        (current.filterNot { it.address == device.address } + merged)
                            .sortedWith(
                                compareByDescending<DiscoveredDevice> { it.isBonded }
                                    .thenByDescending { it.rssi },
                            )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = "Scanning failed. Turn Bluetooth off and on, then try again."
            } finally {
                _scanning.value = false
            }
        }
    }

    private fun friendlyMessage(e: Exception): String = when (e) {
        is UnsupportedHeadsetException ->
            "This headset does not expose QCY controls over Bluetooth LE."

        else -> {
            val message = e.message.orEmpty()
            when {
                e is java.util.concurrent.TimeoutException ->
                    "The headset did not answer. Move it closer and try again."

                message.contains("characteristic", ignoreCase = true) ->
                    "This headset does not support that setting."

                message.contains("GATT error 147") ->
                    "This Bluetooth identity does not accept controls. " +
                        "Turn the headphones off and on, then scan again."

                message.contains("GATT error 133") ->
                    "The connection was interrupted. Move closer and try again."

                message.contains("GATT error 19") ->
                    "The headset ended the connection. It may have been switched off " +
                        "or connected to another device."

                message.contains("GATT", ignoreCase = true) ->
                    "The headset refused the request. Try reconnecting it."

                else -> message.ifBlank { "Something went wrong." }
            }
        }
    }

    override fun onCleared() {
        scanJob?.cancel()
        probeJob?.cancel()
        runCatching { getApplication<Application>().unregisterReceiver(aclReceiver) }
        appProfiles.stop()
        automation.detach()
        session.close()
        // The session lives in this view model; once it is gone the keep-alive would only be
        // a stale notification, so tear it down with the session.
        ConnectionKeepAliveService.stop(getApplication())
        super.onCleared()
    }
}