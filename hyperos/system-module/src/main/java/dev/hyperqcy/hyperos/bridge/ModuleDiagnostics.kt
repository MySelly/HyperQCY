package dev.hyperqcy.hyperos.bridge

import android.content.Context
import android.content.Intent
import dev.hyperqcy.hyperos.integration.HyperosServiceCatalog

/**
 * App-facing liveness check for the hooked system processes.
 *
 * A process answers only while the module is actually running inside it, which is exactly the
 * condition every native feature depends on. The answer also carries a short capability summary
 * so a missing native island shows which half of the bridge is unavailable.
 */
object ModuleDiagnostics {
    val packageNames: List<String> = HyperosServiceCatalog.packageNames

    fun label(packageName: String): String = HyperosServiceCatalog.displayName(packageName)

    /** Pings every hooked process; unanswered ones are simply absent from the reply set. */
    fun request(context: Context) {
        request(context, packageNames)
    }

    /** Pings [targets] only, for callers that already know some are not installed. */
    fun request(context: Context, targets: List<String>) {
        targets.forEach { packageName ->
            BroadcastIdentity.send(context, ModuleContract.ping(packageName))
        }
    }

    fun acceptsPong(
        context: Context,
        senderPackage: String?,
        senderUid: Int,
        servicePackage: String,
    ): Boolean = HyperosServiceCatalog.find(servicePackage) != null &&
        BroadcastIdentity.accepts(context, senderPackage, senderUid, servicePackage)

    fun readPong(intent: Intent): ModuleContract.ModulePong? =
        with(ModuleContract) { intent.readPong() }
}
