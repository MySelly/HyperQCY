package dev.hyperqcy.hyperos.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EarbudAdapterHierarchyTest {
    @Test
    fun registryCreatesOneIndependentAdapterAggregatePerPhysicalSession() {
        val identity = identity("QCY Crossky C50S", standard = true)
        val first = requireNotNull(EarbudAdapterRegistry.resolve(identity))
        val second = requireNotNull(EarbudAdapterRegistry.resolve(identity))

        assertTrue(first is QcyCrosskyC50sAdapter)
        assertTrue(second is QcyCrosskyC50sAdapter)
        assertNotSame(first, second)
        assertNotSame(first.protocolSession, second.protocolSession)
        assertEquals(AdapterResolution.EXACT_MATCH, first.snapshot().resolution)
    }

    @Test
    fun registryOrdersExactThenFamilyThenStandardAdapters() {
        assertTrue(resolve("QCY Crossky C50S", standard = true) is QcyCrosskyC50sAdapter)
        assertTrue(resolve("QYCC50S", standard = true) is QcyCrosskyC50sAdapter)
        assertTrue(resolve("QCY H3", standard = true) is QcyH3Adapter)
        assertTrue(resolve("QCY HT07", standard = true) is QcyStandardGattAdapter)
        assertTrue(resolve("crossky future", standard = true) is QcyStandardGattAdapter)
        assertTrue(resolve("Unknown headset", standard = true) is StandardEarbudAdapter)
    }

    @Test
    fun registryExposesOneStableGroupForEveryAdapter() {
        val adapters = EarbudAdapterRegistry.adapters
        val groups = EarbudAdapterRegistry.groups
        val descriptors = groups.flatMap(EarbudAdapterGroup::adapters)

        assertEquals(groups.size, groups.map { it.id }.distinct().size)
        assertEquals(adapters.map(EarbudAdapter::id).toSet(), descriptors.map { it.id }.toSet())
        groups.filterNot { it.id == "standard" }.forEach { group ->
            assertTrue(
                "${group.id} must not expose vendor fallbacks as standard adapters",
                group.adapters.none { it.kind == EarbudAdapterKind.STANDARD },
            )
        }
        assertEquals(
            listOf(StandardEarbudAdapter.ID),
            groups.single { it.id == "standard" }.adapters.map { it.id },
        )
    }

    @Test
    fun disabledExactAdapterFallsThroughToItsFamilyAdapter() {
        val adapter = EarbudAdapterRegistry.resolve(
            identity = identity("QCY Crossky C50S", standard = true),
            disabledAdapterIds = setOf(QcyCrosskyC50sAdapter.ID),
        )

        assertEquals(QcyStandardGattAdapter.ID, adapter?.id)
    }

    @Test
    fun disablingExactAndFamilyAdaptersFallsThroughToStandard() {
        val adapter = EarbudAdapterRegistry.resolve(
            identity = identity("QCY Crossky C50S", standard = true),
            disabledAdapterIds = setOf(QcyCrosskyC50sAdapter.ID, QcyStandardGattAdapter.ID),
        )

        assertEquals(StandardEarbudAdapter.ID, adapter?.id)
    }

    @Test
    fun disablingTheStandardAdapterCanExcludeTheGenericFallback() {
        assertNull(
            EarbudAdapterRegistry.resolve(
                identity = identity("Unknown headset", standard = true),
                disabledAdapterIds = setOf(StandardEarbudAdapter.ID),
            ),
        )
    }

    @Test
    fun everyPrivateAdapterStartsWithTheSystemBatteryFallback() {
        EarbudAdapterRegistry.adapters
            .filter(EarbudAdapter::privateProtocolRequired)
            .forEach { adapter ->
                val snapshot = adapter.snapshot()
                assertTrue("${adapter.id} must expose aggregate battery", snapshot.capabilities.battery)
                assertEquals(
                    "${adapter.id} must keep system battery before private evidence",
                    BatterySource.SYSTEM_AGGREGATE,
                    snapshot.batterySource,
                )
            }
    }

    @Test
    fun appleIdentitiesAreReservedBeforeTheStandardFallback() {
        assertNull(
            EarbudAdapterRegistry.resolve(
                EarbudIdentity(deviceName = "小明的 AirPods Pro", standardHeadset = true),
            ),
        )
        assertNull(
            EarbudAdapterRegistry.resolve(
                EarbudIdentity(
                    deviceName = "Renamed headset",
                    standardHeadset = true,
                    serviceUuids = setOf("74ec2172-0bad-4d01-8f77-997b2be0722a"),
                ),
            ),
        )
    }

    @Test
    fun unconfirmedFamilyKeepsSystemBatteryWithoutPublishingPrivateNoiseControls() {
        val family = QcyStandardGattAdapter()
        val exact = QcyH3Adapter()

        assertTrue(family.snapshot().capabilities.battery)
        assertEquals(BatterySource.SYSTEM_AGGREGATE, family.snapshot().batterySource)
        assertFalse(family.snapshot().capabilities.noiseControl)
        assertTrue(family.snapshot().supportedNoiseModes.isEmpty())
        assertTrue(exact.snapshot().capabilities.battery)
        assertEquals(BatterySource.SYSTEM_AGGREGATE, exact.snapshot().batterySource)
        assertFalse(exact.snapshot().capabilities.noiseControl)
        assertTrue(exact.snapshot().supportedNoiseModes.isEmpty())
    }

    @Test
    fun standardAdapterProjectsSystemBatteryWithoutInventingCaseTelemetry() {
        val adapter = StandardEarbudAdapter()

        assertTrue(adapter.onSystemBatteryChanged(73))
        assertEquals(73, adapter.runtimeState().battery.left.percent)
        assertEquals(73, adapter.runtimeState().battery.right.percent)
        assertEquals(null, adapter.runtimeState().battery.case.percent)
        assertFalse(adapter.privateProtocolRequired)
    }

    @Test
    fun capabilityEvidenceAloneDoesNotReplaceTheCurrentBatterySource() {
        val adapter = TestQcyFamilyAdapter()

        assertEquals(BatterySource.SYSTEM_AGGREGATE, adapter.snapshot().batterySource)
        assertFalse(adapter.snapshot().capabilities.noiseControl)
        assertEquals(null, adapter.snapshot().presentationId)

        val result = adapter.confirm(
            battery = true,
            noiseModes = setOf(
                NoiseMode.ANC,
                NoiseMode.OFF,
                NoiseMode.TRANSPARENCY,
            ),
        )

        assertEquals(null, result)
        assertEquals(BatterySource.SYSTEM_AGGREGATE, adapter.snapshot().batterySource)
        assertTrue(adapter.snapshot().capabilities.noiseControl)
        assertFalse(adapter.snapshot().capabilities.windNoiseControl)
        assertEquals(expectedPresentationId(), adapter.snapshot().presentationId)
    }

    /** The brand-level card appears only once protocol evidence confirms the session. */
    private fun expectedPresentationId(): MiLinkCardPresentationId =
        MiLinkCardPresentationId(QcyEarbudAdapter.MILINK_CARD_PRESENTATION_ID)

    private fun resolve(name: String, standard: Boolean = false): EarbudAdapter =
        requireNotNull(EarbudAdapterRegistry.resolve(identity(name, standard)))

    private fun identity(name: String, standard: Boolean = false): EarbudIdentity =
        EarbudIdentity(
            deviceName = name,
            standardHeadset = standard,
        )

    private class TestQcyFamilyAdapter : QcyStandardGattAdapter() {
        fun confirm(battery: Boolean, noiseModes: Set<NoiseMode>): HandshakeResult? =
            onCapabilitiesIdentified(battery, noiseModes)
    }
}