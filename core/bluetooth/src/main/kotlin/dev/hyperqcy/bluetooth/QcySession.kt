package dev.hyperqcy.bluetooth

import android.content.Context
import android.os.SystemClock
import android.util.Log
import dev.hyperqcy.protocol.AdvState
import dev.hyperqcy.protocol.AiAncPreview
import dev.hyperqcy.protocol.AiAncState
import dev.hyperqcy.protocol.Alarm
import dev.hyperqcy.protocol.AncScene
import dev.hyperqcy.protocol.AncSetting
import dev.hyperqcy.protocol.AutoPowerOff
import dev.hyperqcy.protocol.Balance
import dev.hyperqcy.protocol.DisconnectPowerOff
import dev.hyperqcy.protocol.BatteryStatus
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.Compactness
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.FirmwareVersion
import dev.hyperqcy.protocol.GameConfig
import dev.hyperqcy.protocol.H3Commands
import dev.hyperqcy.protocol.HearHealth
import dev.hyperqcy.protocol.JieLiAdvInfo
import dev.hyperqcy.protocol.JieLiCommands
import dev.hyperqcy.protocol.JieLiEq
import dev.hyperqcy.protocol.KeyFunctionV1
import dev.hyperqcy.protocol.LedEffect
import dev.hyperqcy.protocol.MusicAction
import dev.hyperqcy.protocol.MusicState
import dev.hyperqcy.protocol.NoiseCommands
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.PairName
import dev.hyperqcy.protocol.PairedPhone
import dev.hyperqcy.protocol.PhoneActionStatus
import dev.hyperqcy.protocol.PromptLanguage
import dev.hyperqcy.protocol.PromptVolume
import dev.hyperqcy.protocol.QcyCommand
import dev.hyperqcy.protocol.QcyCommandId
import dev.hyperqcy.protocol.QcyFrame
import dev.hyperqcy.protocol.QcyFamily
import dev.hyperqcy.protocol.QcyUuids
import dev.hyperqcy.protocol.RcspFrame
import dev.hyperqcy.protocol.RcspPacket
import dev.hyperqcy.protocol.SettingsCommands
import dev.hyperqcy.protocol.SingleValuePicker
import dev.hyperqcy.protocol.SyncTime
import dev.hyperqcy.protocol.ToggleCommand
import dev.hyperqcy.protocol.TouchAction
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.protocol.TouchTest
import dev.hyperqcy.protocol.Volume
import dev.hyperqcy.protocol.WearDetection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/** Thrown when a connected headset exposes neither the A001 nor the JieLi service. */
class UnsupportedHeadsetException :
    IllegalStateException("This headset does not expose a QCY control service")

/** Thrown when an operation is not available on the connected protocol. */
class UnsupportedOperationForDeviceException(message: String) : IllegalStateException(message)

/**
 * One read-only probe result for the firmware diagnostics screen.
 *
 * [requestHex] and [responseHex] are whole wire frames (the A001 frame, or the re-encoded RCSP
 * frame), so the report can be compared byte-for-byte with a BLE log. [payloadHex] is the
 * state the headset actually returned, without transport framing.
 *
 * An acknowledgement is not an answer: the H3 replies to every custom read with an empty
 * `status, sequence` frame, so [answered] is true only when the response carried data.
 */
data class CommandProbe(
    val command: Int,
    val requestHex: String,
    val responseHex: String?,
    val payloadHex: String?,
    val elapsedMs: Long,
) {
    /** A frame came back, even if it carried no data (an empty ACK). */
    val acknowledged: Boolean get() = responseHex != null

    val answered: Boolean get() = payloadHex != null
}

/** One probe of an ADV attribute type, with the frames exchanged on the wire. */
data class AdvProbe(
    val type: Int,
    val requestHex: String,
    val responseHex: String?,
    /** The attribute value the headset returned, when the reply carried this type. */
    val payloadHex: String?,
    val elapsedMs: Long,
) {
    val acknowledged: Boolean get() = responseHex != null
    val answered: Boolean get() = payloadHex != null
}

/**
 * High-level view of a connected QCY headset: picks the right protocol after service
 * discovery, keeps the reported feature state, and offers the operations the UI exposes.
 *
 * Every feature is a nullable [StateFlow]: `null` means the headset has not reported it
 * (or does not support it), which is what the UI uses to hide unsupported controls.
 */
