package dev.hyperqcy.ui

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import dev.hyperqcy.MainActivity
import dev.hyperqcy.R
import dev.hyperqcy.protocol.BatteryStatus
import dev.hyperqcy.ui.island.IslandOverlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun rememberHyperIslandStatus(): String {
    val context = LocalContext.current
    var status by remember { mutableStateOf("Checking HyperOS Island support…") }

    LaunchedEffect(context.packageName) {
        status = withContext(Dispatchers.IO) {
            val manufacturer = Build.MANUFACTURER.lowercase()
            if (manufacturer !in setOf("xiaomi", "redmi", "poco")) {
                return@withContext "HyperOS Island is only available on supported Xiaomi, Redmi and POCO phones."
            }

            val protocolVersion = runCatching {
                Settings.System.getInt(context.contentResolver, "notification_focus_protocol", 0)
            }.getOrDefault(0)
            val canShowFocus = runCatching {
                val extras = Bundle().apply { putString("package", context.packageName) }
                context.contentResolver.call(
                    Uri.parse("content://miui.statusbar.notification.public"),
                    "canShowFocus",
                    null,
                    extras,
                )?.getBoolean("canShowFocus", false) ?: false
            }.getOrDefault(false)

            when {
                protocolVersion < 2 -> "This HyperOS version does not report Focus notification support."
                protocolVersion < 3 -> "Focus notifications are supported, but HyperIsland requires HyperOS 3."
                canShowFocus -> "HyperIsland is supported and Focus notifications are enabled for HyperQCY."
                else -> "HyperIsland is supported, but Xiaomi must authorize HyperQCY for Focus notifications."
            }
        }
    }
    return status
}

private const val CONNECTION_CHANNEL = "headset_connection"
private const val CONNECTION_NOTIFICATION_ID = 4107

/**
 * How long we hold the connect event waiting for the first battery frame, so the island
 * can show the AirPods-style L/R/case readout instead of a bare device name. Matches the
 * native presentation gate's freshness window closely enough that both paths light up
 * together.
 */
private const val BATTERY_GRACE_MS = 2_500L

private data class PendingAnnouncement(val address: String, val name: String)

/**
 * Posts the successful connection event for HyperOS Island, with a standard Android fallback.
 *
 * Battery is worth waiting a beat for: Xiaomi's own connect island is a three-slot battery
 * card, and a name-only capsule reads like a generic notification. If the headset has not
 * reported anything within [BATTERY_GRACE_MS] we post anyway with just the name.
 */
@Composable
fun ConnectionIslandAnnouncement(
    address: String?,
    deviceName: String,
    battery: BatteryStatus? = null,
) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<PendingAnnouncement?>(null) }
    var postedFor by remember { mutableStateOf<String?>(null) }
    var awaitingPermissionFor by remember { mutableStateOf<PendingAnnouncement?>(null) }

    fun post(announcement: PendingAnnouncement, reading: BatteryStatus?) {
        // The self-drawn island needs no notification permission and looks like the real one,
        // so it wins whenever "Display over other apps" is granted.
        if (IslandOverlay.shouldDraw(context)) {
            IslandOverlay.show(context, announcement.name, reading)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            awaitingPermissionFor = announcement
            return
        }
        ConnectionNotificationPublisher.post(context, announcement.name, reading)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val announcement = awaitingPermissionFor
        awaitingPermissionFor = null
        if (granted && announcement != null) {
            ConnectionNotificationPublisher.post(context, announcement.name, battery)
        }
    }

    // A drop ends the wait; a new address arms a fresh announcement.
    LaunchedEffect(address) {
        postedFor = null
        pending = if (address == null) null else PendingAnnouncement(address, deviceName)
    }

    // Fire as soon as the first usable battery frame lands.
    LaunchedEffect(address, battery, pending) {
        val announcement = pending ?: return@LaunchedEffect
        if (postedFor == announcement.address) return@LaunchedEffect
        if (battery == null) return@LaunchedEffect
        postedFor = announcement.address
        pending = null
        post(announcement, battery)
    }

    // Fall back to a name-only island rather than staying silent.
    LaunchedEffect(address) {
        if (address == null) return@LaunchedEffect
        delay(BATTERY_GRACE_MS)
        val announcement = pending ?: return@LaunchedEffect
        if (postedFor == announcement.address) return@LaunchedEffect
        postedFor = announcement.address
        pending = null
        post(announcement, battery)
    }

    LaunchedEffect(awaitingPermissionFor) {
        val announcement = awaitingPermissionFor ?: return@LaunchedEffect
        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/**
 * Announces a connection from outside the UI (the background monitor service).
 *
 * Same preference order as the in-app path: the drawn island when its permission is granted,
 * otherwise the Focus notification, which HyperOS may lift into its own island.
 */
internal fun announceConnection(
    context: Context,
    deviceName: String,
    battery: BatteryStatus? = null,
) {
    if (IslandOverlay.shouldDraw(context)) {
        IslandOverlay.show(context, deviceName, battery)
        return
    }
    ConnectionNotificationPublisher.post(context, deviceName, battery)
}

internal object ConnectionNotificationPublisher {
    fun post(context: Context, deviceName: String, battery: BatteryStatus? = null) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CONNECTION_CHANNEL,
                "Headset connections",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Brief connection animation when a QCY headset connects"
                setShowBadge(false)
            },
        )

        val openApp = PendingIntent.getActivity(
            context,
            CONNECTION_NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val batteryLine = battery?.let { batterySummary(it) }
        val notification = Notification.Builder(context, CONNECTION_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_headset)
            .setContentTitle(deviceName)
            .setContentText(batteryLine ?: "Connected · Tap to open audio controls")
            .setSubText("Connected")
            .setCategory(Notification.CATEGORY_EVENT)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setTimeoutAfter(10_000L)
            .setOnlyAlertOnce(true)
            .build()

        // HyperOS reads this vendor extra and may render the notification in HyperIsland.
        // Other Android builds ignore it and show the regular high-priority notification.
        notification.extras.putString("miui.focus.param", islandPayload(deviceName, battery))
        val pictures = Bundle().apply {
            putParcelable("miui.focus.pic_headset", Icon.createWithResource(context, R.drawable.ic_stat_headset))
        }
        notification.extras.putBundle("miui.focus.pics", pictures)
        manager.notify(CONNECTION_NOTIFICATION_ID, notification)
    }
}

