package dev.hyperqcy.monitor

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.lifecycle.viewModelScope
import dev.hyperqcy.R
import dev.hyperqcy.appText
import dev.hyperqcy.headset
import dev.hyperqcy.protocol.NoiseMode
import kotlinx.coroutines.launch

/** Quick Settings tile that steps through noise cancellation, transparency and off. */
class NoiseTileService : TileService() {

    override fun onStartListening() = render()

    override fun onClick() {
        val headset = applicationContext.headset
        val mode = HeadsetSurfaces.current(this).noiseMode
        if (mode == null) {
            // Without a known mode there is no next one; the first tap brings the headset back.
            headset.ensureConnection()
            return
        }
        headset.viewModelScope.launch { headset.requestNoiseMode(nextNoiseMode(mode)) }
    }

    private fun render() {
        val tile = qsTile ?: return
        val snapshot = HeadsetSurfaces.current(this)
        val mode = snapshot.noiseMode
        val status = when {
            mode != null -> noiseModeLabel(mode)
            snapshot.connecting -> "Connecting…"
            snapshot.connected -> "Connected"
            else -> "Not connected"
        }
        tile.label = appText("Noise control")
        tile.subtitle = appText(status)
        tile.contentDescription = "${tile.label}, ${tile.subtitle}"
        tile.state = if (mode == NoiseMode.ANC || mode == NoiseMode.TRANSPARENCY) {
            Tile.STATE_ACTIVE
        } else {
            Tile.STATE_INACTIVE
        }
        tile.icon = Icon.createWithResource(
            this,
            when (mode) {
                NoiseMode.ANC -> R.drawable.ic_noise_anc
                NoiseMode.TRANSPARENCY -> R.drawable.ic_noise_transparency
                else -> R.drawable.ic_stat_headset
            },
        )
        tile.updateTile()
    }

    companion object {
        fun component(context: Context) = ComponentName(context, NoiseTileService::class.java)

        /** Has the tile drawn again when the panel shows it; does nothing when it was not added. */
        fun refresh(context: Context) {
            runCatching { requestListeningState(context, component(context)) }
        }
    }
}
