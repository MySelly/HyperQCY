package dev.hyperqcy.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.CancellationSignal
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Where the phone was when the headset connection ended. */
data class LastSeen(
    val name: String?,
    val timeMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Int,
) {
    /** Opens the place in whichever map app the user has. */
    fun mapIntent(): Intent {
        val point = String.format(Locale.ROOT, "%.6f,%.6f", latitude, longitude)
        return Intent(Intent.ACTION_VIEW, Uri.parse("geo:$point?q=$point"))
    }
}

/** Keeps the last place only. It never leaves the phone and is not part of any backup. */
object LastSeenStore {
    private const val PREFERENCES = "last_seen"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun read(context: Context): LastSeen? {
        val prefs = prefs(context)
        val latitude = prefs.getString("latitude", null)?.toDoubleOrNull() ?: return null
        val longitude = prefs.getString("longitude", null)?.toDoubleOrNull() ?: return null
        return LastSeen(
            name = prefs.getString("name", null),
            timeMillis = prefs.getLong("time", 0),
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = prefs.getInt("accuracy", 0),
        )
    }

    fun write(context: Context, place: LastSeen) {
        prefs(context).edit()
            .putString("name", place.name)
            .putLong("time", place.timeMillis)
            .putString("latitude", place.latitude.toString())
            .putString("longitude", place.longitude.toString())
            .putInt("accuracy", place.accuracyMeters)
            .apply()
    }

    fun clear(context: Context) = prefs(context).edit().clear().apply()
}

/** How far the user has let the app use the location. */
enum class PlacePermission { None, WhileOpen, Always }

fun placePermission(context: Context): PlacePermission {
    fun granted(name: String) =
        context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
    return when {
        !granted(Manifest.permission.ACCESS_COARSE_LOCATION) -> PlacePermission.None
        granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> PlacePermission.Always
        else -> PlacePermission.WhileOpen
    }
}

/** Saves the place when a connection ends. */
class LastSeenRecorder(private val context: Context, private val scope: CoroutineScope) {

    fun record(name: String?) {
        if (placePermission(context) == PlacePermission.None) return
        val time = System.currentTimeMillis()
        scope.launch {
            val location = withTimeoutOrNull(FIX_TIMEOUT_MILLIS) { currentLocation() }
                ?: recentLocation(time)
                // Without a fix the place of an earlier drop would pass for this one.
                ?: return@launch LastSeenStore.clear(context)
            LastSeenStore.write(
                context,
                LastSeen(
                    name = name,
                    timeMillis = time,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    accuracyMeters = location.accuracy.toInt(),
                ),
            )
        }
    }

    private val manager get() = context.getSystemService(LocationManager::class.java)

    @SuppressLint("MissingPermission") // Checked in [record]; a revoked one is caught here.
    private suspend fun currentLocation(): Location? = suspendCancellableCoroutine { result ->
        val signal = CancellationSignal()
        result.invokeOnCancellation { signal.cancel() }
        val started = runCatching {
            val locations = manager
            val provider = PROVIDERS.firstOrNull { locations.isProviderEnabled(it) }
                ?: return@runCatching false
            locations.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                if (result.isActive) result.resume(location)
            }
            true
        }.getOrDefault(false)
        if (!started && result.isActive) result.resume(null)
    }

    @SuppressLint("MissingPermission")
    private fun recentLocation(now: Long): Location? = PROVIDERS.mapNotNull { provider ->
        runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
    }.filter { now - it.time < RECENT_MILLIS }.maxByOrNull { it.time }

    private companion object {
        const val FIX_TIMEOUT_MILLIS = 20_000L
        const val RECENT_MILLIS = 5 * 60_000L
        val PROVIDERS = listOf(
            LocationManager.FUSED_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
        )
    }
}
