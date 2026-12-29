package dev.hyperqcy.monitor

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.lifecycle.viewModelScope
import dev.hyperqcy.appText
import dev.hyperqcy.headset
import dev.hyperqcy.protocol.NoiseMode
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Runs the buttons of the notification and the widget. */
class HeadsetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val headset = app.headset
        when (intent.action) {
            ACTION_CONNECT -> headset.ensureConnection()
            ACTION_NOISE_MODE -> {
                val mode = NoiseMode.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_MODE) }
                    ?: return
                val request = headset.viewModelScope.launch {
                    if (!headset.requestNoiseMode(mode)) {
                        Toast.makeText(
                            app,
                            app.appText("The headset could not be reached."),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                // Android may freeze the process once this broadcast is over. Holding it open
                // covers the start of a connection; from there the foreground service does.
                val pending = goAsync()
                headset.viewModelScope.launch {
                    withTimeoutOrNull(BROADCAST_LIMIT_MILLIS) { request.join() }
                    pending.finish()
                }
            }
        }
    }

    companion object {
        private const val ACTION_NOISE_MODE = "dev.hyperqcy.action.NOISE_MODE"
        private const val ACTION_CONNECT = "dev.hyperqcy.action.CONNECT"
        private const val EXTRA_MODE = "mode"

        /** Android treats a broadcast as stuck after ten seconds. */
        private const val BROADCAST_LIMIT_MILLIS = 8_000L

        fun noiseMode(context: Context, mode: NoiseMode): PendingIntent = pending(
            context,
            requestCode = 1 + mode.ordinal,
            Intent(context, HeadsetActionReceiver::class.java)
                .setAction(ACTION_NOISE_MODE)
                .putExtra(EXTRA_MODE, mode.name),
        )

        fun connect(context: Context): PendingIntent = pending(
            context,
            requestCode = 0,
            Intent(context, HeadsetActionReceiver::class.java).setAction(ACTION_CONNECT),
        )

        private fun pending(context: Context, requestCode: Int, intent: Intent) =
            PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
