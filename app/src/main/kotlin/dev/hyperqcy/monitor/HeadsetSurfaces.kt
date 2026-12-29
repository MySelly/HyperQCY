package dev.hyperqcy.monitor

import android.annotation.SuppressLint
import android.content.Context
import androidx.lifecycle.viewModelScope
import dev.hyperqcy.MainViewModel
import dev.hyperqcy.battery.BatteryHistoryStore
import dev.hyperqcy.battery.BatteryRecorder
import dev.hyperqcy.battery.batteryInsight
import dev.hyperqcy.bluetooth.ConnectionState
import dev.hyperqcy.integration.CompanionLink
import dev.hyperqcy.location.LastSeenRecorder
import dev.hyperqcy.widget.HeadsetWidget
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Carries the session's state to everything that shows it without the app's screen: the
 * notification, the Quick Settings tile and the widget. Also feeds the battery history and the
 * last-seen place, which have to go on while no screen is open.
 */
@SuppressLint("StaticFieldLeak") // Only the application context is ever kept.
object HeadsetSurfaces {

    private val _snapshot = MutableStateFlow<HeadsetSnapshot?>(null)

    /** The live state; null in a process that has no session owner. */
    val snapshot: StateFlow<HeadsetSnapshot?> = _snapshot.asStateFlow()

    /** Set as soon as there is a session owner. */
    var batteryRecorder: BatteryRecorder? = null
        private set

    /** What to show now, from this process or, without a session, from the last one. */
    fun current(context: Context): HeadsetSnapshot = _snapshot.value ?: SnapshotStore.read(context)

    fun attach(context: Context, headset: MainViewModel) {
        val app = context.applicationContext
        val scope = headset.viewModelScope
        val recorder = BatteryRecorder(
            BatteryHistoryStore(File(app.noBackupFilesDir, "battery")),
            scope,
        )
        batteryRecorder = recorder
        val lastSeen = LastSeenRecorder(app, scope)

        scope.launch {
            combine(headset.connectionState, headset.battery) { state, battery ->
                battery.takeIf { state is ConnectionState.Connected }
            }.distinctUntilChanged().collect { battery ->
                val key = headset.headsetKey
                if (battery != null && key != null) recorder.onBattery(key, battery)
            }
        }
        scope.launch {
            var wasConnected = false
            headset.connectionState
                .map { it is ConnectionState.Connected }
                .distinctUntilChanged()
                .collect { connected ->
                    if (wasConnected && !connected) {
                        recorder.onDisconnected()
                        if (headset.integrations.value.rememberPlace) {
                            lastSeen.record(_snapshot.value?.name)
                        }
                    }
                    wasConnected = connected
                }
        }
        scope.launch {
            val device = combine(headset.reportedName, headset.connectedDevice) { reported, device ->
                reported ?: device?.displayName
            }
            val noise = combine(headset.ancSetting, headset.noiseMode) { anc, mode -> anc?.mode ?: mode }
            val remaining = recorder.samples.map { batteryInsight(it).remainingMinutes }
            val live = combine(
                combine(headset.connectionState, headset.connecting, ::Pair),
                device,
                headset.battery,
                noise,
                remaining,
            ) { (state, connecting), name, battery, mode, minutes ->
                val connected = state is ConnectionState.Connected
                val stored = _snapshot.value ?: SnapshotStore.read(app)
                HeadsetSnapshot(
                    name = name ?: stored.name,
                    connected = connected,
                    connecting = connecting,
                    // The last level stays readable after a disconnect.
                    battery = if (connected) battery ?: stored.battery else stored.battery,
                    noiseMode = mode.takeIf { connected },
                    remainingMinutes = minutes.takeIf { connected },
                )
            }
            // The language is part of what these surfaces show.
            combine(live.distinctUntilChanged(), headset.uiLanguage, ::Pair).collect { (snapshot, _) ->
                _snapshot.value = snapshot
                SnapshotStore.write(app, snapshot)
                ConnectionKeepAliveService.refresh(app)
                NoiseTileService.refresh(app)
                HeadsetWidget.refresh(app)
            }
        }
        CompanionLink.observe(app)
    }
}
