package dev.hyperqcy.hyperos.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateCapabilityGatingTest {
    @Test
    fun directlyMatchedPrivateModelsStartFromTheStandardProjection() {
        val candidates = listOf(
            QcyStandardGattAdapter(),
            QcyCrosskyC50sAdapter(),
            QcyH3Adapter(),
        )

        candidates.forEach { adapter ->
            val snapshot = adapter.snapshot()
            assertTrue(adapter.id, adapter.privateProtocolRequired)
            assertEquals(adapter.id, TransportReadiness.PROTOCOL_HANDSHAKE, adapter.transportReadiness)
            assertEquals(adapter.id, BatterySource.SYSTEM_AGGREGATE, snapshot.batterySource)
            assertTrue(adapter.id, snapshot.capabilities.battery)
            assertTrue(adapter.id, snapshot.capabilities.audioHandoff)
            assertFalse(adapter.id, snapshot.capabilities.noiseControl)
            assertFalse(adapter.id, snapshot.capabilities.windNoiseControl)
            assertTrue(adapter.id, snapshot.supportedNoiseModes.isEmpty())
            assertEquals(adapter.id, null, snapshot.presentationId)
            assertFalse(
                adapter.id,
                adapter.supportsControl(StandardControlRequest.SetNoiseMode(NoiseMode.ANC)),
            )
        }
    }

    @Test
    fun qcyStandardFamilyUnlocksBatteryOnlyFromAValidBatteryReport() {
        val adapter = QcyStandardGattAdapter()

        val result = adapter.receive(hex("FF 05 2F 03 D7 4C 40"))

        assertEquals(HandshakeResult.Ready, result.handshake)
        assertEquals(BatterySource.PRIVATE_PROTOCOL, adapter.snapshot().batterySource)
        assertEquals(87, adapter.runtimeState().battery.left.percent)
        assertEquals(76, adapter.runtimeState().battery.right.percent)
        assertEquals(64, adapter.runtimeState().battery.case.percent)
        assertFalse(adapter.snapshot().capabilities.noiseControl)
    }

    @Test
    fun qcyStandardFamilyUnlocksModesOnlyFromAValidModeReport() {
        val adapter = QcyStandardGattAdapter()

        val result = adapter.receive(hex("FF 03 0C 01 01"))

        assertEquals(HandshakeResult.Ready, result.handshake)
        assertTrue(adapter.snapshot().capabilities.noiseControl)
        assertEquals(NoiseMode.ANC, adapter.runtimeState().noiseMode)
        assertEquals(THREE_STATE_MODES, adapter.snapshot().supportedNoiseModes)
    }

    @Test
    fun qcyH3UnlocksSingleBatteryTelemetryFromItsStateReport() {
        val adapter = QcyH3Adapter()

        val result = adapter.receive(h3BatteryResponse())

        assertEquals(HandshakeResult.Ready, result.handshake)
        assertEquals(BatterySource.PRIVATE_PROTOCOL, adapter.snapshot().batterySource)
        assertEquals(72, adapter.runtimeState().battery.overall.percent)
        assertFalse(adapter.snapshot().capabilities.noiseControl)
    }

    private fun h3BatteryResponse(): ByteArray {
        // RCSP 0xC1 reply: status 0x04, then percent in payload[2].
        val payload = byteArrayOf(0x04, 0x00, 72, 0x00)
        val body = byteArrayOf(0x00) + payload
        return byteArrayOf(
            0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte(), 0xC0.toByte(), 0xC1.toByte(),
            0x00, body.size.toByte(),
        ) + body + byteArrayOf(0xEF.toByte())
    }

    private fun hex(value: String): ByteArray = value
        .trim()
        .split(Regex("\\s+"))
        .map { it.toInt(16).toByte() }
        .toByteArray()

    private companion object {
        val THREE_STATE_MODES = setOf(
            NoiseMode.ANC,
            NoiseMode.OFF,
            NoiseMode.TRANSPARENCY,
        )
    }
}