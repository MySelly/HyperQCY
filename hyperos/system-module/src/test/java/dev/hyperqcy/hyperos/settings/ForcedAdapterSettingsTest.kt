package dev.hyperqcy.hyperos.settings

import org.junit.Assert.*
import org.junit.Test

class ForcedAdapterSettingsTest {
    @Test
    fun defaultsStayAutomaticAndSelectionsAreScopedToOneAddress() {
        val original = ModuleSettings()
        assertTrue(original.forcedAdapterIds.isEmpty())
        val first = original.withForcedAdapter("aa:bb:cc:dd:ee:01", "qcy-h3-rcsp")
        val both = first.withForcedAdapter("AA:BB:CC:DD:EE:02", "qcy-crossky-c50s")
        assertEquals("qcy-h3-rcsp", both.forcedAdapterIds["AA:BB:CC:DD:EE:01"])
        assertEquals(mapOf("AA:BB:CC:DD:EE:02" to "qcy-crossky-c50s"),
            both.withForcedAdapter("AA:BB:CC:DD:EE:01", null).forcedAdapterIds)
        assertEquals(both.forcedAdapterIds, ForcedAdapterSettings.decode(ForcedAdapterSettings.encode(both.forcedAdapterIds)))
    }

    @Test
    fun malformedAndConflictingEntriesAreIgnoredWithoutChoosingAPrivateProtocol() {
        assertEquals(emptyMap<String, String>(), ForcedAdapterSettings.decode(setOf(
            "not-an-address=qcy-standard-gatt-family", "AA:BB:CC:DD:EE:01=", "AA:BB:CC:DD:EE:02=has spaces",
            "AA:BB:CC:DD:EE:03=first", "aa:bb:cc:dd:ee:03=second", "missing-separator",
        )))
    }
}
