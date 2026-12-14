package dev.hyperqcy.hyperos.bridge

import android.content.Context
import android.content.Intent

/**
 * App-facing entry point for starting a headset's classic audio connection.
 *
 * Some headsets expose two Bluetooth identities: the classic A2DP/HFP one used for media, and a
 * vendor control endpoint ("<name> app") that carries the GATT session. Android only lets code
 * running inside the Bluetooth process start a profile connection on API 35/36, so the request
 * is forwarded there and the hooked process answers with an acknowledgement.
 */
object MediaLink {
    /** Asks the Bluetooth process to connect the classic audio profile to [address]. */
    fun request(context: Context, address: String) {
        if (address.isBlank()) return
        BroadcastIdentity.send(
            context,
            ModuleContract.connectMedia(ModuleContract.BLUETOOTH_PACKAGE, address),
        )
    }

    /** True when [senderPackage]/[senderUid] really are the Bluetooth process. */
    fun acceptsResult(
        context: Context,
        senderPackage: String?,
        senderUid: Int,
    ): Boolean = BroadcastIdentity.accepts(
        context,
        senderPackage,
        senderUid,
        ModuleContract.BLUETOOTH_PACKAGE,
    )

    /** The acknowledged media connect outcome carried by [intent], if any. */
    fun readResult(intent: Intent): ModuleContract.MediaConnectResult? =
        with(ModuleContract) { intent.readMediaConnectResult() }
}
