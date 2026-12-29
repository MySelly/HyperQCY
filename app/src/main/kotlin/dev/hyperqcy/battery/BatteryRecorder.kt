package dev.hyperqcy.battery

import dev.hyperqcy.protocol.BatteryStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Writes the battery of the connected headset to its history while a connection is open. */
class BatteryRecorder(
    private val store: BatteryHistoryStore,
    private val scope: CoroutineScope,
    private val files: CoroutineDispatcher = Dispatchers.IO,
    private val minuteNow: () -> Long = { System.currentTimeMillis() / 60_000 },
) {
    private val _samples = MutableStateFlow<List<BatterySample>>(emptyList())

    /** History of the headset connected last, oldest first. */
    val samples: StateFlow<List<BatterySample>> = _samples.asStateFlow()

    private val lock = Mutex()
    private var headset: String? = null
    private var latest: BatteryStatus? = null
    private var heartbeat: Job? = null

    /** Call with every battery report of the connected [headset]. */
    fun onBattery(headset: String, battery: BatteryStatus) {
        latest = battery
        scope.launch { record(headset, battery, connected = true) }
        if (heartbeat?.isActive == true) return
        heartbeat = scope.launch {
            while (isActive) {
                delay(SAMPLE_INTERVAL_MINUTES * 60_000)
                val level = latest ?: break
                record(headset, level, connected = true, force = true)
            }
        }
    }

    /** Call when the connection ends. */
    fun onDisconnected() {
        heartbeat?.cancel()
        heartbeat = null
        val battery = latest ?: return
        val address = headset ?: return
        latest = null
        scope.launch { record(address, battery, connected = false, force = true) }
    }

    fun clear() {
        val address = headset ?: return
        scope.launch {
            lock.withLock {
                withContext(files) { store.clear(address) }
                _samples.value = emptyList()
            }
        }
    }

    private suspend fun record(
        address: String,
        battery: BatteryStatus,
        connected: Boolean,
        force: Boolean = false,
    ) = lock.withLock {
        if (address != headset) {
            headset = address
            _samples.value = withContext(files) { store.load(address) }
        }
        val sample = battery.toSample(minuteNow(), connected)
        val last = _samples.value.lastOrNull()
        val isNews = force || last == null || !last.connected || !last.sameLevels(sample)
        if (!isNews) return@withLock
        _samples.value = withContext(files) { store.append(address, _samples.value, sample) }
    }
}
