package dev.hyperqcy.monitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.hyperqcy.MainActivity
import dev.hyperqcy.R
import dev.hyperqcy.appText
import dev.hyperqcy.protocol.NoiseMode

/**
 * Keeps the process resident while a headset session is open.
 *
 * Without it Android caches the app within seconds of the UI leaving the foreground and then
 * kills it under memory pressure or Doze; the GATT link drops with it, so pushed state (battery,
 * ANC changes, button presses) simply stops arriving while the headset is still connected. A
 * foreground service is the only supported way to stay alive for that, so it is started with the
 * session and stopped with it, automatic reconnects included — never left running as a
 * background daemon.
 *
 * The notification is quiet (low importance, no sound or badge) but useful: it shows the battery
 * and switches the noise mode. The service itself owns no Bluetooth state; [dev.hyperqcy.bluetooth.QcySession] keeps
 * the session in the application process, and this service only tells Android that the process is
 * doing user-visible connected-device work.
 */
class ConnectionKeepAliveService : Service() {

    companion object {
        private const val ACTION_START = "dev.hyperqcy.action.KEEP_ALIVE_START"
        private const val ACTION_STOP = "dev.hyperqcy.action.KEEP_ALIVE_STOP"
        private const val EXTRA_NAME = "device_name"

        private const val CHANNEL_ID = "connection_keep_alive"
        private const val NOTIFICATION_ID = 0x4851

        /** Set while the service shows its notification. Read and written on the main thread. */
        private var shown: String? = null

        /**
         * Redraws the notification from the current [HeadsetSnapshot] while it is shown. Never
         * starts the service: Android may refuse that while the app is in the background.
         */
        fun refresh(context: Context) {
            val name = shown ?: return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching {
                createChannel(context)
                manager.notify(NOTIFICATION_ID, notification(context, name))
            }
        }

        private fun notification(context: Context, deviceName: String): Notification {
            val snapshot = HeadsetSurfaces.current(context)
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val battery = snapshot.batteryLine().takeIf { snapshot.connected }
            val text = listOfNotNull(
                battery ?: "Keeping the headset connection open",
                snapshot.remainingMinutes?.let(::remainingText),
            ).joinToString(" · ")
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_headset)
                .setContentTitle(snapshot.name ?: deviceName)
                .setContentText(context.appText(text))
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            snapshot.noiseMode?.let { mode ->
                builder.setSubText(context.appText(noiseModeLabel(mode)))
                NOISE_ACTIONS.forEach { (action, label) ->
                    builder.addAction(
                        0,
                        context.appText(label),
                        HeadsetActionReceiver.noiseMode(context, action),
                    )
                }
            }
            return builder.build()
        }

        /** Creating it again only updates the texts, so they follow the app's language. */
        private fun createChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.appText("Headset connection"),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description =
                        context.appText("Shown while HyperQCY keeps a headset session open")
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                },
            )
        }

        private val NOISE_ACTIONS = listOf(
            NoiseMode.ANC to "ANC",
            NoiseMode.TRANSPARENCY to "Transparency",
            NoiseMode.OFF to "Off",
        )

        /** Starts (or refreshes) the keep-alive notification for [deviceName]. */
        fun start(context: Context, deviceName: String) {
            val intent = Intent(context, ConnectionKeepAliveService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_NAME, deviceName)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        /** Stops the service; safe to call when it never started. */
        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ConnectionKeepAliveService::class.java))
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val name = intent?.getStringExtra(EXTRA_NAME)?.takeIf { it.isNotBlank() }
            ?: "QCY headset"
        createChannel(this)
        startForeground(NOTIFICATION_ID, notification(this, name))
        shown = name
        // A sticky restart would revive the process without a session, so there is nothing to
        // keep alive until the user (or the ACL receiver) opens one again.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        shown = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
