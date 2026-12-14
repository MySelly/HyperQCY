package dev.hyperqcy.hyperos.bridge

import android.content.Context
import android.content.Intent
import dev.hyperqcy.hyperos.settings.HeadsetConnectionPresentation
import dev.hyperqcy.hyperos.settings.MoreSettingsTarget
import dev.hyperqcy.hyperos.settings.ModuleSettingsRuntime

/**
 * Presentation changes sent by the app to a hooked process.
 *
 * Only a hooked process can write libxposed RemotePreferences, so the app sends the new value
 * here and the process stores it; every other process observes the change through the same
 * remote store. The sender must be the companion app, verified by the platform identity.
 */
internal object ModuleSettingsCommands {
    /** @return true when the change was stored. */
    fun handle(
        context: Context,
        senderPackage: String?,
        senderUid: Int,
        intent: Intent,
    ): Boolean {
        val value = with(ModuleContract) { intent.readPresentation() } ?: return false
        if (!BroadcastIdentity.accepts(
                context,
                senderPackage,
                senderUid,
                ModuleContract.MODULE_PACKAGE,
            )
        ) {
            return false
        }
        val presentation = HeadsetConnectionPresentation.entries
            .firstOrNull { it.name == value } ?: return false
        return ModuleSettingsRuntime.update { settings ->
            settings.copy(headsetConnectionPresentation = presentation)
        }
    }

    /** @return true when the change was stored. */
    fun handleSettingsTarget(
        context: Context,
        senderPackage: String?,
        senderUid: Int,
        intent: Intent,
    ): Boolean {
        val value = with(ModuleContract) { intent.readSettingsTarget() } ?: return false
        if (!BroadcastIdentity.accepts(
                context,
                senderPackage,
                senderUid,
                ModuleContract.MODULE_PACKAGE,
            )
        ) {
            return false
        }
        val target = MoreSettingsTarget.entries
            .firstOrNull { it.name == value } ?: return false
        return ModuleSettingsRuntime.update { settings ->
            settings.copy(moreSettingsTarget = target)
        }
    }
}
