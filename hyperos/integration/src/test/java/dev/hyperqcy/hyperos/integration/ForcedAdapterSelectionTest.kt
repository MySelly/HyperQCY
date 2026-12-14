package dev.hyperqcy.hyperos.integration

import dev.hyperqcy.hyperos.protocol.qcy.QcyWireCodec
import org.junit.Assert.*
import org.junit.Test

class ForcedAdapterSelectionTest {
    private val foreign = EarbudIdentity(
        deviceName = "OnePlus Buds 4", deviceAddress = "02:00:00:00:00:01", standardHeadset = true,
    )

    @Test
    fun compatibleQcyResponsesUnlockControlsAfterBypassingOnlyNameMatching() {
        assertEquals(StandardEarbudAdapter.ID, EarbudAdapterRegistry.forIntegration(foreign)?.id)
        val adapter = requireNotNull(EarbudAdapterRegistry.forIntegration(foreign,
            forcedAdapterId = QcyStandardGattAdapter.ID))
        assertFalse(adapter.matches(foreign))
        assertEquals(QcyStandardGattAdapter.ID, adapter.id)
        val request = StandardControlRequest.SetNoiseMode(NoiseMode.ANC)
        assertFalse(adapter.executeControl(request).accepted)
        assertTrue(adapter.beginHandshake().commands.any { it.contentEquals(QcyWireCodec.queryBattery) })

        val handshake = adapter.receive(hex("FF 05 2F 03 D7 4C 40"))
        assertEquals(HandshakeResult.Ready, handshake.handshake)
        assertEquals(BatterySource.PRIVATE_PROTOCOL, adapter.snapshot().batterySource)
        assertFalse(adapter.snapshot().capabilities.noiseControl)
        assertFalse(adapter.executeControl(request).accepted)

        val result = adapter.receive(hex("FF 03 0C 01 01"))
        assertTrue(result.stateChanged)
        assertTrue(adapter.snapshot().capabilities.noiseControl)
        assertEquals(
            QcyWireCodec.setNoiseMode(QcyWireCodec.NoiseMode.ANC).toList(),
            adapter.executeControl(request).commands.single().toList(),
        )
    }

    @Test
    fun incompatibleBytesDoNotGrantPrivateControls() {
        val adapter = requireNotNull(EarbudAdapterRegistry.forIntegration(foreign,
            forcedAdapterId = QcyStandardGattAdapter.ID))
        adapter.beginHandshake()
        adapter.receive(byteArrayOf(0x13, 0x37, 0x00, 0x01))
        assertFalse(adapter.snapshot().capabilities.noiseControl)
        assertEquals(BatterySource.SYSTEM_AGGREGATE, adapter.snapshot().batterySource)
        assertFalse(adapter.executeControl(StandardControlRequest.SetNoiseMode(NoiseMode.ANC)).accepted)
    }

    @Test
    fun forcedSelectionPreservesPlatformProtectionAndDisabledFallback() {
        assertNull(EarbudAdapterRegistry.forIntegration(foreign.copy(nativeSystemEarbud = true),
            forcedAdapterId = QcyStandardGattAdapter.ID))
        assertNull(EarbudAdapterRegistry.forIntegration(foreign.copy(deviceName = "AirPods Pro"),
            forcedAdapterId = QcyStandardGattAdapter.ID))
        assertNull(EarbudAdapterRegistry.forIntegration(foreign.copy(standardHeadset = false),
            forcedAdapterId = QcyStandardGattAdapter.ID))
        assertEquals(StandardEarbudAdapter.ID, EarbudAdapterRegistry.forIntegration(foreign,
            disabledAdapterIds = setOf(QcyStandardGattAdapter.ID), forcedAdapterId = QcyStandardGattAdapter.ID)?.id)
        assertNull(EarbudAdapterRegistry.forIntegration(foreign,
            disabledAdapterIds = setOf(QcyStandardGattAdapter.ID, StandardEarbudAdapter.ID),
            forcedAdapterId = QcyStandardGattAdapter.ID))
        assertEquals(StandardEarbudAdapter.ID, EarbudAdapterRegistry.forIntegration(foreign,
            forcedAdapterId = "removed-adapter")?.id)
    }

    @Test
    fun allOfferedEntriesStartLockedAndUseIndependentInstances() {
        EarbudAdapterRegistry.probeGroups.flatMap { it.adapters }.forEach { entry ->
            val first = requireNotNull(EarbudAdapterRegistry.forIntegration(foreign, forcedAdapterId = entry.id))
            val second = requireNotNull(EarbudAdapterRegistry.forIntegration(foreign, forcedAdapterId = entry.id))
            assertEquals(entry.id, first.id)
            assertNotSame(first, second)
            if (first.privateProtocolRequired) {
                assertFalse(entry.id, first.snapshot().capabilities.noiseControl)
                assertEquals(entry.id, BatterySource.SYSTEM_AGGREGATE, first.snapshot().batterySource)
                assertEquals(entry.id, null, first.snapshot().presentationId)
            }
        }
    }

    private fun hex(value: String): ByteArray = value
        .trim()
        .split(Regex("\\s+"))
        .map { it.toInt(16).toByte() }
        .toByteArray()
}