class QcySession internal constructor(
    private val client: GattLink,
    private val companions: CompanionFinder,
    private val scope: CoroutineScope,
) {
    constructor(context: Context) : this(
        client = QcyGattClient(context),
        companions = BleScanner(context).let { scanner ->
            CompanionFinder { name, excludeAddress -> scanner.findCompanion(name, excludeAddress) }
        },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    val connectionState: StateFlow<ConnectionState> = client.state

    private val _ready = MutableStateFlow(false)

    /**
     * True once the protocol is set up and settings can be written.
     *
     * [connectionState] turns `Connected` earlier, as soon as the GATT link is open, and is not
     * enough to know that a write will reach the headset. This turns true again after every
     * automatic reconnect.
     */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _active = MutableStateFlow(false)

    /**
     * True from the moment a headset is ready until it is disconnected on purpose or the
     * automatic reconnect gives up, so it stays true through a short drop.
     */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _transport = MutableStateFlow<Transport?>(null)
    val transport: StateFlow<Transport?> = _transport.asStateFlow()

    // --- Reported feature state. Null = not reported / not supported. ---

    private val _battery = MutableStateFlow<BatteryStatus?>(null)
    val battery: StateFlow<BatteryStatus?> = _battery.asStateFlow()

    /**
     * Model name the headset itself reports (ADV attribute 1).
     *
     * Scanning only sees the advertisement; a unit that advertises no name is listed as
     * "QCY headset". Once connected, the headset names itself (`QCY H3S`), and that name
     * both drives the UI title and selects the model-specific scene/preset/battery tables.
     */
    private val _reportedName = MutableStateFlow<String?>(null)
    val reportedName: StateFlow<String?> = _reportedName.asStateFlow()

    private val _ancSetting = MutableStateFlow<AncSetting?>(null)
    val ancSetting: StateFlow<AncSetting?> = _ancSetting.asStateFlow()

    private val _noiseMode = MutableStateFlow<NoiseMode?>(null)
    val noiseMode: StateFlow<NoiseMode?> = _noiseMode.asStateFlow()

    private val _equalizer = MutableStateFlow<EqSettings?>(null)
    val equalizer: StateFlow<EqSettings?> = _equalizer.asStateFlow()

    private val _equalizerLeft = MutableStateFlow<EqSettings?>(null)
    val equalizerLeft: StateFlow<EqSettings?> = _equalizerLeft.asStateFlow()

    private val _equalizerRight = MutableStateFlow<EqSettings?>(null)
    val equalizerRight: StateFlow<EqSettings?> = _equalizerRight.asStateFlow()

    /**
     * The SDK graphic equaliser (ten fixed bands plus a preset index), reported by models
     * whose control panel has no parametric EQ — the T13 ANC among them. Null until the
     * headset answers the opcode-7 read.
     */
    private val _classicEq = MutableStateFlow<ClassicEqualizer?>(null)
    val classicEq: StateFlow<ClassicEqualizer?> = _classicEq.asStateFlow()

    private val _touchSettings = MutableStateFlow<TouchSettings?>(null)
    val touchSettings: StateFlow<TouchSettings?> = _touchSettings.asStateFlow()

    private val _gameMode = MutableStateFlow<Boolean?>(null)
    val gameMode: StateFlow<Boolean?> = _gameMode.asStateFlow()

    private val _gameConfig = MutableStateFlow<GameConfig?>(null)
    val gameConfig: StateFlow<GameConfig?> = _gameConfig.asStateFlow()

    private val _inEarDetection = MutableStateFlow<Boolean?>(null)
    val inEarDetection: StateFlow<Boolean?> = _inEarDetection.asStateFlow()

    private val _wearDetection = MutableStateFlow<WearDetection?>(null)
    val wearDetection: StateFlow<WearDetection?> = _wearDetection.asStateFlow()

    private val _sleepMode = MutableStateFlow<Boolean?>(null)
    val sleepMode: StateFlow<Boolean?> = _sleepMode.asStateFlow()

    /**
     * Touch controls toggle (panel `touchEnable`, command 16) on models whose panel uses
     * it — the H3S panel exposes it instead of sleep mode.
     */
    private val _touchControls = MutableStateFlow<Boolean?>(null)
    val touchControls: StateFlow<Boolean?> = _touchControls.asStateFlow()

    /** Prompt language (panel `promptModel`, command 25): English or Chinese. */
    private val _promptLanguage = MutableStateFlow<PromptLanguage?>(null)
    val promptLanguage: StateFlow<PromptLanguage?> = _promptLanguage.asStateFlow()

    private val _monitor = MutableStateFlow<Boolean?>(null)
    val monitor: StateFlow<Boolean?> = _monitor.asStateFlow()

    private val _ldac = MutableStateFlow<Boolean?>(null)
    val ldac: StateFlow<Boolean?> = _ldac.asStateFlow()

    private val _multipoint = MutableStateFlow<Boolean?>(null)
    val multipoint: StateFlow<Boolean?> = _multipoint.asStateFlow()

    private val _windDetection = MutableStateFlow<Boolean?>(null)
    val windDetection: StateFlow<Boolean?> = _windDetection.asStateFlow()

    private val _promptVolume = MutableStateFlow<PromptVolume?>(null)
    val promptVolume: StateFlow<PromptVolume?> = _promptVolume.asStateFlow()

    private val _autoPowerOff = MutableStateFlow<AutoPowerOff?>(null)
    val autoPowerOff: StateFlow<AutoPowerOff?> = _autoPowerOff.asStateFlow()

    private val _balance = MutableStateFlow<Balance?>(null)
    val balance: StateFlow<Balance?> = _balance.asStateFlow()

    private val _disconnectPowerOff = MutableStateFlow<DisconnectPowerOff?>(null)
    val disconnectPowerOff: StateFlow<DisconnectPowerOff?> = _disconnectPowerOff.asStateFlow()

    private val _pairName = MutableStateFlow<PairName?>(null)
    val pairName: StateFlow<PairName?> = _pairName.asStateFlow()

    private val _volume = MutableStateFlow<Volume?>(null)
    val volume: StateFlow<Volume?> = _volume.asStateFlow()

    private val _ledEffect = MutableStateFlow<LedEffect?>(null)
    val ledEffect: StateFlow<LedEffect?> = _ledEffect.asStateFlow()

    private val _ledSwitch = MutableStateFlow<Boolean?>(null)
    val ledSwitch: StateFlow<Boolean?> = _ledSwitch.asStateFlow()

    private val _musicState = MutableStateFlow<MusicState?>(null)
    val musicState: StateFlow<MusicState?> = _musicState.asStateFlow()

    /** Head-gesture master enable (cmd 80, one byte). */
    private val _headActionEnabled = MutableStateFlow<Boolean?>(null)
    val headActionEnabled: StateFlow<Boolean?> = _headActionEnabled.asStateFlow()

    /** Head-gesture `eventID → funCmd` map (cmd 81, `[eventID][funCmd]` pairs). */
    private val _headActions = MutableStateFlow<TouchSettings?>(null)
    val headActions: StateFlow<TouchSettings?> = _headActions.asStateFlow()

    private val _spaceAudio = MutableStateFlow<Boolean?>(null)
    val spaceAudio: StateFlow<Boolean?> = _spaceAudio.asStateFlow()

    private val _spaceAudioMode = MutableStateFlow<Int?>(null)
    val spaceAudioMode: StateFlow<Int?> = _spaceAudioMode.asStateFlow()

    private val _musicMode = MutableStateFlow<Int?>(null)
    val musicMode: StateFlow<Int?> = _musicMode.asStateFlow()

    private val _envAdaptation = MutableStateFlow<Int?>(null)
    val envAdaptation: StateFlow<Int?> = _envAdaptation.asStateFlow()

    private val _focusMode = MutableStateFlow<Int?>(null)
    val focusMode: StateFlow<Int?> = _focusMode.asStateFlow()

    private val _hearHealth = MutableStateFlow<HearHealth?>(null)
    val hearHealth: StateFlow<HearHealth?> = _hearHealth.asStateFlow()

    private val _inEarSensitivity = MutableStateFlow<Int?>(null)
    val inEarSensitivity: StateFlow<Int?> = _inEarSensitivity.asStateFlow()

    private val _playMode = MutableStateFlow<Int?>(null)
    val playMode: StateFlow<Int?> = _playMode.asStateFlow()

    private val _maxEqCount = MutableStateFlow<Int?>(null)
    val maxEqCount: StateFlow<Int?> = _maxEqCount.asStateFlow()

    private val _compactness = MutableStateFlow<Compactness?>(null)
    val compactness: StateFlow<Compactness?> = _compactness.asStateFlow()

    private val _aiAnc = MutableStateFlow<AiAncState?>(null)
    val aiAnc: StateFlow<AiAncState?> = _aiAnc.asStateFlow()

    /** Cmd 85: the read-only factory config table. */
    private val _aiAncDefaults = MutableStateFlow<List<AiAncState>?>(null)
    val aiAncDefaults: StateFlow<List<AiAncState>?> = _aiAncDefaults.asStateFlow()

    /** Cmd 86: the active config table, the only one written by the UI. */
    private val _aiAncConfigs = MutableStateFlow<List<AiAncState>?>(null)
    val aiAncConfigs: StateFlow<List<AiAncState>?> = _aiAncConfigs.asStateFlow()

    /**
     * Cmd 67 (`CMDID_AI`): the panel-driven on/off + index picker (APK panel type 117).
     * Null until the headset answers, which is the usual case — the item list and even
     * the command id are server-panel data, so most devices never report it.
     */
    private val _aiPick = MutableStateFlow<SingleValuePicker?>(null)
    val aiPick: StateFlow<SingleValuePicker?> = _aiPick.asStateFlow()

    /**
     * Cmd 13 (`TEST_MODE`) reports while the touch-check screen is open: 1 after any
     * touch, 2 when the idle timer expires, otherwise the id of the gesture touched.
     * Null until the first report and cleared on connect.
     */
    private val _touchTestEvent = MutableStateFlow<Int?>(null)
    val touchTestEvent: StateFlow<Int?> = _touchTestEvent.asStateFlow()

    /**
     * Every cmd-13 report as a stream, including repeats of the same gesture.
     *
     * A `StateFlow` above collapses identical values, so tapping the same gesture twice
     * looked like one report in the UI. The touch-check screen collects this flow to
     * restart its idle timer and re-flash the row on each physical touch.
     */
    private val _touchTestReports = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    val touchTestReports: SharedFlow<Int> = _touchTestReports.asSharedFlow()

    /** True between `setTouchTest(true)` and `setTouchTest(false)`. */
    private var touchTestActive = false

    private val _firmwareVersion = MutableStateFlow<FirmwareVersion?>(null)
    val firmwareVersion: StateFlow<FirmwareVersion?> = _firmwareVersion.asStateFlow()

    private val _alarms = MutableStateFlow<List<Alarm>?>(null)
    val alarms: StateFlow<List<Alarm>?> = _alarms.asStateFlow()

    private val _pairedPhones = MutableStateFlow<List<PairedPhone>?>(null)
    val pairedPhones: StateFlow<List<PairedPhone>?> = _pairedPhones.asStateFlow()

    /** Last cmd 79 outcome push, cleared by the UI once it has been surfaced. */
    private val _phoneActionStatus = MutableStateFlow<PhoneActionStatus?>(null)
    val phoneActionStatus: StateFlow<PhoneActionStatus?> = _phoneActionStatus.asStateFlow()

    private val _rawCommands = MutableSharedFlow<QcyCommand>(extraBufferCapacity = 32)
    val rawCommands: SharedFlow<QcyCommand> = _rawCommands.asSharedFlow()

    private val _eqUpdates = MutableSharedFlow<ByteArray>(extraBufferCapacity = 8)
    val eqUpdates: SharedFlow<ByteArray> = _eqUpdates.asSharedFlow()

    @Volatile
    private var jieLi: JieLiLink? = null

    /** Collects [jieLi]'s packets; ends with that link. */
    private var jieLiPacketsJob: Job? = null

    @Volatile
    private var h3 = false

    /** Normalised model key (`qcy h3s app` → `h3s`), used for model-specific tables. */
    @Volatile
    private var deviceKey: String = ""

    /** Over-ear models report one battery, not two cells. */
    @Volatile
    private var overEar = false

    /** Guards the one-time upgrade to the H3-family flow after the headset names itself. */
    @Volatile
    private var adoptingH3 = false

    /**
     * Local writes newer than the value an ACK echoes back.
     *
     * Some firmware acknowledges a single-value write with the value it had before applying
     * it. The optimistic local value is what the UI shows, so the echo is ignored for a
     * short window; the headset's own later report (or a reconnect read) still wins.
     */
    private val recentWrites = ConcurrentHashMap<Int, Long>()

    /** Call before the write, since the ACK can beat its return, and again to restart the window. */
    private fun noteLocalWrite(command: Int, windowMs: Long = SINGLE_VALUE_ECHO_WINDOW_MS) {
        recentWrites[command] = SystemClock.elapsedRealtime() + windowMs
    }

    private fun echoSuppressed(command: Int): Boolean =
        (recentWrites[command] ?: 0L) > SystemClock.elapsedRealtime()

    /** Guards the connection bookkeeping below; callers are the UI, GATT and reconnect threads. */
    private val linkLock = Any()

    /** Lets only one connection attempt touch the client and the protocol state at a time. */
    private val openMutex = Mutex()

    /** Last successful target, used to re-open the link after the headset drops it. */
    private var lastLink: LinkRequest? = null

    @Volatile
    private var linkEstablished = false

    @Volatile
    private var manualClose = false

    /** The connection attempt in progress; cancelling it stops the attempt, not its caller. */
    private var openJob: Job? = null
    private var reconnectJob: Job? = null
    private var batteryPollJob: Job? = null

    private data class LinkRequest(val address: String, val name: String?, val newJieLi: Boolean?, val family: QcyFamily?)

    init {
        scope.launch {
            client.notifications.collect { notification ->
                when (notification.characteristic) {
                    QcyUuids.BATTERY -> BatteryStatus.decode(notification.data)?.let(::publishBattery)
                    QcyUuids.COMMAND_NOTIFY -> handleFrame(notification.data)
                    QcyUuids.EQ -> _eqUpdates.emit(notification.data)
                    QcyUuids.JIELI_NOTIFY -> jieLi?.onNotification(notification.data)
                    else -> Unit
                }
            }
        }
        scope.launch {
            client.state.collect { state ->
                val dropped = state is ConnectionState.Disconnected || state is ConnectionState.Failed
                if (dropped) onLinkDropped()
            }
        }
    }

    private fun onLinkDropped() = synchronized(linkLock) {
        // Re-read the state: this may run late, after the next connection is already up.
        if (client.state.value is ConnectionState.Connected) return@synchronized
        if (!linkEstablished || manualClose) return@synchronized
        linkEstablished = false
        _ready.value = false
        stopBatteryPolling()
        scheduleReconnect()
    }

    /**
     * Headsets often close the link themselves (HCI 19 — idle timeout, put in the case,
     * grabbed by another host, or the Xiaomi HyperConnect service competing for the same
     * earbuds). Re-open it a few times before giving up, so the user does not have to
     * scan and re-select the device after every drop.
     */
    private fun scheduleReconnect() {
        val request = lastLink ?: return
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            repeat(RECONNECT_ATTEMPTS) { attempt ->
                delay(if (attempt == 0) RECONNECT_FIRST_DELAY_MS else RECONNECT_DELAY_MS)
                try {
                    openExclusively(request, automatic = true)
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "reconnect attempt ${attempt + 1} failed", e)
                }
            }
            Log.w(TAG, "giving up reconnecting to ${request.address}")
            synchronized(linkLock) {
                ensureActive()
                reconnectJob = null
                _active.value = false
            }
        }
    }

    /**
     * Connects and initialises the protocol the device actually exposes.
     *
     * Many QCY headsets advertise two BLE identities: the classic/audio name and a
     * companion (`… app`) that owns the control service. The audio endpoint can refuse
     * GATT (the H3 answers status 147), so when the selected address fails or exposes
     * neither QCY service, the companion is located by name and tried instead.
     *
     * A newer call, or [disconnect], ends one that is still running with a
     * [CancellationException].
     *
     * @param name advertised name, used to recognise the device family and its companion
     * @param newJieLi whether the advertisement reports newer JieLi firmware; null when
     *   unknown, in which case the link probes the device
     */
    suspend fun connect(
        address: String,
        name: String? = null,
        newJieLi: Boolean? = null,
        family: QcyFamily? = null,
    ) {
        openExclusively(LinkRequest(address, name, newJieLi, family), automatic = false)
    }

    /**
     * Runs one connection attempt, replacing any attempt that is still going on.
     *
     * @param automatic true for the reconnect loop, which must not take over from the user
     */
    private suspend fun openExclusively(request: LinkRequest, automatic: Boolean) = coroutineScope {
        val job = coroutineContext.job
        synchronized(linkLock) {
            ensureActive()
            if (!automatic) {
                reconnectJob?.cancel()
                reconnectJob = null
                manualClose = false
                _active.value = false
            }
            openJob?.cancel()
            openJob = job
            linkEstablished = false
            _ready.value = false
            stopBatteryPolling()
        }
        openMutex.withLock {
            ensureActive()
            val target = openLink(request)
            synchronized(linkLock) {
                ensureActive()
                // Most setup reads tolerate a failure, so a link that dropped meanwhile gets
                // this far; it must count as a failed attempt rather than as a connection.
                if (client.state.value !is ConnectionState.Connected) {
                    throw IllegalStateException("The connection was lost during setup")
                }
                lastLink = request.copy(address = target)
                linkEstablished = true
                // This attempt may be the reconnect loop's. Its work is done, and a drop from
                // here on has to be able to start a new loop.
                reconnectJob = null
                _ready.value = true
                _active.value = true
                startBatteryPolling()
            }
        }
    }

    /** Opens the link and sets the protocol up; returns the address that worked. */
    private suspend fun openLink(request: LinkRequest): String {
        val name = request.name
        resetState()
        applyIdentity(name)
        var lastError: Exception? = null

        suspend fun open(candidate: String): Boolean = try {
            client.connect(candidate)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
            false
        }

        var target = request.address
        var opened = open(target)

        // The classic endpoint may accept the connection yet expose no QCY service.
        if (!opened || !hasControlService()) {
            val companion = findCompanion(name, target)
            if (companion != null) {
                target = companion
                Log.i(TAG, "retrying on companion endpoint $target")
                opened = open(target)
            }
        }

        if (!opened) throw lastError ?: UnsupportedHeadsetException()
        if (!hasControlService()) {
            client.close()
            throw UnsupportedHeadsetException()
        }

        try {
            initializeTransport(target, request.newJieLi, request.family)
        } catch (e: CancellationException) {
            throw e
        } catch (firstError: Exception) {
            client.close()
            resetState()
            // The retry talks to the same headset, so it needs the same model tables.
            applyIdentity(name)

            // A few devices expose a plausible control service on their audio identity,
            // but the actual control endpoint is the companion. Retry it when protocol
            // setup (notifications or the initial handshake) fails as well as when the
            // first endpoint exposes no usable service.
            target = findCompanion(name, target) ?: throw firstError
            if (!open(target)) throw lastError ?: firstError
            if (!hasControlService()) {
                client.close()
                throw firstError
            }
            try {
                initializeTransport(target, request.newJieLi, request.family)
            } catch (e: CancellationException) {
                throw e
            } catch (retryError: Exception) {
                client.close()
                resetState()
                throw retryError
            }
        }
        return target
    }

    /**
     * Address of the companion endpoint, or null when there is none other than [exclude].
     * A search that fails (Bluetooth off, scan refused) only means there is no fallback; the
     * connection error that led here is the one worth reporting.
     */
    private suspend fun findCompanion(name: String?, exclude: String): String? = try {
        companions.find(name, exclude)?.address?.takeIf { it != exclude }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "companion search failed", e)
        null
    }

    private fun applyIdentity(name: String?) {
        h3 = isH3(name)
        deviceKey = BleScanner.baseKeyOf(name)
        overEar = deviceKey.startsWith("h3")
    }

    private suspend fun initializeTransport(
        address: String,
        newJieLi: Boolean?,
        family: QcyFamily?,
    ) {
        when {
            // Some JL products keep a partial A001 service alongside their real A002
            // control service. The manufacturer-data branch and H3 identity disambiguate it.
            (h3 || family == QcyFamily.JIELI) && hasJieLi() -> connectJieLi(address, newJieLi)
            hasA001() -> connectA001(address)
            hasJieLi() -> connectJieLi(address, newJieLi)
            else -> throw UnsupportedHeadsetException()
        }
    }

    /**
     * The service UUID alone is not enough: some firmwares expose (or keep advertising)
     * the A001 service without its command/battery characteristics, which then fails with
     * "characteristic … not found". Treat the transport as available only when the
     * command, battery, and notify characteristics we actually use are present.
     */
    private fun hasA001(): Boolean =
        client.hasCharacteristic(QcyUuids.SERVICE, QcyUuids.COMMAND_WRITE) &&
            client.hasCharacteristic(QcyUuids.SERVICE, QcyUuids.BATTERY) &&
            client.hasCharacteristic(QcyUuids.SERVICE, QcyUuids.COMMAND_NOTIFY)

    private fun hasJieLi(): Boolean =
        client.hasCharacteristic(QcyUuids.JIELI_SERVICE, QcyUuids.JIELI_WRITE) &&
            client.hasCharacteristic(QcyUuids.JIELI_SERVICE, QcyUuids.JIELI_NOTIFY)

    private fun hasControlService(): Boolean = hasA001() || hasJieLi()

    /**
     * Re-reads the battery level while the link is up.
     *
     * Private-protocol headsets do not reliably push battery changes: the A001 endpoint may go
     * quiet after the initial value and JieLi firmware answers a poll rather than emitting one.
     * A value taken once at connect therefore stayed frozen — including a first read taken while
     * the gauge was still settling, or while the earbuds charged in the case — even though
     * Android's own battery service kept reporting the real level.
     */
    suspend fun refreshBattery() {
        when (_transport.value) {
            Transport.A001 -> runCatching { client.read(QcyUuids.SERVICE, QcyUuids.BATTERY) }
                .onSuccess { data -> BatteryStatus.decode(data)?.let(::publishBattery) }
                .onFailure { Log.w(TAG, "battery refresh failed", it) }

            Transport.JIELI -> runCatching { jieLi?.requestBattery() }
                .onFailure { Log.w(TAG, "battery refresh failed", it) }

            null -> Unit
        }
    }

    private fun startBatteryPolling() {
        if (batteryPollJob?.isActive == true) return
        batteryPollJob = scope.launch {
            while (linkEstablished && !manualClose) {
                delay(BATTERY_POLL_INTERVAL_MS)
                if (!linkEstablished || manualClose) return@launch
                // One failed read must not end the loop; the link may recover.
                runCatching { refreshBattery() }
            }
        }
    }

    private fun stopBatteryPolling() {
        batteryPollJob?.cancel()
        batteryPollJob = null
    }

    suspend fun refresh() {
        when (_transport.value) {
            Transport.A001 -> {
                runCatching { BatteryStatus.decode(client.read(QcyUuids.SERVICE, QcyUuids.BATTERY)) }
                    .onSuccess { it?.let(::publishBattery) }
                runCatching { handleFrame(frameQuery()) }
                refreshA001Controls()
            }

            Transport.JIELI -> jieLi?.refresh()
            null -> Unit
        }
    }

    /** Asks the device to push every supported feature. Unanswered ids leave state null. */
    suspend fun requestAll() {
        when (_transport.value) {
            Transport.A001 -> {
                runCatching { BatteryStatus.decode(client.read(QcyUuids.SERVICE, QcyUuids.BATTERY)) }
                    .onSuccess { it?.let(::publishBattery) }
                runCatching { handleFrame(frameQuery()) }
                QcyCommandId.REFRESH_COMMANDS.forEach { id ->
                    runCatching { send(SettingsCommands.request(id)) }
                }
                refreshA001Controls()
            }

            Transport.JIELI -> jieLi?.refresh()
            null -> Unit
        }
    }

    /**
     * Sends one read-only state request and records the answer.
     *
     * This is the Firmware probe diagnostic: `FE 01 <cmd>` on JieLi, the A001 read request
     * otherwise. Both are exactly the reads the vendor app performs for its settings, and
     * neither carries data — so probing every command id, including the reset ids, cannot
     * change anything on the headset. Nothing is written to the device beyond the request.
     */
    suspend fun probeCommand(command: Int, timeoutMs: Long = PROBE_TIMEOUT_MS): CommandProbe {
        val started = SystemClock.elapsedRealtime()
        return when (_transport.value) {
            Transport.JIELI -> {
                val link = jieLi ?: error("not connected")
                val (request, response) = link.probe(command, timeoutMs)
                // The decoded response has already lost status/sequence; its payload is the
                // QCY body [cmd][len][data] on the CUSTOM opcode. An empty ACK has none.
                val payload = response?.payload?.takeIf { it.isNotEmpty() }
                val data = payload?.let { body ->
                    JieLiCommands.parseResponse(body)?.data?.takeIf { it.isNotEmpty() } ?: body
                }
                CommandProbe(
                    command = command,
                    requestHex = hexOf(request),
                    // An answer can arrive on any RCSP opcode; re-encoding the packet keeps
                    // the sequence and opcode visible in the report.
                    responseHex = response?.let { hexOf(RcspFrame.encode(it)) },
                    payloadHex = data?.let(::hexOf),
                    elapsedMs = SystemClock.elapsedRealtime() - started,
                )
            }

            Transport.A001 -> {
                val request = QcyFrame.encode(SettingsCommands.request(command))
                val response = coroutineScope {
                    // Subscribe before writing: a fast answer must not land between the write
                    // and the notification collector starting.
                    val pending = async(start = CoroutineStart.UNDISPATCHED) {
                        awaitCommandResponse(command, timeoutMs)
                    }
                    delay(PROBE_SUBSCRIBE_DELAY_MS)
                    client.write(QcyUuids.SERVICE, QcyUuids.COMMAND_WRITE, request)
                    pending.await()
                }
                val data = response?.let { raw ->
                    QcyFrame.decode(raw).firstOrNull { it.id == command }?.payload
                        ?.takeIf { it.isNotEmpty() }
                }
                CommandProbe(
                    command = command,
                    requestHex = hexOf(request),
                    responseHex = response?.let(::hexOf),
                    payloadHex = data?.let(::hexOf),
                    elapsedMs = SystemClock.elapsedRealtime() - started,
                )
            }

            null -> error("not connected")
        }
    }

    /**
     * Asks an ADV-era JieLi headset for one ADV attribute type and records the answer.
     *
     * This is the attribute half of the Firmware probe. ADV-era firmware keeps most of its
     * state in these typed attributes, and the stock control panel only exposes the ones its
     * model profile names; sweeping every mask bit shows what the firmware actually carries.
     * A `GET_ADV_INFO` request carries no value, so nothing is written to the headset.
     */
    suspend fun probeAdvAttribute(type: Int, timeoutMs: Long = PROBE_TIMEOUT_MS): AdvProbe {
        if (_transport.value != Transport.JIELI) error("not connected")
        val link = jieLi ?: error("not connected")
        val started = SystemClock.elapsedRealtime()
        val (request, response) = link.probeAdvType(type, timeoutMs)
        val value = response?.let { JieLiAdvInfo.parse(it.payload).attributes[type] }
        return AdvProbe(
            type = type,
            requestHex = hexOf(request),
            responseHex = response?.let { hexOf(RcspFrame.encode(it)) },
            payloadHex = value?.let(::hexOf),
            elapsedMs = SystemClock.elapsedRealtime() - started,
        )
    }

    /** First notification frame whose decoded commands include [command], as sent on the wire. */
    private suspend fun awaitCommandResponse(command: Int, timeoutMs: Long): ByteArray? =
        withTimeoutOrNull(timeoutMs) {
            client.notifications
                .filter { it.characteristic == QcyUuids.COMMAND_NOTIFY }
                .mapNotNull { notification ->
                    notification.data.takeIf { data ->
                        QcyFrame.decode(data).any { it.id == command }
                    }
                }
                .first()
        }

    private fun hexOf(bytes: ByteArray): String = bytes.joinToString(" ") { byte ->
        "%02X".format(byte.toInt() and 0xFF)
    }

    /**
     * Raw JieLi RCSP packets, for the read-only probe's report.
     *
     * Null on A001 and before a JieLi session exists. The probe listens to this to record
     * device-initiated reports (status `C1`, ADV info, `GET_SYS_INFO`), which on H3-class
     * firmware are where most state — battery, button map — actually arrives.
     */
    val jieLiPackets: SharedFlow<RcspPacket>?
        get() = jieLi?.packets

    /**
     * Re-sends the read-only state handshake so the headset reports its current state again.
     *
     * Used by the firmware probe, which otherwise sees no device-initiated frames: on
     * H3-class firmware that is where battery, noise state and the button map arrive.
     */
    suspend fun provokeReports() {
        if (_transport.value == Transport.JIELI) jieLi?.provokeReports()
    }

    // --- Noise / ANC ---

    suspend fun setNoiseMode(mode: NoiseMode) {
        when (_transport.value) {
            Transport.A001 -> send(NoiseCommands.setMode(mode))
            Transport.JIELI -> {
                // Every JieLi generation takes the same command-23 triple for a mode change
                // (vendor `JLDeviceImpl.setANCSenseMode` is unconditional), so the verified
                // scene values apply to ADV-era models such as the T13 ANC too. An ANC mode
                // that is already active keeps its reported scene instead of being reset.
                val current = _ancSetting.value
                val scene = current?.let {
                    if (!h3 && it.mode == mode && mode == NoiseMode.ANC) {
                        AncScene.fromSubScene(deviceKey, it.subScene)
                    } else {
                        null
                    }
                }
                setAnc(
                    scene?.let { NoiseCommands.forScene(it, deviceKey) } ?: jieliSetting(mode),
                )
            }
            null -> Unit
        }
        if (_transport.value == Transport.A001) {
            val current = _ancSetting.value
            _noiseMode.value = mode
            if (current != null) _ancSetting.value = current.copy(mode = mode)
        }
    }

    /**
     * Mode-change triples for `[23, 3, mode, subScene, noiseValue]`, verified against an H3
     * unit (`17 03 01 01 02` for ANC, `17 03 02 00 00` for off, `17 03 03 01 04` for
     * transparency). The vendor app writes the same values on every JieLi generation.
     */
    private fun jieliSetting(mode: NoiseMode): AncSetting = when (mode) {
        NoiseMode.ANC -> AncSetting(mode, subScene = 1, level = 2)
        NoiseMode.TRANSPARENCY -> AncSetting(mode, subScene = 1, level = 4)
        NoiseMode.OFF -> AncSetting(mode, subScene = 0, level = 0)
    }

    /** Applies one of the model's [AncScene] presets, numbering it for this headset. */
    suspend fun setAncScene(scene: AncScene) {
        setAnc(NoiseCommands.forScene(scene, deviceKey))
    }

    suspend fun setAnc(setting: AncSetting) {
        when (_transport.value) {
            Transport.A001 -> send(NoiseCommands.setAnc(setting))
            Transport.JIELI -> {
                jieLi?.setAnc(setting)
                // Some JieLi firmware does not echo the new state; reflect it locally so
                // the control is not stuck on the previous mode.
                applySetting(setting)
            }
            null -> Unit
        }
        if (_transport.value == Transport.A001) applySetting(setting)
    }

    /**
     * Applies an ANC strength percentage. On JieLi this is the ADV-info level path on older
     * firmware and a command-23 triple on newer; see `JieLiLink.setAncLevel`.
     */
    suspend fun setAncLevel(level: Int) {
        val clamped = level.coerceIn(0, ancLevelMax)
        when (_transport.value) {
            Transport.A001 -> {
                val base = _ancSetting.value
                    ?: AncSetting(_noiseMode.value ?: NoiseMode.ANC, subScene = 0, level = clamped)
                val setting = base.copy(level = clamped)
                send(NoiseCommands.setAnc(setting))
                applySetting(setting)
            }
            Transport.JIELI -> {
                jieLi?.setAncLevel(clamped, _ancSetting.value)
                // Optimistic local echo so the slider does not snap back while the headset
                // reports its own (possibly rounded) value.
                _ancSetting.value?.let { applySetting(it.copy(level = clamped)) }
            }
            null -> Unit
        }
    }

    /** H3S scenes take a 0..2 level; every other model keeps the 0..100 percentage. */
    private val ancLevelMax: Int
        get() = if (deviceKey.startsWith("h3s")) 2 else 100

    // --- Equaliser ---

    suspend fun setEqualizer(setting: EqSettings) {
        when (_transport.value) {
            Transport.A001 -> send(QcyCommand(setting.command, setting.payload()))
            Transport.JIELI -> jieLi?.setEqualizer(setting)
            null -> Unit
        }
        when (setting.command) {
            QcyCommandId.MULTIEQ_LEFT -> _equalizerLeft.value = setting
            QcyCommandId.MULTIEQ_RIGHT -> _equalizerRight.value = setting
            else -> _equalizer.value = setting
        }
    }

    /** Sends an equaliser payload verbatim on [QcyUuids.EQ]; A001 only. */
    suspend fun writeEq(payload: ByteArray) {
        if (_transport.value != Transport.A001) {
            throw UnsupportedOperationForDeviceException("Equaliser is not available on this headset")
        }
        client.write(QcyUuids.SERVICE, QcyUuids.EQ, payload)
    }

    /**
     * Selects one of the SDK equaliser's presets, the way the vendor UI does: the preset index
     * with every band filled with [ClassicEqualizer.PRESET_GAIN_FILL].
     */
    suspend fun setClassicEqPreset(index: Int) {
        val current = _classicEq.value
        val custom = (index and 0xFF) == ClassicEqualizer.MODE_CUSTOM
        // Mode -1 means "user curve": without a known curve, write a flat one rather than the
        // preset filler, which the headset would store as a literal +127 dB boost.
        val eq = when {
            !custom -> (current ?: ClassicEqualizer.flat()).presetSelection(index)
            current == null || current.isPresetFill -> ClassicEqualizer.flat()
            else -> current.withMode(ClassicEqualizer.MODE_CUSTOM)
        }
        writeClassicEq(eq)
    }

    /**
     * Sets one band outright, clamped to the vendor slider range. The curve becomes a user
     * curve, which is what the headset expects after any manual band change.
     *
     * [baseGains] lets the caller supply the curve the band edit should start from — the
     * vendor panel's preset curve while a preset is selected, since the headset reports
     * only filler gains then. Without it a preset-only report falls back to a flat curve.
     */
    suspend fun setClassicEqBand(index: Int, gainDb: Int, baseGains: List<Int>? = null) {
        val base = baseGains?.takeIf { it.size == ClassicEqualizer.BAND_COUNT }
            ?: _classicEq.value?.takeUnless { it.isPresetFill }?.gains
            ?: ClassicEqualizer.flat().gains
        val curve = ClassicEqualizer(
            ClassicEqualizer.MODE_CUSTOM,
            base.map { it.coerceIn(-ClassicEqualizer.GAIN_LIMIT_DB, ClassicEqualizer.GAIN_LIMIT_DB) },
        )
        writeClassicEq(curve.withBandGain(index, gainDb))
    }

    /** Re-reads the SDK equaliser (opcode 7). JieLi only. */
    suspend fun requestClassicEq() {
        if (_transport.value == Transport.JIELI) jieLi?.requestClassicEq()
    }

    /**
     * Writes a whole user curve at once, the way AutoEQ applies a profile.
     *
     * The curve becomes the SDK's custom mode; gains are clamped to the vendor slider range.
     */
    suspend fun setClassicEqCurve(gainsDb: List<Int>) {
        if (gainsDb.size != ClassicEqualizer.BAND_COUNT) {
            throw IllegalArgumentException(
                "expected ${ClassicEqualizer.BAND_COUNT} bands, got ${gainsDb.size}",
            )
        }
        val gains = gainsDb.map { it.coerceIn(-ClassicEqualizer.GAIN_LIMIT_DB, ClassicEqualizer.GAIN_LIMIT_DB) }
        writeClassicEq(ClassicEqualizer(ClassicEqualizer.MODE_CUSTOM, gains))
    }

    /** Writes the flat user curve, which is what the vendor "reset" button does. */
    suspend fun resetClassicEq() {
        writeClassicEq(ClassicEqualizer.flat())
    }

    private suspend fun writeClassicEq(eq: ClassicEqualizer) {
        if (_transport.value != Transport.JIELI) {
            throw UnsupportedOperationForDeviceException("This headset has no graphic equaliser")
        }
        jieLi?.setClassicEq(eq)
        _classicEq.value = eq
    }

    // --- Touch / buttons ---

    /**
     * Asks the headset for its button/touch map again.
     *
     * Used by the Touch page when the map is still unknown: the first answer can be lost
     * during connection setup, and a re-read avoids a whole reconnect.
     */
    suspend fun requestKeyFunctions() {
        when (_transport.value) {
            Transport.A001 -> refreshA001Controls()
            Transport.JIELI -> jieLi?.requestKeyFunctions()
            null -> Unit
        }
    }

    suspend fun setTouchAction(gestureId: Int, action: TouchAction) {
        // An unknown map is not a reason to refuse the write: the first button-map answer is
        // regularly lost during connection setup, and both transports can write one gesture
        // from a sparse map. Start from an empty map and let the headset's re-read confirm.
        val current = _touchSettings.value ?: TouchSettings(emptyMap())
        val updated = current.withAction(gestureId, action)
        when (_transport.value) {
            Transport.A001 -> writeTouchAction(gestureId, action)
            Transport.JIELI -> {
                jieLi?.setTouchAction(updated, gestureId, action.wireId)
                // The vendor app re-reads the whole map after every write, because some
                // firmware answers the write with a rewritten map rather than an echo.
                jieLi?.requestKeyFunctions()
            }
            null -> Unit
        }
        _touchSettings.value = updated
    }

    /**
     * A001 write, mirroring `QCYConnectManager.setKeyFunction`: the unframed pair
     * characteristic when the firmware exposes it, otherwise the legacy per-key
     * characteristic (`00000001..0000000A`) that carries a single function byte.
     */
    private suspend fun writeTouchAction(gestureId: Int, action: TouchAction) {
        if (client.hasCharacteristic(QcyUuids.SERVICE, QcyUuids.BUTTON)) {
            client.write(
                QcyUuids.SERVICE,
                QcyUuids.BUTTON,
                TouchSettings(mapOf(gestureId to action.wireId)).encode(),
            )
            return
        }
        val characteristic = KeyFunctionV1.characteristic(gestureId)
            ?: throw UnsupportedOperationForDeviceException("Touch controls are not available on this headset")
        if (!client.hasCharacteristic(QcyUuids.SERVICE, characteristic)) {
            throw UnsupportedOperationForDeviceException("Touch controls are not available on this headset")
        }
        client.write(QcyUuids.SERVICE, characteristic, KeyFunctionV1.encode(action.wireId))
    }

    suspend fun setTouchSettings(settings: TouchSettings) {
        when (_transport.value) {
            Transport.A001 -> writeTouchSettings(settings)
            Transport.JIELI -> jieLi?.setTouchAction(settings, -1, -1)
            null -> Unit
        }
        _touchSettings.value = settings
    }

    /** Bulk A001 write: one pair batch on `0000000D`, else one byte per v1 characteristic. */
    private suspend fun writeTouchSettings(settings: TouchSettings) {
        if (client.hasCharacteristic(QcyUuids.SERVICE, QcyUuids.BUTTON)) {
            client.write(QcyUuids.SERVICE, QcyUuids.BUTTON, settings.encode())
            return
        }
        var written = 0
        for ((gestureId, action) in KeyFunctionV1.writablePairs(settings)) {
            val characteristic = KeyFunctionV1.characteristic(gestureId) ?: continue
            if (!client.hasCharacteristic(QcyUuids.SERVICE, characteristic)) continue
            client.write(QcyUuids.SERVICE, characteristic, KeyFunctionV1.encode(action))
            written++
        }
        if (written == 0) {
            throw UnsupportedOperationForDeviceException("Touch controls are not available on this headset")
        }
    }

    /**
     * Flips the head-gesture master switch (cmd 80). Mirrors
     * `HeadActionConfigActivity`'s `setSingleValue(mac, 80, enabled ? 1 : 0)`, which
     * then re-requests both 80 and 81 — see [requestHeadActions].
     */
    suspend fun setHeadActionEnabled(enabled: Boolean) {
        sendSettings(SettingsCommands.headActionEnable(enabled))
        _headActionEnabled.value = enabled
        requestHeadActions()
    }

    /**
     * Assigns one head gesture (cmd 81). The APK writes a single `[eventId, funCmd]`
     * pair (`HeadActionFuncListPopup`), updates its map optimistically, then re-pulls
     * cmd 81 so the device's own map is authoritative.
     */
    suspend fun setHeadAction(eventId: Int, funCmd: Int) {
        sendSettings(SettingsCommands.headAction(eventId, funCmd))
        val current = _headActions.value?.actions.orEmpty()
        _headActions.value = TouchSettings(current + (eventId to funCmd))
        requestHeadActions()
    }

    /** `requestConfigInfo()` in the APK: cmd 80 and cmd 81 together. */
    private suspend fun requestHeadActions() {
        runCatching { send(SettingsCommands.request(QcyCommandId.HEAD_ACTION)) }
        runCatching { send(SettingsCommands.request(QcyCommandId.SENSOR_CONFIG)) }
    }

    // --- Simple toggles ---

    suspend fun setGameMode(enabled: Boolean) {
        when (_transport.value) {
            Transport.A001 -> send(SettingsCommands.gameMode(enabled))
            Transport.JIELI -> jieLi?.setGameMode(enabled)
            null -> throw IllegalStateException("not connected")
        }
        _gameMode.value = enabled
    }

    /**
     * Game-mode config blob ([QcyCommandId.GAME_CONFIG]): both bytes are written
     * together, so a change to either flag resends the pair the way the APK does.
     */
    suspend fun setGameConfig(enabled: Boolean, tipEnabled: Boolean) {
        val next = GameConfig(enabled, tipEnabled)
        sendSettings(next.toCommand())
        _gameConfig.value = next
    }

    suspend fun setInEarDetection(enabled: Boolean) = setToggle(
        SettingsCommands.inEarDetection(enabled), _inEarDetection, enabled,
    )

    suspend fun setSleepMode(enabled: Boolean) {
        val link = jieLi
        if (_transport.value == Transport.JIELI && link != null && !link.usesNewFirmware) {
            // Old JieLi firmware takes the toggle through ADV attribute 10 (2 on, 1 off).
            link.setAdvSleepMode(enabled)
        } else {
            sendSettings(SettingsCommands.sleepMode(enabled))
        }
        _sleepMode.value = enabled
    }

    suspend fun setTouchControls(enabled: Boolean) {
        val link = jieLi
        if (_transport.value == Transport.JIELI && link != null && !link.usesNewFirmware) {
            link.setAdvSleepMode(enabled)
        } else {
            sendSettings(SettingsCommands.sleepMode(enabled))
        }
        _touchControls.value = enabled
    }

    suspend fun setPromptLanguage(language: PromptLanguage) {
        sendSettings(language.toCommand())
        _promptLanguage.value = language
    }

    suspend fun setMonitor(enabled: Boolean) = setToggle(
        SettingsCommands.monitor(enabled), _monitor, enabled,
    )

    suspend fun setLdac(enabled: Boolean) = setToggle(
        SettingsCommands.ldac(enabled), _ldac, enabled,
    )

    suspend fun setMultipoint(enabled: Boolean) = setToggle(
        SettingsCommands.multipoint(enabled), _multipoint, enabled,
    )

    suspend fun setWindDetection(enabled: Boolean) = setToggle(
        SettingsCommands.windDetection(enabled), _windDetection, enabled,
    )

    suspend fun setLedSwitch(enabled: Boolean) = setToggle(
        SettingsCommands.ledSwitch(enabled), _ledSwitch, enabled,
    )

    suspend fun setSpaceAudio(enabled: Boolean) = setToggle(
        SettingsCommands.spaceAudio(enabled), _spaceAudio, enabled,
    )

    private suspend fun setToggle(command: QcyCommand, flow: MutableStateFlow<Boolean?>, enabled: Boolean) {
        sendSettings(command)
        flow.value = enabled
    }

    // --- Multi-byte settings ---

    suspend fun setWearDetection(setting: WearDetection) {
        sendSettings(SettingsCommands.wearDetection(setting))
        _wearDetection.value = setting
    }

    suspend fun setPromptVolume(current: Int) {
        val known = _promptVolume.value
        val next = PromptVolume(current, known?.max ?: 100)
        // The H3S panel writes a u16 LE value (`0600` = 6); the one-byte form the older
        // firmware accepted is ignored there.
        val command = if (deviceKey.startsWith("h3s")) {
            QcyCommand(QcyCommandId.TONE_VOLUME, byteArrayOf(current.toByte(), 0))
        } else {
            SettingsCommands.promptVolume(current)
        }
        sendSettings(command)
        _promptVolume.value = next
    }

    suspend fun setAutoPowerOff(minutes: Int) {
        val known = _autoPowerOff.value
        val next = AutoPowerOff(minutes, known?.currentMinutes ?: 0)
        sendSettings(SettingsCommands.autoPowerOff(minutes))
        _autoPowerOff.value = next
    }

    suspend fun setBalance(value: Int) {
        val clamped = value.coerceIn(0, 100)
        sendSettings(SettingsCommands.balance(clamped))
        // Newer firmware keeps balance in ADV info and may ignore command 22; write both the
        // way the mode setter does, so the change lands on either layout.
        if (_transport.value == Transport.JIELI && jieLi?.usesNewFirmware == true) {
            jieLi?.setAdvBalance(clamped)
        }
        _balance.value = Balance(clamped)
    }

    /** Power-off delay after a disconnect (command 31). */
    suspend fun setDisconnectPowerOff(minutes: Int) {
        val next = DisconnectPowerOff(minutes)
        sendSettings(SettingsCommands.disconnectPowerOff(next.minutes))
        _disconnectPowerOff.value = next
    }

    suspend fun setPairName(name: String) {
        sendSettings(SettingsCommands.pairName(name))
        _pairName.value = PairName(name)
    }

    suspend fun setVolume(left: Int, right: Int) {
        val known = _volume.value
        sendSettings(SettingsCommands.volume(left, right))
        _volume.value = Volume(left, right, known?.max ?: 0)
    }

    suspend fun setLedEffect(effect: LedEffect) {
        sendSettings(SettingsCommands.ledEffect(effect))
        _ledEffect.value = effect
    }

    suspend fun setSpaceAudioMode(value: Int) {
        noteLocalWrite(QcyCommandId.SPACE_AUDIO_MODE)
        sendSettings(SettingsCommands.spaceAudioMode(value))
        _spaceAudioMode.value = value
        noteLocalWrite(QcyCommandId.SPACE_AUDIO_MODE)
    }

    suspend fun setMusicMode(value: Int) {
        noteLocalWrite(QcyCommandId.MUSIC_MODE)
        sendSettings(SettingsCommands.musicMode(value))
        _musicMode.value = value
        noteLocalWrite(QcyCommandId.MUSIC_MODE)
    }

    suspend fun setEnvAdaptation(value: Int) {
        sendSettings(SettingsCommands.envAdaptation(value))
        _envAdaptation.value = value
    }

    suspend fun setFocusMode(value: Int) {
        sendSettings(SettingsCommands.focusMode(value))
        _focusMode.value = value
    }

    suspend fun setInEarSensitivity(value: Int) {
        sendSettings(SettingsCommands.inEarSensitivity(value))
        _inEarSensitivity.value = value
    }

    suspend fun setPlayMode(value: Int) {
        noteLocalWrite(QcyCommandId.PLAY_MODE)
        sendSettings(SettingsCommands.playMode(value))
        _playMode.value = value
        noteLocalWrite(QcyCommandId.PLAY_MODE)
    }

    /**
     * Starts or stops the eartip-fit test. Mirrors `setCompactnessEnable`: the device
     * always measures both ears, and answers with a [Compactness] report once the
     * measurement finishes. Call with `false` afterwards to stop/reset the measurement.
     */
    suspend fun setCompactnessEnabled(enabled: Boolean) {
        sendSettings(Compactness.enableCommand(enabled))
    }

    /**
     * Enables or disables AI ANC, mirroring the APK's `setAIANCEnable`: a fixed
     * 6-byte blob that never preserves mode / subScene / noiseValue, followed by the
     * `requestAIAncConfig()` re-pull of cmds 84 / 85 / 86.
     */
    suspend fun setAiAncEnabled(enabled: Boolean) {
        sendSettings(AiAncState.enableCommand(enabled))
        requestAiAncConfig()
    }

    /** `requestAIAncConfig()`: state, factory defaults, and the live config table. */
    suspend fun requestAiAncConfig() {
        runCatching { send(SettingsCommands.request(QcyCommandId.AI_ANC)) }
        runCatching { send(SettingsCommands.request(QcyCommandId.AI_ANC_CFG)) }
        runCatching { send(SettingsCommands.request(QcyCommandId.AI_ANC_CFG2)) }
    }

    /**
     * Writes one slot of the live config table ([QcyCommandId.AI_ANC_CFG2]) exactly the
     * way `setAIANCConfig` does: 5 bytes, no touch-index. Cmd 85 is never written.
     */
    suspend fun setAiAncConfig(entry: AiAncState) {
        sendSettings(entry.configCommand())
        val current = _aiAncConfigs.value.orEmpty()
        val key = entry.status to entry.noiseScene
        _aiAncConfigs.value = current.map {
            if (it.status to it.noiseScene == key) entry else it
        }.let { updated -> if (updated.any { it.status to it.noiseScene == key }) updated else updated + entry }
    }

    /** Reset button: push every cmd-85 default slot into cmd 86, then re-pull. */
    suspend fun resetAiAncConfigs() {
        val defaults = _aiAncDefaults.value.orEmpty()
        defaults.forEach { entry -> sendSettings(entry.configCommand()) }
        requestAiAncConfig()
    }

    /** `enterANCPreview()` — op 1, written when the config screen opens. */
    suspend fun enterAiAncPreview() {
        sendSettings(AiAncPreview.command(AiAncPreview.ENTER))
    }

    /** `previewAncConfig()` — op 2 on every picker / seek change. */
    suspend fun previewAiAnc(mode: Int, subScene: Int, noiseValue: Int) {
        sendSettings(AiAncPreview.command(AiAncPreview.APPLY, mode, subScene, noiseValue))
    }

    /** `exitANCPreview()` — op 3, written when the config screen closes. */
    suspend fun exitAiAncPreview() {
        sendSettings(AiAncPreview.command(AiAncPreview.EXIT))
    }

    /**
     * Panel type-117 picker writes, matching `AIPickingActivity` exactly: the switch
     * re-sends the cached index so toggling never clears the choice, and picking a row
     * re-sends the current switch state. Both are 2 bytes and both re-request the
     * command afterwards.
     */
    suspend fun setAiPick(enabled: Boolean, index: Int) {
        sendSettings(SingleValuePicker(enabled, index).toCommand(QcyCommandId.AI))
        requestAiPick()
    }

    /** `requestCMDData(mac, spaceCMDID)` — ask the headset for its current value. */
    suspend fun requestAiPick() {
        runCatching { send(SettingsCommands.request(QcyCommandId.AI)) }
    }

    /**
     * Touch check (`TouchCheckActivity`): test mode on while the screen is open, off
     * when it closes. Reports then arrive on cmds 13 as [touchTestEvent].
     */
    suspend fun setTouchTest(enabled: Boolean) {
        touchTestActive = enabled
        sendSettings(TouchTest.command(enabled))
        if (enabled) _touchTestEvent.value = null
    }

    /** Publishes one cmd-13 report to both the state and the repeat-aware stream. */
    private fun reportTouchTest(value: Int) {
        _touchTestEvent.value = value
        _touchTestReports.tryEmit(value)
    }

    // --- Alarms (cmd 63) ---

    /**
     * Adds a new alarm with the first free id in `0..4` and `enable = true`, matching
     * `EarphoneAddEditAlarmVM.addAlarm`. The APK then re-pulls the list; we do too, so
     * the device's own ordering and spare byte come back authoritative.
     */
    suspend fun addAlarm(hour: Int, minute: Int, cycle: Int) {
        val current = _alarms.value.orEmpty()
        if (current.size >= Alarm.MAX_COUNT) {
            error("alarm list is full (${Alarm.MAX_COUNT})")
        }
        val id = Alarm.nextFreeId(current) ?: error("alarm list is full (${Alarm.MAX_COUNT})")
        val alarm = Alarm(id = id, enabled = true, hour = hour, minute = minute, cycle = cycle)
        sendSettings(alarm.toAddCommand())
        _alarms.value = current + alarm
        requestAlarms()
    }

    /**
     * Rewrites an existing alarm (hour / minute / cycle / enable). The APK's enable
     * toggle is the same EDIT opcode with the flipped enable byte, so this covers both.
     */
    suspend fun editAlarm(alarm: Alarm) {
        sendSettings(alarm.toEditCommand())
        _alarms.value = _alarms.value?.map { if (it.id == alarm.id) alarm else it }
        requestAlarms()
    }

    /** Flips one alarm's enable byte via EDIT — `EarphoneAlarmListAdapter`'s row switch. */
    suspend fun setAlarmEnabled(id: Int, enabled: Boolean) {
        val alarm = _alarms.value?.find { it.id == id } ?: return
        editAlarm(alarm.copy(enabled = enabled))
    }

    suspend fun deleteAlarm(id: Int) {
        sendSettings(Alarm.deleteCommand(id))
        _alarms.value = _alarms.value?.filterNot { it.id == id }
        requestAlarms()
    }

    private suspend fun requestAlarms() {
        runCatching { send(SettingsCommands.request(QcyCommandId.ALARM)) }
    }

    // --- Paired phones / multipoint (cmd 77) ---

    /**
     * Asks the headset to link to [mac] — `PairPhoneConfigActivity`'s CONNECT action
     * from a history row. The APK optimistically marks that row `STATUS_CONNECTING`
     * and refuses the call when the connected list is full or another connect is
     * already in flight; we mirror both, then re-pull so the device's own list is
     * authoritative once the link lands.
     */
    suspend fun connectPairedPhone(mac: String) {
        val current = _pairedPhones.value.orEmpty()
        if (current.count { it.isConnected } >= PairedPhone.MAX_CONNECTED) {
            error("already at the ${PairedPhone.MAX_CONNECTED}-device limit")
        }
        if (current.any { it.isConnecting }) {
            error("a connect is already in flight")
        }
        sendSettings(PairedPhone.connectCommand(mac))
        _pairedPhones.value = current.map { phone ->
            if (phone.mac.equals(mac, ignoreCase = true)) {
                phone.copy(status = PairedPhone.STATUS_CONNECTING)
            } else {
                phone
            }
        }
        requestPairedPhones()
    }

    /** Drops the phone from the headset's paired list — the edit-mode DELETE action. */
    suspend fun deletePairedPhone(mac: String) {
        sendSettings(PairedPhone.deleteCommand(mac))
        _pairedPhones.value = _pairedPhones.value?.filterNot { it.mac.equals(mac, ignoreCase = true) }
        requestPairedPhones()
    }

    /** Drops the active link without unpairing — the DISCONNECT action on a linked row. */
    suspend fun disconnectPairedPhone(mac: String) {
        sendSettings(PairedPhone.disconnectCommand(mac))
        requestPairedPhones()
    }

    private suspend fun requestPairedPhones() {
        runCatching { send(SettingsCommands.request(QcyCommandId.PHONE_INFO)) }
    }

    /** Clears the last cmd 79 outcome once the UI has surfaced it. */
    fun clearPhoneActionStatus() {
        _phoneActionStatus.value = null
    }

    suspend fun musicControl(action: MusicAction) {
        sendSettings(action.toCommand())
    }

    suspend fun syncClock(time: SyncTime = SyncTime.now()) {
        sendSettings(SettingsCommands.syncTime(time))
    }

    suspend fun flashlight(on: Boolean) {
        sendSettings(SettingsCommands.flashlight(on))
    }

    suspend fun resetDefault() {
        sendSettings(SettingsCommands.resetDefault())
    }

    suspend fun clearPairing() {
        sendSettings(SettingsCommands.clearPairing())
    }

    suspend fun factoryReset() {
        sendSettings(SettingsCommands.factoryReset())
    }

    suspend fun requestNoiseLevel() {
        when (_transport.value) {
            Transport.A001 -> send(NoiseCommands.requestLevel())
            Transport.JIELI -> refresh()
            null -> Unit
        }
    }

    /** Sends a command on the active transport, falling back to the JieLi CUSTOM opcode. */
    private suspend fun sendSettings(command: QcyCommand) {
        when (_transport.value) {
            Transport.A001 -> send(command)
            Transport.JIELI -> jieLi?.sendCustom(command.id, command.payload)
            null -> throw IllegalStateException("not connected")
        }
    }

    suspend fun send(vararg commands: QcyCommand) {
        if (_transport.value != Transport.A001) {
            throw UnsupportedOperationForDeviceException("A001 commands are not available on this headset")
        }
        client.write(QcyUuids.SERVICE, QcyUuids.COMMAND_WRITE, QcyFrame.encode(*commands))
    }

    /** Closes the link and stops any connection attempt or automatic reconnect. */
    fun disconnect() {
        synchronized(linkLock) {
            manualClose = true
            openJob?.cancel()
            openJob = null
            reconnectJob?.cancel()
            reconnectJob = null
            stopBatteryPolling()
            lastLink = null
            linkEstablished = false
            _ready.value = false
            _active.value = false
        }
        client.close()
    }

    fun close() {
        disconnect()
        scope.cancel()
    }

    /**
     * Waits until the headset has reported an equaliser, which tells the parametric and the
     * graphic models apart. Returns false when no report arrived within [timeoutMs].
     */
    suspend fun awaitEqualizerReport(timeoutMs: Long): Boolean = withTimeoutOrNull(timeoutMs) {
        combine(_equalizer, _classicEq) { parametric, classic -> parametric != null || classic != null }
            .first { it }
    } ?: false

    private suspend fun connectA001(address: String) {
        _transport.value = Transport.A001
        client.enableNotifications(QcyUuids.SERVICE, QcyUuids.BATTERY)
        client.enableNotifications(QcyUuids.SERVICE, QcyUuids.COMMAND_NOTIFY)

        // Some firmwares answer the first read with an empty or short value while the gauge is
        // still starting up. A single retry turns that into a real level instead of leaving the
        // UI blank until the periodic poll runs a minute later.
        for (attempt in 0..1) {
            val status = runCatching { BatteryStatus.decode(client.read(QcyUuids.SERVICE, QcyUuids.BATTERY)) }
                .onFailure { Log.w(TAG, "initial battery read failed (attempt ${attempt + 1})", it) }
                .getOrNull()
            if (status != null) {
                publishBattery(status)
                break
            }
            if (attempt == 0) delay(INITIAL_BATTERY_RETRY_MS)
        }

        runCatching { handleFrame(frameQuery()) }
            .onFailure { Log.w(TAG, "initial settings read failed", it) }
        refreshA001Controls()
        Log.i(TAG, "connected to $address via A001")
    }

    private suspend fun connectJieLi(address: String, newJieLi: Boolean?) {
        _transport.value = Transport.JIELI
        val link = JieLiLink(
            client,
            newFirmware = newJieLi,
            h3 = h3,
            deviceName = _reportedName.value ?: deviceKey,
        )
        jieLi = link

        jieLiPacketsJob?.cancel()
        jieLiPacketsJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            link.packets.collect { packet -> handleJieLiPacket(packet) }
        }

        // Old JieLi firmware (the T13 ANC) ACKs custom reads empty, so the music-mode read
        // added to refresh() never answers. Start the selector at the A001 default (0 =
        // Standard) so the control is present and writes still reach the headset.
        if (!h3 && newJieLi != true) {
            _musicMode.value = 0
        }
        link.start()
        Log.i(TAG, "connected to $address via JieLi RCSP (h3=$h3, new firmware = $newJieLi)")
    }

    private fun handleJieLiPacket(packet: dev.hyperqcy.protocol.RcspPacket) {
        if (packet.isCommand) return
        when (packet.opCode) {
            RcspFrame.OPCODE_CUSTOM -> {
                val payload = packet.payload
                // Some firmware pushes cmd-13 test-mode reports bare, without the
                // `[cmd][len]` head (a single byte), or as `[0D, value]`. They must be
                // checked before the generic `[cmd][len][data]` parser: that parser
                // accepts any non-empty payload and would swallow the report as an
                // unknown command id.
                val touch = if (touchTestActive) decodeTouchReport(payload) else null
                if (touch != null) {
                    reportTouchTest(touch)
                } else {
                    JieLiCommands.battery(payload)?.let(::publishBattery)
                    JieLiCommands.ancSetting(payload)?.let { applySetting(it) }
                    val response = JieLiCommands.parseResponse(payload)
                    if (response != null) {
                        applyFeatureResponse(response.command, response.data)
                    }
                }
            }

            RcspFrame.OPCODE_GET_SYS_INFO,
            RcspFrame.OPCODE_SET_SYS_INFO ->
                // The SDK graphic equaliser report: `FF 0C 04 <mode> <ten gains>`. Opcode 8
                // acknowledges a write with the same attribute body.
                JieLiEq.parse(packet.payload)?.let { _classicEq.value = it }

            RcspFrame.OPCODE_GET_ADV_INFO -> {
                // A test-mode report may also arrive on the status/ADV opcode.
                val touch = if (touchTestActive) decodeTouchReport(packet.payload) else null
                if (touch != null) {
                    reportTouchTest(touch)
                } else if (h3) {
                    H3Commands.batteryPercent(packet.payload)
                        ?.let { publishBattery(BatteryStatus.aggregate(it)) }
                    // The H3 answers the same `[len][type][value]` triples; pick up its touch
                    // map and noise state when it includes them instead of dropping the packet.
                    val state = JieLiAdvInfo.parse(packet.payload)
                    observeReportedName(state.name)
                    state.touchSettings?.let { _touchSettings.value = it }
                    state.balance?.let { _balance.value = Balance(it) }
                    if (deviceKey.startsWith("h3s")) {
                        state.sleepMode?.let { _touchControls.value = it }
                    }
                    state.noise?.let { noise ->
                        noise.noiseModeFor(_reportedName.value ?: deviceKey)?.let { mode ->
                            _noiseMode.value = mode
                            _ancSetting.value = AncSetting(mode, level = noise.levelPercent)
                        }
                    }
                } else {
                    applyAdvState(JieLiAdvInfo.parse(packet.payload))
                }
            }
        }
    }

    /**
     * Decodes a cmd-13 test-mode report regardless of framing: a bare byte, `[0D, value]`
     * without a length byte, or the full `[0D, 1, value]` custom response.
     */
    private fun decodeTouchReport(payload: ByteArray): Int? = when {
        payload.size == 1 -> TouchTest.decodeReport(payload)
        payload.size == 2 && (payload[0].toInt() and 0xFF) == QcyCommandId.TEST_MODE ->
            payload[1].toInt() and 0xFF
        payload.size == 3 &&
            (payload[0].toInt() and 0xFF) == QcyCommandId.TEST_MODE &&
            (payload[1].toInt() and 0xFF) == 1 ->
            payload[2].toInt() and 0xFF
        else -> null
    }

    private fun applyAdvState(state: AdvState) {
        observeReportedName(state.name)
        state.battery?.let(::publishBattery)
        state.touchSettings?.let { _touchSettings.value = it }
        state.balance?.let { _balance.value = Balance(it) }
        state.gameMode?.let { _gameMode.value = it }
        state.sleepMode?.let { _sleepMode.value = it }
        state.noise?.let { noise ->
            val mode = noise.noiseModeFor(_reportedName.value ?: deviceKey)
            _noiseMode.value = mode
            if (mode != null) {
                _ancSetting.value = AncSetting(mode, level = noise.levelPercent)
            }
        }
    }

    private fun applySetting(setting: AncSetting) {
        _ancSetting.value = setting
        _noiseMode.value = setting.mode
    }

    private suspend fun frameQuery(): ByteArray {
        // The A001 devices answer a read of the notify characteristic with their state.
        return client.read(QcyUuids.SERVICE, QcyUuids.COMMAND_NOTIFY)
    }

    private suspend fun handleFrame(data: ByteArray) {
        QcyFrame.decode(data).forEach { command ->
            applyFeatureResponse(command.id, command.payload)
            _rawCommands.emit(command)
        }
    }

    /**
     * Applies one reported feature payload. Shared by the A001 frame path and the JieLi
     * CUSTOM-opcode response path so both transports produce the same state.
     */
    private fun applyFeatureResponse(commandId: Int, payload: ByteArray) {
        when (commandId) {
            QcyCommandId.ANC_SETTING ->
                NoiseCommands.parseAncSetting(payload)?.let { applySetting(it) }
                    ?: AncSetting.fromPayload(payload)?.let { applySetting(it) }

            QcyCommandId.EQ, QcyCommandId.EQ_PARAMS ->
                EqSettings.decode(commandId, payload)?.let { _equalizer.value = it }

            QcyCommandId.MULTIEQ_LEFT ->
                EqSettings.decode(commandId, payload)?.let { _equalizerLeft.value = it }

            QcyCommandId.MULTIEQ_RIGHT ->
                EqSettings.decode(commandId, payload)?.let { _equalizerRight.value = it }

            QcyCommandId.NOISE_MODE ->
                payload.firstOrNull()
                    ?.let { NoiseMode.fromSimpleA001(it.toInt() and 0xFF) }
                    ?.let { _noiseMode.value = it }

            QcyCommandId.NOISE ->
                payload.firstOrNull()?.let { level ->
                    _ancSetting.value?.let { _ancSetting.value = it.copy(level = level.toInt() and 0xFF) }
                }

            QcyCommandId.GAME_MODE ->
                ToggleCommand.isOn(payload)?.let { _gameMode.value = it }
                    ?: payload.firstOrNull()?.let { _gameMode.value = (it.toInt() and 0xFF) != 0 }

            QcyCommandId.GAME_CONFIG ->
                GameConfig.decode(payload)?.let { config ->
                    _gameConfig.value = config
                    _gameMode.value = config.enabled
                }

            QcyCommandId.IN_EAR_DETECTION ->
                ToggleCommand.isOn(payload)?.let { _inEarDetection.value = it }

            // The H3S panel calls command 16 "touchEnable" (gesture controls) rather than
            // sleep mode, so its answer feeds the Touch controls page instead.
            QcyCommandId.SLEEP_MODE ->
                ToggleCommand.isOn(payload)?.let {
                    if (deviceKey.startsWith("h3s")) {
                        _touchControls.value = it
                    } else {
                        _sleepMode.value = it
                    }
                }

            QcyCommandId.VOICE_NAME ->
                PromptLanguage.decode(payload)?.let { _promptLanguage.value = it }

            QcyCommandId.MONITOR ->
                ToggleCommand.isOn(payload)?.let { _monitor.value = it }

            QcyCommandId.LDAC ->
                ToggleCommand.isOn(payload)?.let { _ldac.value = it }

            QcyCommandId.MORE_DEVICE ->
                ToggleCommand.isOn(payload)?.let { _multipoint.value = it }

            QcyCommandId.WIND_DETECTION ->
                ToggleCommand.isOn(payload)?.let { _windDetection.value = it }

            QcyCommandId.LED_SWITCH ->
                ToggleCommand.isOn(payload)?.let { _ledSwitch.value = it }

            QcyCommandId.SPACE_AUDIO ->
                ToggleCommand.isOn(payload)?.let { _spaceAudio.value = it }

            QcyCommandId.WEARING_DETECTION ->
                WearDetection.decode(payload)?.let { _wearDetection.value = it }

            QcyCommandId.TONE_VOLUME ->
                PromptVolume.decode(payload)?.let { _promptVolume.value = it }

            QcyCommandId.AUTO_POWER_OFF ->
                AutoPowerOff.decode(payload)?.let { _autoPowerOff.value = it }

            QcyCommandId.BALANCE ->
                Balance.decode(payload)?.let { _balance.value = it }

            QcyCommandId.STANDBY ->
                DisconnectPowerOff.decode(payload)?.let { _disconnectPowerOff.value = it }

            QcyCommandId.PAIR_NAME ->
                _pairName.value = PairName.decode(payload)

            QcyCommandId.VOLUME ->
                Volume.decode(payload)?.let { _volume.value = it }

            QcyCommandId.LED_EFFECT ->
                LedEffect.decode(payload)?.let { _ledEffect.value = it }

            QcyCommandId.KEY_FUNCTION ->
                TouchSettings.decodeLenient(payload)?.let { _touchSettings.value = it }

            // Master enable is a single value (SingleDataBean), not a pair map.
            QcyCommandId.HEAD_ACTION ->
                SettingsCommands.decodeSingleValue(payload)?.let {
                    _headActionEnabled.value = it == 1
                }

            // Pair map (SensorFuncDataBean): [eventID][funCmd] stride-2.
            QcyCommandId.SENSOR_CONFIG ->
                TouchSettings.decodeLenient(payload)?.let { _headActions.value = it }

            QcyCommandId.MUSIC_STATE ->
                MusicState.decode(payload)?.let { _musicState.value = it }

            QcyCommandId.VERSION ->
                FirmwareVersion.decode(payload)?.let { _firmwareVersion.value = it }

            QcyCommandId.SPACE_AUDIO_MODE ->
                SettingsCommands.decodeSingleValue(payload)?.let {
                    if (!echoSuppressed(QcyCommandId.SPACE_AUDIO_MODE)) _spaceAudioMode.value = it
                }

            QcyCommandId.MUSIC_MODE ->
                SettingsCommands.decodeSingleValue(payload)?.let {
                    if (!echoSuppressed(QcyCommandId.MUSIC_MODE)) _musicMode.value = it
                }

            QcyCommandId.ENV_ADAPTATION ->
                SettingsCommands.decodeSingleValue(payload)?.let { _envAdaptation.value = it }

            QcyCommandId.FOCUS_MODE ->
                SettingsCommands.decodeSingleValue(payload)?.let { _focusMode.value = it }

            QcyCommandId.INEAR_SENSITIVITY ->
                SettingsCommands.decodeSingleValue(payload)?.let { _inEarSensitivity.value = it }

            QcyCommandId.PLAY_MODE ->
                SettingsCommands.decodeSingleValue(payload)?.let {
                    if (!echoSuppressed(QcyCommandId.PLAY_MODE)) _playMode.value = it
                }

            QcyCommandId.MAXEQ_COUNT ->
                SettingsCommands.decodeSingleValue(payload)?.let { _maxEqCount.value = it }

            QcyCommandId.HEAR_HEALTH ->
                HearHealth.decode(payload)?.let { _hearHealth.value = it }

            QcyCommandId.COMPACTNESS ->
                Compactness.decode(payload)?.let { _compactness.value = it }

            QcyCommandId.ALARM ->
                _alarms.value = Alarm.decodeList(payload)

            QcyCommandId.PHONE_INFO ->
                _pairedPhones.value = PairedPhone.decodeList(payload)

            QcyCommandId.PHONE_STATUS ->
                PhoneActionStatus.decode(payload)?.let { status ->
                    _phoneActionStatus.value = status
                    // The APK re-pulls the list on every outcome except the ignored code 7.
                    if (status.status != PhoneActionStatus.STATUS_IGNORED) {
                        scope.launch { requestPairedPhones() }
                    }
                }

            QcyCommandId.AI_ANC ->
                AiAncState.decode(payload)?.let { _aiAnc.value = it }

            QcyCommandId.AI_ANC_CFG ->
                _aiAncDefaults.value = AiAncState.decodeConfigList(payload)

            QcyCommandId.AI_ANC_CFG2 ->
                _aiAncConfigs.value = AiAncState.decodeConfigList(payload)

            // `DataBean` has no bean for 67, so it arrives as a SingleDataBean.
            QcyCommandId.AI ->
                SingleValuePicker.decode(payload)?.let { _aiPick.value = it }

            QcyCommandId.TEST_MODE ->
                TouchTest.decodeReport(payload)?.let { reportTouchTest(it) }

            QcyCommandId.BATTERY ->
                BatteryStatus.decode(payload)?.let(::publishBattery)
        }
    }

    private suspend fun refreshA001Controls() {
        if (_transport.value != Transport.A001) return
        if (client.hasCharacteristic(QcyUuids.SERVICE, QcyUuids.BUTTON)) {
            runCatching { client.read(QcyUuids.SERVICE, QcyUuids.BUTTON) }
                .onSuccess { raw -> TouchSettings.decode(raw)?.let { _touchSettings.value = it } }
        } else {
            readKeyFunctionsV1()
        }
        // Some models expose the custom parametric EQ over the command channel instead.
        runCatching { send(SettingsCommands.request(QcyCommandId.EQ)) }
        runCatching { send(SettingsCommands.request(QcyCommandId.EQ_PARAMS)) }
        runCatching { send(SettingsCommands.request(QcyCommandId.MULTIEQ_LEFT)) }
        runCatching { send(SettingsCommands.request(QcyCommandId.MULTIEQ_RIGHT)) }
        runCatching { send(SettingsCommands.request(QcyCommandId.GAME_CONFIG)) }
        runCatching { send(SettingsCommands.request(QcyCommandId.ALARM)) }
        runCatching { send(SettingsCommands.request(QcyCommandId.PHONE_INFO)) }
        requestHeadActions()
        requestAiAncConfig()
    }

    /**
     * Legacy firmware: read every per-key characteristic the device actually exposes
     * and merge the single-byte answers, the way `readKeyFunction`'s v1 branch does.
     */
    private suspend fun readKeyFunctionsV1() {
        val actions = LinkedHashMap<Int, Int>()
        for (eventId in KeyFunctionV1.eventIds) {
            val characteristic = KeyFunctionV1.characteristic(eventId) ?: continue
            if (!client.hasCharacteristic(QcyUuids.SERVICE, characteristic)) continue
            val raw = runCatching { client.read(QcyUuids.SERVICE, characteristic) }.getOrNull() ?: continue
            KeyFunctionV1.decode(raw)?.let { actions[eventId] = it }
        }
        if (actions.isNotEmpty()) _touchSettings.value = TouchSettings(actions)
    }

    private fun resetState() {
        _transport.value = null
        jieLiPacketsJob?.cancel()
        jieLiPacketsJob = null
        jieLi = null
        h3 = false
        deviceKey = ""
        overEar = false
        _battery.value = null
        _ancSetting.value = null
        _noiseMode.value = null
        _equalizer.value = null
        _equalizerLeft.value = null
        _equalizerRight.value = null
        _classicEq.value = null
        _touchSettings.value = null
        _gameMode.value = null
        _gameConfig.value = null
        _inEarDetection.value = null
        _wearDetection.value = null
        _sleepMode.value = null
        _touchControls.value = null
        _promptLanguage.value = null
        _monitor.value = null
        _ldac.value = null
        _multipoint.value = null
        _windDetection.value = null
        _promptVolume.value = null
        _autoPowerOff.value = null
        _balance.value = null
        _disconnectPowerOff.value = null
        _reportedName.value = null
        adoptingH3 = false
        _pairName.value = null
        _volume.value = null
        _ledEffect.value = null
        _ledSwitch.value = null
        _musicState.value = null
        _headActionEnabled.value = null
        _headActions.value = null
        _spaceAudio.value = null
        _spaceAudioMode.value = null
        _musicMode.value = null
        _envAdaptation.value = null
        _focusMode.value = null
        _hearHealth.value = null
        _inEarSensitivity.value = null
        _playMode.value = null
        _maxEqCount.value = null
        _compactness.value = null
        _aiAnc.value = null
        _aiAncDefaults.value = null
        _aiAncConfigs.value = null
        _aiPick.value = null
        _touchTestEvent.value = null
        _firmwareVersion.value = null
        _alarms.value = null
        _pairedPhones.value = null
        _phoneActionStatus.value = null
    }

    /**
     * The H3 family needs the vendor's status handshake and A001-numbered mode bytes.
     * The H3S answers the same handshake and pushes on opcode `C1` (probe 2026-12-15), and
     * it only answers custom reads on the new-firmware branch, so it belongs here too.
     */
    private fun isH3(name: String?): Boolean {
        val key = BleScanner.baseKeyOf(name)
        return key in setOf("h3", "h3anc", "h3s", "h3sanc")
    }

    /** Publishes a battery reading, collapsing it to one cell on over-ear models. */
    private fun publishBattery(status: BatteryStatus) {
        _battery.value = if (overEar) status.singleCell() else status
    }

    /**
     * Applies the model name the headset reports.
     *
     * The advertisement often carries no name, so the session connects without a model.
     * ADV attribute 1 fixes that: the name updates the UI, selects the model tables, and —
     * for H3-family models — upgrades the link so the status handshake and the balance /
     * button-map attributes are read.
     */
    private fun observeReportedName(name: String?) {
        if (name.isNullOrBlank()) return
        if (_reportedName.value != name) _reportedName.value = name
        jieLi?.deviceName = name
        val key = BleScanner.baseKeyOf(name)
        if (key.isEmpty() || key == deviceKey) return
        deviceKey = key
        overEar = key.startsWith("h3")
        if (isH3(name) && !h3 && !adoptingH3) {
            adoptingH3 = true
            scope.launch {
                runCatching { jieLi?.adoptH3() }
                adoptingH3 = false
            }
        }
    }

    private companion object {
        const val TAG = "QcySession"
        const val RECONNECT_ATTEMPTS = 3
        const val RECONNECT_FIRST_DELAY_MS = 1_000L

        /** How long an ACK that echoes the previous single-value setting is ignored. */
        const val SINGLE_VALUE_ECHO_WINDOW_MS = 1_500L
        const val RECONNECT_DELAY_MS = 2_500L

        /**
         * How often the battery is re-read while connected. Headsets answer a poll in well
         * under a second, and a minute is short enough that a level that moved (charging,
         * or a first read taken before the gauge settled) is corrected quickly.
         */
        const val BATTERY_POLL_INTERVAL_MS = 60_000L

        /** Pause before retrying the read the headset answered empty right after connect. */
        const val INITIAL_BATTERY_RETRY_MS = 300L

        /**
         * Per-command wait in the Firmware probe; a silent id costs this much and no more.
         *
         * Must stay well above the H3's slow tail: its answers occasionally take 560–600 ms,
         * and at 550 ms those were reported as "no reply" even though they do answer.
         */
        const val PROBE_TIMEOUT_MS = 900L

        /** Time for the A001 notification collector to subscribe before the probe writes. */
        const val PROBE_SUBSCRIBE_DELAY_MS = 15L
    }
}