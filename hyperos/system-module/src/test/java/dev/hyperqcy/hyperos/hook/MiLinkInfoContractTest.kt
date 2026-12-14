package dev.hyperqcy.hyperos.hook

import dev.hyperqcy.hyperos.integration.AdapterResolution
import dev.hyperqcy.hyperos.integration.AdapterSnapshot
import dev.hyperqcy.hyperos.integration.BatteryReading
import dev.hyperqcy.hyperos.integration.BatterySource
import dev.hyperqcy.hyperos.integration.EarbudBattery
import dev.hyperqcy.hyperos.integration.EarbudCapabilities
import dev.hyperqcy.hyperos.integration.EarbudState
import dev.hyperqcy.hyperos.integration.HeadsetFormFactor
import dev.hyperqcy.hyperos.integration.NoiseMode
import dev.hyperqcy.hyperos.integration.NoiseModeFeatureState
import dev.hyperqcy.hyperos.integration.TransportKind
import dev.hyperqcy.hyperos.integration.BatteryFeatureState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The additive info bundle published into MiLink's service properties. */
class MiLinkInfoContractTest {

    private fun adapter(
        capabilities: EarbudCapabilities = EarbudCapabilities(battery = true, noiseControl = true),
        noiseModes: Set<NoiseMode> = setOf(NoiseMode.ANC, NoiseMode.TRANSPARENCY),
    ) = AdapterSnapshot(
        id = "qcy-h3",
        displayName = "QCY H3",
        resolution = AdapterResolution.EXACT_MATCH,
        privateProtocolRequired = true,
        batterySource = BatterySource.PRIVATE_PROTOCOL,
        formFactor = HeadsetFormFactor.HEADPHONES,
        capabilities = capabilities,
        supportedNoiseModes = noiseModes,
        presentationId = null,
        transportKinds = setOf(TransportKind.GATT),
    )

    @Test
    fun `publishes device battery and noise details`() {
        val state = EarbudState(
            adapter = adapter(),
            deviceName = "QCY H3",
            address = "AA:BB:CC:DD:EE:FF",
            features = dev.hyperqcy.hyperos.integration.DeviceFeatureSnapshot()
                .update(
                    BatteryFeatureState(
                        EarbudBattery(
                            left = BatteryReading(80, false),
                            right = BatteryReading(70, true),
                            case = BatteryReading(null, false),
                            overall = BatteryReading(75, false),
                        ),
                    ),
                )
                .update(NoiseModeFeatureState(NoiseMode.ANC)),
        )

        val info = MiLinkInfoContract.info(state)

        assertEquals(MiLinkInfoContract.SCHEMA_VERSION, info[MiLinkInfoContract.SCHEMA_KEY])
        assertEquals("QCY H3", info[MiLinkInfoContract.DEVICE_NAME_KEY])
        assertEquals("qcy-h3", info[MiLinkInfoContract.MODEL_ID_KEY])
        assertEquals("HEADPHONES", info[MiLinkInfoContract.FORM_FACTOR_KEY])
        assertEquals(75, info[MiLinkInfoContract.BATTERY_OVERALL_KEY])
        assertEquals(80, info[MiLinkInfoContract.BATTERY_LEFT_KEY])
        assertEquals(70, info[MiLinkInfoContract.BATTERY_RIGHT_KEY])
        assertFalse(info.containsKey(MiLinkInfoContract.BATTERY_CASE_KEY))
        assertEquals(true, info[MiLinkInfoContract.CHARGING_KEY])
        assertEquals("ANC", info[MiLinkInfoContract.NOISE_MODE_KEY])
        assertTrue(
            (info[MiLinkInfoContract.SUPPORTED_NOISE_MODES_KEY] as Array<*>).toList()
                .containsAll(listOf("ANC", "TRANSPARENCY")),
        )
        assertTrue(
            (info[MiLinkInfoContract.TRANSPORT_KINDS_KEY] as Array<*>).contains("GATT"),
        )
        assertTrue((info[MiLinkInfoContract.CAPABILITIES_KEY] as Array<*>).contains("noise"))
        assertEquals(false, info[MiLinkInfoContract.CONNECTED_KEY])
    }

    @Test
    fun `unknown values are omitted instead of guessed`() {
        val info = MiLinkInfoContract.info(EarbudState())
        assertEquals(MiLinkInfoContract.SCHEMA_VERSION, info[MiLinkInfoContract.SCHEMA_KEY])
        assertFalse(info.containsKey(MiLinkInfoContract.DEVICE_NAME_KEY))
        assertFalse(info.containsKey(MiLinkInfoContract.BATTERY_OVERALL_KEY))
        assertFalse(info.containsKey(MiLinkInfoContract.NOISE_MODE_KEY))
        assertFalse(info.containsKey(MiLinkInfoContract.MODEL_ID_KEY))
        assertEquals(false, info[MiLinkInfoContract.HANDSHAKE_KEY])
    }
}
