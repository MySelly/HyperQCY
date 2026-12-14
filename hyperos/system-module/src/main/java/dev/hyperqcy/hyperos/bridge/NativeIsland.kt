package dev.hyperqcy.hyperos.bridge

import android.content.Context
import android.content.Intent
import java.util.UUID

/**
 * App-facing trigger for the native connection presentation.
 *
 * The native window is owned by `com.xiaomi.bluetooth`, so only that process can submit one.
 * This asks it for a preview of the last connected device and reports back what it answered,
 * which makes a missing island diagnosable from inside the app: every refusal has a reason.
 */
object NativeIsland {
    /** The two presentations the native host can render on demand. */
    enum class Mode(val key: String) {
        HINT("hint"),
        POPUP("popup"),
    }

    data class PreviewResult(val id: String, val result: String)

    /** The action a preview answer arrives with. */
    val resultAction: String get() = NativePresentationContract.ACTION_PREVIEW_RESULT

    /**
     * Asks the native process to present the last connected headset.
     *
     * @return the request id the answer carries, or null when the request could not be sent.
     */
    fun request(context: Context, mode: Mode): String? {
        val id = UUID.randomUUID().toString()
        // The Xiaomi headset app owns the island on newer builds; on ROMs without it the
        // Bluetooth app hosts the same presentation instead. Only one of them answers.
        val sent = HOSTS.map { host ->
            runCatching {
                BroadcastIdentity.send(
                    context,
                    NativePresentationContract.preview(mode.key, id).setPackage(host),
                )
                true
            }.getOrDefault(false)
        }.any { it }
        return id.takeIf { sent }
    }

    /** True when [intent] is a preview answer from a native host process. */
    fun acceptsResult(
        context: Context,
        senderPackage: String?,
        senderUid: Int,
    ): Boolean = HOSTS.any { host ->
        BroadcastIdentity.accepts(context, senderPackage, senderUid, host)
    }

    fun readResult(intent: Intent): PreviewResult? {
        if (intent.action != NativePresentationContract.ACTION_PREVIEW_RESULT) return null
        val id = NativePresentationContract.previewId(intent) ?: return null
        val result = NativePresentationContract.previewResult(intent) ?: return null
        return PreviewResult(id, result.name)
    }

    private val HOSTS = listOf(
        ModuleContract.NATIVE_HEADSET_PACKAGE,
        ModuleContract.BLUETOOTH_PACKAGE,
    )

    /** English explanation for a result name, used only when the app shows the outcome. */
    fun describe(result: String): String = when (result) {
        "SUBMITTED" -> "Presented by the system"
        "NO_DEVICE" -> "No connected headset"
        "PAUSED" -> "The module is paused"
        "OWNERSHIP_UNAVAILABLE" -> "The system headset registry is unavailable"
        "SYNC_PENDING" -> "The headset state is still syncing"
        "SYSTEM_DEVICE" -> "The system native feature owns this headset"
        "HOST_UNAVAILABLE" -> "This system build has no island entry point"
        "SCREEN_UNAVAILABLE" -> "Unlock the phone and keep the screen on"
        "BUSY" -> "The system is showing another connection prompt"
        "NATIVE_DISABLED" -> "Fast-connect prompts are disabled in system settings"
        "NO_BATTERY" -> "The headset has not reported its battery yet"
        "RESOURCE_UNAVAILABLE" -> "The system headset artwork is unavailable"
        "FAILED" -> "The preview request failed (see module logs)"
        else -> result
    }
}
