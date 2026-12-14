package dev.hyperqcy.hyperos.hook

import android.view.View
import dev.hyperqcy.hyperos.integration.MiLinkCardPresentationId
import dev.hyperqcy.hyperos.integration.NoiseMode
import dev.hyperqcy.hyperos.integration.QcyEarbudAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class MiLinkCardAdapterRegistryTest {
    @Test
    fun defaultExtendedModeRemainsInTheNativeAncBranch() {
        assertEquals(
            NoiseMode.ANC,
            bareAdapter.projectNativeNoiseMode(NoiseMode.WIND),
        )
    }

    @Test
    fun registryResolvesTheQcyPresentationOnly() {
        assertSame(
            QcyHeadsetCardAdapter,
            MiLinkCardAdapterRegistry.resolve(
                MiLinkCardPresentationId(QcyEarbudAdapter.MILINK_CARD_PRESENTATION_ID),
            ),
        )
        assertNull(MiLinkCardAdapterRegistry.resolve(MiLinkCardPresentationId("unknown-model")))
    }

    private val bareAdapter = object : MiLinkCardAdapter {
        override val presentationId: MiLinkCardPresentationId = MiLinkCardPresentationId("bare")

        override fun bind(
            root: View,
            address: String,
            environment: MiLinkCardEnvironment,
        ): MiLinkCardBinding? = null
    }
}