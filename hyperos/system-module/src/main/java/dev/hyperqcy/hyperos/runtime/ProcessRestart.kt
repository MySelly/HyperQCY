package dev.hyperqcy.hyperos.runtime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import dev.hyperqcy.hyperos.bridge.BroadcastIdentity
import dev.hyperqcy.hyperos.bridge.ModuleContract
import dev.hyperqcy.hyperos.hook.ModuleLog
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Self-restart for a hooked system process.
 *
 * The process only installs hooks at startup, so a module update or a stale Xiaomi state can
 * leave it running without them. Recreating the process is the fix; the system recreates the
 * persistent Bluetooth and MiLink processes by itself, so no privileged operation is needed.
 *
 * The request is accepted only from this app, acknowledged before the process goes down, and
 * the shutdown is delayed a moment so the acknowledgement is actually delivered.
 */
internal object ProcessRestart {
    private const val COMPONENT = "ProcessRestart"
    private const val RESTART_DELAY_MILLIS = 750L

    /** One process only restarts once, however many requests arrive during the delay. */
    private val scheduled = AtomicBoolean(false)

    /**
     * Handles a restart request inside [servicePackage]'s process.
     *
     * @return true when the request was authentic and handled.
     */
    fun handle(
        context: Context,
        senderPackage: String?,
        senderUid: Int,
        servicePackage: String,
    ): Boolean {
        if (!BroadcastIdentity.accepts(
                context,
                senderPackage,
                senderUid,
                ModuleContract.MODULE_PACKAGE,
            )
        ) {
            return false
        }
        val pid = Process.myPid()
        ModuleLog.debug(COMPONENT) { "restart requested package=$servicePackage pid=$pid" }
        runCatching {
            BroadcastIdentity.send(
                context,
                ModuleContract.restartServiceAck(ModuleContract.MODULE_PACKAGE, servicePackage),
            )
        }.onFailure { error ->
            ModuleLog.warn(COMPONENT, "restart ack failed package=$servicePackage", error)
        }
        if (scheduled.compareAndSet(false, true)) {
            Handler(Looper.getMainLooper()).postDelayed(
                {
                    ModuleLog.debug(COMPONENT) { "restarting package=$servicePackage pid=$pid" }
                    Process.killProcess(pid)
                },
                RESTART_DELAY_MILLIS,
            )
        }
        return true
    }
}
