package dev.hyperqcy.monitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.hyperqcy.MainActivity
import dev.hyperqcy.R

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
 * The notification is deliberately quiet: low importance, no sound or badge, one line naming the
 * headset. The service itself owns no Bluetooth state; [dev.hyperqcy.bluetooth.QcySession] keeps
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
        createChannel()
        startForeground(NOTIFICATION_ID, notification(name))
        // A sticky restart would revive the process without a session, so there is nothing to
        // keep alive until the user (or the ACL receiver) opens one again.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun notification(deviceName: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_headset)
            .setContentTitle(deviceName)
            .setContentText("Keeping the headset connection open")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Headset connection",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Shown while HyperQCY keeps a headset session open"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            },
        )
    }
}
