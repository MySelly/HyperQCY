package dev.hyperqcy.hyperos.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlAppArbitrationTest {
    @Test
    fun adaptersDeclareOnlyTheirVendorControllerApplications() {
        assertEquals(
            listOf(ControlAppCatalog.qcy, ControlAppCatalog.qcyChina),
            QcyStandardGattAdapter().controlApps,
        )
        assertEquals(
            listOf(ControlAppCatalog.qcy, ControlAppCatalog.qcyChina),
            QcyH3Adapter().controlApps,
        )
        assertTrue(StandardEarbudAdapter().controlApps.isEmpty())
    }

    @Test
    fun activeOwnerPreservesAdapterDeclaredPriority() {
        val candidates = QcyStandardGattAdapter().controlApps

        assertEquals(
            candidates.first(),
            ControlAppCatalog.activeOwner(
                candidates,
                setOf(
                    ControlAppCatalog.qcyChina.packageName,
                    ControlAppCatalog.qcy.packageName,
                ),
            ),
        )
        assertNull(ControlAppCatalog.activeOwner(candidates, emptySet()))
    }

    @Test
    fun alternateControllersParticipateWithoutChangingExistingPriority() {
        val cases = listOf(
            QcyStandardGattAdapter().controlApps to ControlAppCatalog.qcyChina,
        )
        cases.forEach { (candidates, alternate) ->
            assertEquals(alternate, ControlAppCatalog.find(alternate.packageName))
            assertEquals(alternate, ControlAppCatalog.activeOwner(candidates, setOf(alternate.packageName)))
            assertEquals(
                candidates.first(),
                ControlAppCatalog.activeOwner(
                    candidates,
                    setOf(candidates.first().packageName, alternate.packageName),
                ),
            )
        }
        assertTrue(StandardEarbudAdapter().controlApps.isEmpty())
    }

    @Test
    fun externalOwnerProjectionKeepsIdentityButRemovesPrivateControls() {
        val original = QcyStandardGattAdapter().snapshot()

        val projection = original.standardIntegrationProjection()

        assertEquals(original.id, projection.id)
        assertEquals(original.formFactor, projection.formFactor)
        assertEquals(original.controlApps, projection.controlApps)
        assertFalse(projection.privateProtocolRequired)
        assertEquals(BatterySource.SYSTEM_AGGREGATE, projection.batterySource)
        assertTrue(projection.capabilities.battery)
        assertTrue(projection.capabilities.audioHandoff)
        assertFalse(projection.capabilities.noiseControl)
        assertTrue(projection.supportedNoiseModes.isEmpty())
        assertNull(projection.presentationId)
        assertTrue(projection.transportKinds.isEmpty())
    }

    @Test
    fun externalAppOwnershipRepresentsAReadyStandardIntegrationSession() {
        val owner = ControlAppCatalog.qcy
        val state = EarbudState(
            adapter = QcyStandardGattAdapter().snapshot().standardIntegrationProjection(),
            lifecycle = DeviceLifecycle(
                systemProfile = SystemProfileState.CONNECTED,
                privateTransport = PrivateTransportState.NOT_REQUIRED,
                protocolHandshake = ProtocolHandshakeState.NOT_REQUIRED,
                controlOwnership = ControlOwnership.EXTERNAL_APP,
                externalControlApp = owner,
            ),
        )

        assertTrue(state.connected)
        assertFalse(state.privateProtocolRequired)
        assertEquals(owner, state.lifecycle.externalControlApp)
    }
}