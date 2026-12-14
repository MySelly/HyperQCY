package dev.hyperqcy.hyperos.bridge

import android.content.Context
import dev.hyperqcy.hyperos.integration.HyperosServiceCatalog

/**
 * App-facing entry point for restarting the hooked HyperOS system processes.
 *
 * The hooks are installed when a process starts, so after enabling, updating or disabling the
 * module a stale process can keep serving Xiaomi's own state and the native island or Smart Hub
 * card never appears. Asking the process to recreate itself is the fix, and it needs no root:
 * the request is an ordinary broadcast that only the hooked process answers.
 *
 * A process can only acknowledge the request if the module actually runs inside it, which is
 * why [request] returns immediately and the caller waits for [acceptsAck] to confirm.
 */
object ServiceRestart {

    /** System processes the module hooks and can restart. */
    val packageNames: List<String> = HyperosServiceCatalog.packageNames

    /** Human-readable name for a package, falling back to the package itself. */
    fun label(packageName: String): String = HyperosServiceCatalog.displayName(packageName)

    /**
     * Sends a restart request to every hooked system process.
     *
     * Each process is asked independently, and any process that is not running or does not
     * carry the module simply never answers.
     */
    fun request(context: Context) {
        HyperosServiceCatalog.packageNames.forEach { packageName ->
            BroadcastIdentity.send(context, ModuleContract.restartService(packageName))
        }
    }

    /**
     * Whether an acknowledgement really came from the process it names.
     *
     * The sender package and UID are the platform-supplied identity, never an extra.
     */
    fun acceptsAck(
        context: Context,
        senderPackage: String?,
        senderUid: Int,
        servicePackage: String,
    ): Boolean =
        HyperosServiceCatalog.find(servicePackage) != null &&
            BroadcastIdentity.accepts(context, senderPackage, senderUid, servicePackage)
}
