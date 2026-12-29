package dev.hyperqcy.automation

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.hyperqcy.MainActivity
import dev.hyperqcy.R
import dev.hyperqcy.appText
import dev.hyperqcy.bluetooth.QcySession
import dev.hyperqcy.protocol.BatteryStatus
import dev.hyperqcy.eq.EqDirector
import dev.hyperqcy.eq.HeadsetEq
import dev.hyperqcy.eq.selecting
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.NoiseMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * Runs the phone-side automations for the headset that is connected right now.
 *
 * Everything here is enforced by the app, not the headset, so it works on any model —
 * including one whose firmware has no sleep mode or schedule of its own:
 *
 * * **sleep timer** — after N minutes with no audio playing, drop the GATT session, which
 *   is what lets the headset power itself down
 * * **noise schedule** — inside a daily time window the app writes one noise mode, outside
 *   it another (evaluated at the window edges, not every tick, so the headset is not spammed)
 * * **low-battery alert** — one notification per low-battery episode, with hysteresis so it
 *   does not repeat every battery report
 * * **per-device profile** — the saved noise mode, ANC strength and equaliser preset are
 *   rewritten after every connect
 *
 * The engine lives next to [QcySession] in the app process, which the keep-alive foreground
 * service already holds up while a session is open. On disconnect it stops everything; the
 * configuration stays in [DeviceAutomationStore] for the next connection.
 */
