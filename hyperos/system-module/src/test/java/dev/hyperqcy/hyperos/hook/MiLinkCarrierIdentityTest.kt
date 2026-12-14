package dev.hyperqcy.hyperos.hook

import dev.hyperqcy.hyperos.integration.MiLinkCardPresentationId
import dev.hyperqcy.hyperos.integration.QcyCrosskyC50sAdapter
import dev.hyperqcy.hyperos.integration.QcyH3Adapter
import dev.hyperqcy.hyperos.integration.QcyStandardGattAdapter
import dev.hyperqcy.hyperos.integration.StandardEarbudAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MiLinkCarrierIdentityTest {
    @Test
    fun mapsAllAdaptersOntoOnlyTheTwoStockFormCarriers() {
        assertEquals(
            MiLinkCarrierIdentity.TWS_DEVICE_ID,
            MiLinkCarrierIdentity.deviceId(StandardEarbudAdapter().snapshot()),
        )
        assertEquals(
            MiLinkCarrierIdentity.TWS_DEVICE_ID,
            MiLinkCarrierIdentity.deviceId(QcyStandardGattAdapter().snapshot()),
        )
        assertEquals(
            MiLinkCarrierIdentity.TWS_DEVICE_ID,
            MiLinkCarrierIdentity.deviceId(QcyCrosskyC50sAdapter().snapshot()),
        )
        assertEquals(
            MiLinkCarrierIdentity.HEADPHONES_DEVICE_ID,
            MiLinkCarrierIdentity.deviceId(QcyH3Adapter().snapshot()),
        )
    }

    @Test
    fun decodesOnlyVersionedNonBlankPresentationMetadata() {
        val id = MiLinkCardPresentationId("qcy-h3")

        assertEquals(
            id,
            MiLinkPresentationContract.decode(
                MiLinkPresentationContract.SCHEMA_VERSION,
                id.value,
            ),
        )
        assertNull(
            MiLinkPresentationContract.decode(
                MiLinkPresentationContract.SCHEMA_VERSION + 1,
                id.value,
            ),
        )
        assertNull(
            MiLinkPresentationContract.decode(
                MiLinkPresentationContract.SCHEMA_VERSION,
                "",
            ),
        )
        assertNull(
            MiLinkPresentationContract.decode(
                MiLinkPresentationContract.SCHEMA_VERSION,
                null,
            ),
        )
    }
}