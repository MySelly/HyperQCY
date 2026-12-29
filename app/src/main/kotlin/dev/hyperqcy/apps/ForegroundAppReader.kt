package dev.hyperqcy.apps

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.Process

/**
 * Reads the app on screen from Android's usage events.
 *
 * Needs the usage access the user grants in the phone's settings; without it there is no
 * answer and no profile is applied. Nothing read here is stored or leaves the process.
 */
class ForegroundAppReader(private val context: Context) : ForegroundApp {

    private val usage by lazy { context.getSystemService(UsageStatsManager::class.java) }
    private val power by lazy { context.getSystemService(PowerManager::class.java) }

    private var readUntil = 0L
    private var last: String? = null

    override fun current(): String? {
        if (power?.isInteractive != true || !hasUsageAccess(context)) return null
        val now = System.currentTimeMillis()
        // Events reach the log a little late, so each read overlaps the one before it.
        val from = if (readUntil == 0L) now - FIRST_WINDOW_MILLIS else readUntil - OVERLAP_MILLIS
        val events = runCatching { usage?.queryEvents(from, now) }.getOrNull() ?: return null
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            // The app's own screen says nothing about what the user is listening to: opening it
            // to look at a setting must not undo the profile being looked at.
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED &&
                event.packageName != context.packageName
            ) {
                last = event.packageName
            }
        }
        readUntil = now
        return last
    }

    private companion object {
        const val FIRST_WINDOW_MILLIS = 60 * 60_000L
        const val OVERLAP_MILLIS = 10_000L
    }
}

fun hasUsageAccess(context: Context): Boolean = runCatching {
    context.getSystemService(AppOpsManager::class.java)?.unsafeCheckOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS,
        Process.myUid(),
        context.packageName,
    ) == AppOpsManager.MODE_ALLOWED
}.getOrDefault(false)

/** An app the user can make a profile for. */
data class LaunchableApp(val packageName: String, val label: String)

/** Every app with a launcher icon except this one, by name. Slow; call off the main thread. */
fun launchableApps(context: Context): List<LaunchableApp> {
    val packages = context.packageManager
    return packages
        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .asSequence()
        .filter { it.activityInfo.packageName != context.packageName }
        .distinctBy { it.activityInfo.packageName }
        .map { LaunchableApp(it.activityInfo.packageName, it.loadLabel(packages).toString()) }
        .sortedBy { it.label.lowercase() }
        .toList()
}