class DeviceAutomationEngine(
    context: Context,
    private val session: QcySession,
    private val equalizer: EqDirector,
    private val scope: CoroutineScope,
) {

    private val appContext = context.applicationContext
    private val store = DeviceAutomationStore(appContext)
    private val audio = appContext.getSystemService(AudioManager::class.java)

    private val _state = MutableStateFlow(DeviceAutomation())
    val state: StateFlow<DeviceAutomation> = _state.asStateFlow()

    /** True once everything that is applied on connect has been written to the headset. */
    private val _settled = MutableStateFlow(false)
    val settled: StateFlow<Boolean> = _settled.asStateFlow()

    private var address: String? = null
    private var deviceName = "QCY headset"
    private var loopJob: Job? = null
    private var batteryJob: Job? = null

    /** When the current silent stretch began, on the monotonic clock. */
    private var idleSince: Long? = null
    private var lastInsideSchedule: Boolean? = null
    private var lowAlertShown = false

    /** The device [lowAlertShown] is about, so a reconnect does not repeat its alert. */
    private var lowAlertAddress: String? = null

    /** Loads this device's settings, so they can be shown and changed; enforces nothing yet. */
    fun attach(address: String, deviceName: String) {
        detach()
        this.address = address
        this.deviceName = deviceName
        _state.value = store.load(address)
        if (!address.equals(lowAlertAddress, ignoreCase = true)) lowAlertShown = false
        lowAlertAddress = address
    }

    /**
     * Starts enforcing this device's settings; call once the headset accepts writes.
     *
     * @param after a job whose own writes to the headset must come before the saved profile
     */
    fun start(address: String, deviceName: String, after: Job? = null) {
        if (this.address != address) attach(address, deviceName) else stop()

        batteryJob = scope.launch {
            session.battery.collect { onBattery(it) }
        }
        loopJob = scope.launch {
            // Give the session's initial reads a moment to settle before writing anything.
            delay(STARTUP_GRACE_MS)
            after?.join()
            applyProfile(_state.value)
            while (isActive) {
                val current = _state.value
                applySchedule(current)
                _settled.value = true
                if (checkSleepTimer(current)) return@launch
                delay(TICK_MS)
            }
        }
    }

    /** Stops enforcing anything; the settings of the attached device stay loaded. */
    fun stop() {
        loopJob?.cancel()
        loopJob = null
        batteryJob?.cancel()
        batteryJob = null
        idleSince = null
        lastInsideSchedule = null
        _settled.value = false
    }

    /** Re-reads the attached device's settings after the store changed underneath. */
    fun reload() {
        address?.let { _state.value = store.load(it) }
        lastInsideSchedule = null
    }

    /** Stops and lets go of the device; the stored configuration is kept. */
    fun detach() {
        stop()
        address = null
        _state.value = DeviceAutomation()
    }

    /** Applies a settings change from the UI and persists it for this device. */
    fun update(config: DeviceAutomation) {
        address?.let { store.save(it, config) }
        _state.value = config
        // Re-evaluate the schedule on the next tick: the window or the modes may have changed.
        lastInsideSchedule = null
    }

    /**
     * Captures what the headset is doing right now as this device's profile: noise mode,
     * ANC strength, and whichever equaliser the model reports.
     */
    fun saveProfile() {
        val anc = session.ancSetting.value
        val mode = anc?.mode ?: session.noiseMode.value
        // The curve the user chose, not the one with today's corrections on top.
        val chosen = equalizer.chosen()
        val classic = (chosen as? HeadsetEq.Graphic)?.eq?.mode
        val parametric = (chosen as? HeadsetEq.Parametric)?.curves
            ?.firstOrNull { it.command == session.equalizer.value?.command }?.index
        val summary = buildList {
            if (mode != null) add(modeLabel(mode))
            if (mode == NoiseMode.ANC && anc != null && anc.level > 0) add("Level ${anc.level}")
            classic?.let { add(ClassicEqualizer.presetLabel(it)) }
            if (classic == null && parametric != null) add(EqPreset.fromIndex(parametric).name)
        }.joinToString(" · ").ifBlank { null }

        update(
            _state.value.copy(
                applyProfileOnConnect = true,
                profileSummary = summary ?: "Nothing reported yet",
                profileAncMode = mode,
                profileAncLevel = if (mode == NoiseMode.ANC) anc?.level ?: 0 else 0,
                profileClassicPreset = classic,
                profileParametricPreset = parametric,
            ),
        )
    }

    fun clearProfile() {
        update(
            _state.value.copy(
                applyProfileOnConnect = false,
                profileSummary = null,
                profileAncMode = null,
                profileAncLevel = 0,
                profileClassicPreset = null,
                profileParametricPreset = null,
            ),
        )
    }

    // --- enforcement ---

    private suspend fun applyProfile(config: DeviceAutomation) {
        if (!config.applyProfileOnConnect || !config.hasProfile) return
        val mode = config.profileAncMode
        if (mode != null) {
            runCatching { session.setNoiseMode(mode) }
            if (mode == NoiseMode.ANC && config.profileAncLevel in 1..100) {
                runCatching { session.setAncLevel(config.profileAncLevel) }
            }
        }
        config.profileClassicPreset?.let { preset ->
            val current = (equalizer.chosen() as? HeadsetEq.Graphic)?.eq
            runCatching { equalizer.choose(HeadsetEq.Graphic(current.selecting(preset)), byUser = false) }
        }
        config.profileParametricPreset?.let { preset ->
            // The preset is written on top of the reported curve, which can still be on its way.
            if (session.equalizer.value == null) session.awaitEqualizerReport(EQ_REPORT_TIMEOUT_MS)
            val command = session.equalizer.value?.command ?: return@let
            val curve = (equalizer.chosen() as? HeadsetEq.Parametric)?.curves
                ?.firstOrNull { it.command == command } ?: return@let
            val selected = curve.selecting(deviceName, preset)
            runCatching { equalizer.choose(HeadsetEq.Parametric(listOf(selected)), byUser = false) }
        }
    }

    private suspend fun applySchedule(config: DeviceAutomation) {
        if (!config.scheduleEnabled) {
            lastInsideSchedule = null
            return
        }
        val now = LocalTime.now()
        val minuteOfDay = now.hour * 60 + now.minute
        val inside = config.scheduleContains(minuteOfDay)
        if (lastInsideSchedule == inside) return
        val mode = if (inside) config.scheduleInsideMode else config.scheduleOutsideMode
        // Keep the previous marker on failure so the next tick retries the transition.
        if (runCatching { session.setNoiseMode(mode) }.isSuccess) {
            lastInsideSchedule = inside
        }
    }

    /** Returns true when the timer dropped the session, which ends the loop. */
    private fun checkSleepTimer(config: DeviceAutomation): Boolean {
        val minutes = config.sleepTimerMinutes
        if (minutes <= 0) {
            idleSince = null
            return false
        }
        val playing = audio?.isMusicActive == true
        if (playing) {
            idleSince = null
            return false
        }
        val now = SystemClock.elapsedRealtime()
        val since = idleSince ?: now.also { idleSince = it }
        if (now - since < minutes * 60_000L) return false

        notify(
            title = appContext.appText("Headset disconnected"),
            text = appContext.appText(
                "The headset was idle for $minutes minutes — the sleep timer closed it.",
            ),
        )
        session.disconnect()
        detach()
        return true
    }

    private fun onBattery(battery: BatteryStatus?) {
        val config = _state.value
        if (battery == null || !config.lowBatteryAlerts) return
        if (battery.leftCharging || battery.rightCharging) return
        val levels = if (battery.isAggregate) {
            listOf(battery.leftPercent)
        } else {
            // A reported 0 is "no level", not an empty battery (see BatteryStatus.hasCase).
            listOf(battery.leftPercent, battery.rightPercent).filter { it > 0 }
        }
        val lowest = levels.minOrNull() ?: return
        val threshold = config.lowBatteryThreshold
        if (lowest > threshold + ALERT_HYSTERESIS) lowAlertShown = false
        if (lowest > threshold || lowAlertShown) return
        lowAlertShown = true
        notify(
            title = "$deviceName: ${appContext.appText("low battery")}",
            text = appContext.appText("Battery at $lowest%. Charge the headset soon."),
        )
    }

    // --- notifications ---

    @SuppressLint("MissingPermission")
    private fun notify(title: String, text: String) {
        val manager = NotificationManagerCompat.from(appContext)
        // POST_NOTIFICATIONS may not have been granted; silently skip rather than crash.
        if (!manager.areNotificationsEnabled()) return
        createChannel()
        val open = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_headset)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    private fun createChannel() {
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return
        // Creating a channel that exists only updates its name and description, which is how
        // they follow a change of the app's language.
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                appContext.appText("Headset automation"),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = appContext.appText("Sleep timer and low-battery alerts from HyperQCY")
            },
        )
    }

    private companion object {
        const val CHANNEL_ID = "automation_alerts"
        const val NOTIFICATION_ID = 0x4852
        const val TICK_MS = 20_000L
        const val STARTUP_GRACE_MS = 1_500L
        const val EQ_REPORT_TIMEOUT_MS = 3_000L
        const val ALERT_HYSTERESIS = 5
    }
}

private fun modeLabel(mode: NoiseMode): String = when (mode) {
    NoiseMode.ANC -> "Noise cancellation"
    NoiseMode.TRANSPARENCY -> "Transparency"
    NoiseMode.OFF -> "Off"
}