/** "L 85% ⚡ · R 82% · Case 60%" — the three-slot readout Xiaomi uses on its own connect island. */
internal fun batterySummary(battery: BatteryStatus): String {
    if (battery.isAggregate) {
        return batterySlot("Battery", battery.leftPercent, battery.leftCharging)
    }
    return buildList {
        add(batterySlot("L", battery.leftPercent, battery.leftCharging))
        add(batterySlot("R", battery.rightPercent, battery.rightCharging))
        // A case that does not report sends 0; leaving the slot out keeps the island honest
        // on headsets without one.
        if (battery.hasCase) {
            add(batterySlot("Case", battery.casePercent, battery.caseCharging))
        }
    }.joinToString(" · ")
}

private fun batterySlot(label: String, percent: Int, charging: Boolean): String {
    val mark = if (charging) " ⚡" else ""
    return "$label ${percent.coerceIn(0, 100)}%$mark"
}

private fun islandPayload(deviceName: String, battery: BatteryStatus?): String {
    val batteryLine = battery?.let { batterySummary(it) }
    val highlight = batteryLine != null

    // Left column: the headline pair the user reads first.
    val textInfo = JSONObject()
        .put("frontTitle", "Connected")
        .put("title", deviceName)
        .put("content", batteryLine ?: "Tap to open audio controls")
        .put("useHighLight", highlight)

    // Right column: the three-slot battery readout, so the capsule keeps its device name
    // in the title slot the way the AirPods island does.
    val rightText = JSONObject()
        .put("frontTitle", "")
        .put("title", batteryLine ?: "Ready")
        .put("content", "")
        .put("useHighLight", highlight)

    val picture = JSONObject()
        .put("type", 1)
        .put("pic", "miui.focus.pic_headset")

    val imageTextLeft = JSONObject()
        .put("type", 1)
        .put("picInfo", picture)
        .put("miui.focus.paramtextInfo", textInfo)

    val imageTextRight = JSONObject()
        .put("type", 1)
        .put("miui.focus.paramtextInfo", rightText)

    val bigIsland = JSONObject()
        .put("imageTextInfoLeft", imageTextLeft)
        .put("imageTextInfoRight", imageTextRight)
        .put("picInfo", picture)

    val island = JSONObject()
        .put("islandProperty", 1)
        .put("islandTimeout", 10)
        .put("bigIslandArea", bigIsland)
        .put(
            "smallIslandArea",
            JSONObject()
                .put("picInfo", picture)
                .put(
                    "miui.focus.paramtextInfo",
                    JSONObject()
                        .put("frontTitle", "")
                        .put("title", battery?.let { shortBattery(it) } ?: deviceName)
                        .put("content", "")
                        .put("useHighLight", highlight),
                ),
        )

    val parameters = JSONObject()
        .put("protocol", 1)
        .put("business", "headset_connection")
        .put("islandFirstFloat", true)
        .put("enableFloat", true)
        .put("updatable", false)
        .put("ticker", "Connected to $deviceName")
        .put(
            "baseInfo",
            JSONObject()
                .put("title", deviceName)
                .put("content", batteryLine ?: "Connected")
                .put("subTitle", "Connected")
                .put("colorTitle", "#4C8DFF")
                .put("type", 2),
        )
        .put("param_island", island)

    return JSONObject().put("param_v2", parameters).toString()
}

/** Compact form for the collapsed island: the lowest earbud reading. */
private fun shortBattery(battery: BatteryStatus): String? {
    if (battery.isAggregate) return "${battery.leftPercent}%"
    val ears = listOf(battery.leftPercent, battery.rightPercent).filter { it in 1..100 }
    val level = ears.minOrNull() ?: battery.casePercent.takeIf { battery.hasCase }
    return level?.let { "${it.coerceIn(0, 100)}%" }
}