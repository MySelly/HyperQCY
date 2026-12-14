package dev.hyperqcy.hyperos.hook

import android.annotation.SuppressLint
import android.view.View
import dev.hyperqcy.hyperos.integration.ControlRequest
import dev.hyperqcy.hyperos.integration.EarbudState
import dev.hyperqcy.hyperos.integration.MiLinkCardPresentationId
import dev.hyperqcy.hyperos.integration.NoiseMode

/**
 * A model-specific, one-shot adaptation of MiLink's already-created native headset card.
 *
 * The common coordinator owns lifecycle only. Each concrete implementation owns its view
 * contract and must not perform Bluetooth I/O or poll state.
 */
internal interface MiLinkCardAdapter {
    val presentationId: MiLinkCardPresentationId

    /** Stock MiLink section required as the presentation's visual and sizing carrier. */
    val nativeSurface: MiLinkNativeCardSurface get() = MiLinkNativeCardSurface.NONE

    /** State projected only into the stock carrier while the concrete CardAdapter owns its UI. */
    fun nativeSurfaceNoiseMode(state: EarbudState): NoiseMode? = null

    /**
     * Projects a model-specific mode onto MiLink's native three-state controller.
     *
     * The projection is presentation behavior, not protocol behavior: adapters that render an
     * extra mode in a native slot own that slot mapping. The default keeps ANC-branch extensions
     * compatible with MiLink's stock state machine.
     */
    fun projectNativeNoiseMode(mode: NoiseMode?): NoiseMode? = when (mode) {
        NoiseMode.WIND -> NoiseMode.ANC
        else -> mode
    }

    fun bind(
        root: View,
        address: String,
        environment: MiLinkCardEnvironment,
    ): MiLinkCardBinding?
}

internal enum class MiLinkNativeCardSurface {
    NONE,
    ANC_THREE_STATE,
}

internal fun interface MiLinkCardBinding {
    fun render(state: EarbudState)

    /** Restores any host views replaced during [MiLinkCardAdapter.bind]. */
    fun unbind() = Unit
}

internal data class MiLinkCardEnvironment(
    val hostClassLoader: ClassLoader,
    val stateProvider: (String) -> EarbudState,
    val controlSender: (String, ControlRequest) -> Unit,
    /** Observe accepted state while a details window is open; returned callback unsubscribes. */
    val observeState: (String, (EarbudState) -> Unit) -> (() -> Unit),
)

/**
 * Single composition root for model-specific MiLink presentations.
 *
 * The lifecycle coordinator resolves opaque IDs through this registry and therefore never
 * imports concrete models or contains their view contracts.
 */
internal object MiLinkCardAdapterRegistry {
    // One brand-level presentation: it appends a HyperQCY detail section to the stock card and
    // leaves MiLink's own layout and controls in charge. Additional models can add entries here
    // without changing the coordinator.
    private val adapters: List<MiLinkCardAdapter> = listOf(QcyHeadsetCardAdapter)
    private val byId = adapters.associateBy(MiLinkCardAdapter::presentationId)

    fun resolve(id: MiLinkCardPresentationId): MiLinkCardAdapter? = byId[id]
}

@SuppressLint("DiscouragedApi")
internal fun View.findMiLinkView(name: String): View? {
    val id = resources.getIdentifier(name, "id", context.packageName)
        .takeIf { it != 0 }
        ?: resources.getIdentifier(name, "id", MILINK_PACKAGE)
    return id.takeIf { it != 0 }?.let(::findViewById)
}

/** Stable, non-obfuscated original MiLink item boundary. */
internal const val HOST_ANC_ITEM_CLASS =
    "com.miui.circulate.world.headset.ui.HeadsetControlAncItemView"
private const val MILINK_PACKAGE = "com.milink.service"
