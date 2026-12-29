package dev.hyperqcy.automation

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.SystemClock
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** What the phone knows about its user: volume, calls and steps. Listens only while collected. */
class PhoneSignals(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sensors = context.getSystemService(SensorManager::class.java)

    val hasStepSensor: Boolean get() = stepSensor() != null

    val maySeeSteps: Boolean
        get() = context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED

    /** True when sound goes to a Bluetooth headset rather than the phone's own speaker. */
    val playsOverBluetooth: Boolean
        get() = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty().any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }

    /** Media volume from 0 to 1. */
    fun volume(): Double {
        val manager = audio ?: return 1.0
        val most = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return manager.getStreamVolume(AudioManager.STREAM_MUSIC) / most.toDouble()
    }

    /** Sets the media volume and returns the step it was at, for [restoreVolume]. */
    fun holdVolume(fraction: Double): Int? {
        val manager = audio ?: return null
        val before = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val most = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        manager.setStreamVolume(AudioManager.STREAM_MUSIC, (most * fraction).toInt().coerceAtLeast(1), 0)
        return before
    }

    fun restoreVolume(step: Int) {
        audio?.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
    }

    fun volumes(): Flow<Double> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(volume())
            }
        }
        // Sent by the system only, so it does not have to be exported.
        context.registerReceiver(receiver, IntentFilter(VOLUME_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        trySend(volume())
        awaitClose { context.unregisterReceiver(receiver) }
    }.conflate().distinctUntilChanged()

    /** True during a phone or internet call. */
    fun calls(): Flow<Boolean> = callbackFlow {
        val manager = audio
        val listener = AudioManager.OnModeChangedListener { trySend(isCall(it)) }
        manager?.addOnModeChangedListener(context.mainExecutor, listener)
        manager?.let { trySend(isCall(it.mode)) }
        awaitClose { manager?.removeOnModeChangedListener(listener) }
    }.distinctUntilChanged()

    /** Whether the user is walking; never emits without the sensor or the permission. */
    fun walking(): Flow<Boolean> = callbackFlow {
        val sensor = stepSensor()
        val detector = WalkDetector()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                trySend(detector.onStep(SystemClock.elapsedRealtime()))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null && maySeeSteps) {
            sensors?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, context.mainThreadHandler)
            launch {
                while (true) {
                    delay(STILL_CHECK_MILLIS)
                    trySend(detector.onTime(SystemClock.elapsedRealtime()))
                }
            }
        }
        awaitClose { sensors?.unregisterListener(listener) }
    }.distinctUntilChanged()

    // The waking kind also reports with the screen off.
    private fun stepSensor(): Sensor? =
        sensors?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR, true)
            ?: sensors?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)

    private companion object {
        const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        const val STILL_CHECK_MILLIS = 5_000L

        fun isCall(mode: Int) =
            mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }
}

private val Context.mainThreadHandler get() = android.os.Handler(mainLooper)
