package dev.hyperqcy.hyperos.bridge

import android.content.Context
import dev.hyperqcy.hyperos.integration.HyperosServiceCatalog
import dev.hyperqcy.hyperos.settings.HeadsetConnectionPresentation
import dev.hyperqcy.hyperos.settings.ModuleSettings
import dev.hyperqcy.hyperos.settings.MoreSettingsTarget
import dev.hyperqcy.hyperos.settings.ModuleSettingsStore

/**
 * App-facing view and editor for the headset presentation setting.
 *
 * The runtime value lives in libxposed RemotePreferences, which only a hooked process can
 * write; the app keeps its own copy as the UI mirror and sends each change to those processes.
 */
object ModuleSettingsLink {
    /** The presentation the app last selected, from its own mirror. */
    fun presentation(context: Context): HeadsetConnectionPresentation =
        ModuleSettingsStore.readLocal(context).headsetConnectionPresentation

    /** Stores the choice in the app's mirror and asks every hooked process to apply it. */
    fun setPresentation(context: Context, presentation: HeadsetConnectionPresentation): Boolean {
        val current = ModuleSettingsStore.readLocal(context)
        val mirrored = ModuleSettingsStore.writeLocal(
            context,
            current.copy(headsetConnectionPresentation = presentation),
            pendingRemoteWrite = false,
        )
        HyperosServiceCatalog.packageNames.forEach { packageName ->
            BroadcastIdentity.send(
                context,
                ModuleContract.setPresentation(packageName, presentation.name),
            )
        }
        return mirrored
    }

    /** Where the system card's settings entry currently leads, from the app's mirror. */
    fun settingsTarget(context: Context): MoreSettingsTarget =
        ModuleSettingsStore.readLocal(context).moreSettingsTarget

    /**
     * Stores where the Smart Hub / card settings entry leads.
     *
     * The stock destination is Xiaomi's own Bluetooth page, which only knows the values Xiaomi's
     * protocol reports; selecting [MoreSettingsTarget.HYPERQCY] sends that tap to this app's full
     * control set instead.
     */
    fun setSettingsTarget(context: Context, target: MoreSettingsTarget): Boolean {
        val current = ModuleSettingsStore.readLocal(context)
        val mirrored = ModuleSettingsStore.writeLocal(
            context,
            current.copy(moreSettingsTarget = target),
            pendingRemoteWrite = false,
        )
        HyperosServiceCatalog.packageNames.forEach { packageName ->
            BroadcastIdentity.send(
                context,
                ModuleContract.setSettingsTarget(packageName, target.name),
            )
        }
        return mirrored
    }

    /** Full mirrored settings, for callers that also change other fields. */
    fun settings(context: Context): ModuleSettings = ModuleSettingsStore.readLocal(context)
}
