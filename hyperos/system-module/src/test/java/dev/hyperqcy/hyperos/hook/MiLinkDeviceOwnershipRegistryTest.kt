package dev.hyperqcy.hyperos.hook

import dev.hyperqcy.hyperos.hook.MiLinkDeviceOwnershipRegistry.Owner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiLinkDeviceOwnershipRegistryTest {
    @Test
    fun positiveNativeAdmissionAlwaysClaimsSystemOwnership() {
        val registry = MiLinkDeviceOwnershipRegistry()

        val first = registry.observeNativeAdmission(ADDRESS, 1, true)
        val repeated = registry.observeNativeAdmission(ADDRESS.lowercase(), true, true)

        assertEquals(Owner.SYSTEM, first.owner)
        assertTrue(first.systemOwnershipNewlyClaimed)
        assertFalse(first.moduleOwnershipNewlyClaimed)
        assertEquals(Owner.SYSTEM, repeated.owner)
        assertFalse(repeated.systemOwnershipNewlyClaimed)
        assertFalse(registry.isModuleOwned(ADDRESS))
    }

    @Test
    fun nativeRejectionAllowsAnActiveHyperQCYCandidateToSupplementMiLink() {
        val registry = MiLinkDeviceOwnershipRegistry()

        val decision = registry.observeNativeAdmission(ADDRESS, 0, true)

        assertEquals(Owner.HYPERQCY, decision.owner)
        assertTrue(registry.isModuleOwned(ADDRESS))
        assertFalse(decision.systemOwnershipNewlyClaimed)
        assertTrue(decision.moduleOwnershipNewlyClaimed)
    }

    @Test
    fun systemOwnershipCannotBeDowngradedByALaterNativeRejection() {
        val registry = MiLinkDeviceOwnershipRegistry()
        registry.observeNativeAdmission(ADDRESS, true, false)

        val decision = registry.observeNativeAdmission(ADDRESS, false, true)

        assertEquals(Owner.SYSTEM, decision.owner)
        assertFalse(decision.systemOwnershipNewlyClaimed)
    }

    @Test
    fun laterAuthoritativeNativeAcceptancePromotesAProvisionalHyperQCYOwner() {
        val registry = MiLinkDeviceOwnershipRegistry()
        registry.observeNativeAdmission(ADDRESS, 0, true)

        val accepted = registry.observeNativeAdmission(ADDRESS, 1, true)

        assertEquals(Owner.SYSTEM, accepted.owner)
        assertTrue(accepted.systemOwnershipNewlyClaimed)
        assertFalse(accepted.moduleOwnershipNewlyClaimed)
    }

    @Test
    fun sharedSystemClaimOverridesAProcessLocalCandidate() {
        val registry = MiLinkDeviceOwnershipRegistry()
        registry.observeNativeAdmission(ADDRESS, 0, true)

        assertTrue(registry.claimSystemOwnership(ADDRESS.lowercase()))
        assertEquals(Owner.SYSTEM, registry.owner(ADDRESS))
        assertFalse(registry.claimSystemOwnership(ADDRESS))
    }

    @Test
    fun unsupportedReturnShapesAreNotTreatedAsNativeAcceptance() {
        assertTrue(MiLinkDeviceOwnershipRegistry.isNativeAdmissionAccepted(1))
        assertTrue(MiLinkDeviceOwnershipRegistry.isNativeAdmissionAccepted(true))
        assertFalse(MiLinkDeviceOwnershipRegistry.isNativeAdmissionAccepted(0))
        assertFalse(MiLinkDeviceOwnershipRegistry.isNativeAdmissionAccepted(-1))
        assertFalse(MiLinkDeviceOwnershipRegistry.isNativeAdmissionAccepted(false))
        assertFalse(MiLinkDeviceOwnershipRegistry.isNativeAdmissionAccepted(null))
        assertFalse(MiLinkDeviceOwnershipRegistry.isNativeAdmissionAccepted("1"))
    }

    @Test
    fun serviceErrorsNeverBecomeSystemOwnershipOrAuthorizeNewPresentation() {
        // Verified MxBluetoothService results: invalid parameter, Bluetooth off, not bound, IPC error.
        listOf<Any?>(2, 3, 4, -1, null, "0").forEach { result ->
            val registry = MiLinkDeviceOwnershipRegistry()
            assertEquals(Owner.UNKNOWN, registry.observeNativeAdmission(ADDRESS, result, true).owner)
            assertFalse(MiLinkDeviceOwnershipRegistry.isNativeAdmissionAccepted(result))
            assertFalse(MiLinkDeviceOwnershipRegistry.isNativeAdmissionRejected(result))
        }
    }

    private companion object {
        const val ADDRESS = "AA:BB:CC:DD:EE:FF"
    }
}
