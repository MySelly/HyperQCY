package dev.hyperqcy.hyperos.settings

import java.util.HashSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleSettingsTest {
    @Test
    fun vendorApplicationIntegrationIsOptIn() {
        val defaults = ModuleSettings()

        // The card destination defaults to HyperQCY, not to the vendor app and not to
        // Xiaomi's Bluetooth page, which only shows battery and media volume.
        assertEquals(MoreSettingsTarget.HYPERQCY, defaults.moreSettingsTarget)
        assertFalse(defaults.yieldToVendorControlApp)
        assertTrue(defaults.disabledAdapterIds.isEmpty())
    }

    @Test
    fun connectionPresentationDefaultsToSystemHintAndPreservesExistingSelections() {
        assertEquals(HeadsetConnectionPresentation.SYSTEM_HINT, ModuleSettings().headsetConnectionPresentation)
        assertFalse(ModuleSettings().headsetDetailNotification)
        assertEquals(HeadsetConnectionPresentation.SYSTEM_HINT, HeadsetConnectionPresentation.fromStoredValue(null))
        assertEquals(HeadsetConnectionPresentation.SYSTEM_HINT, HeadsetConnectionPresentation.fromStoredValue("unknown"))
        for (stored in listOf("OFF", "SYSTEM_HINT", "BATTERY_POPUP", "SMART")) {
            assertEquals(stored, HeadsetConnectionPresentation.fromStoredValue(stored).name)
        }
    }

    @Test
    fun moreSettingsTargetRejectsUnknownStoredValues() {
        assertEquals(
            MoreSettingsTarget.VENDOR_APP,
            MoreSettingsTarget.fromStoredValue("VENDOR_APP"),
        )
        assertEquals(null, MoreSettingsTarget.fromStoredValue("vendor"))
        assertEquals(null, MoreSettingsTarget.fromStoredValue(null))
    }

    @Test
    fun legacyHyperEarsStoredValueKeepsTheExistingSelection() {
        // "HYPEREARS" was this entry's name before the HyperEars heritage was dropped. An
        // install that already chose it must keep opening the app's own settings, not fall
        // back to system settings.
        assertEquals(MoreSettingsTarget.HYPERQCY, MoreSettingsTarget.fromStoredValue("HYPEREARS"))
        assertEquals(
            MoreSettingsTarget.HYPERQCY,
            resolveMoreSettingsTarget(storedValue = "HYPEREARS", legacyPreferVendorApp = false),
        )
        // A rewrite stores the current name, so the legacy alias ages out on the next save.
        assertEquals("HYPERQCY", MoreSettingsTarget.fromStoredValue("HYPEREARS")?.name)
    }

    @Test
    fun legacyVendorBooleanMigratesToTheClosestNavigationTarget() {
        assertEquals(
            MoreSettingsTarget.VENDOR_APP,
            resolveMoreSettingsTarget(storedValue = null, legacyPreferVendorApp = true),
        )
        // The legacy boolean was explicitly false, so the old system-settings behavior stays.
        assertEquals(
            MoreSettingsTarget.SYSTEM_SETTINGS,
            resolveMoreSettingsTarget(storedValue = null, legacyPreferVendorApp = false),
        )
        // A fresh install has no legacy value at all and starts on HyperQCY.
        assertEquals(
            MoreSettingsTarget.HYPERQCY,
            resolveMoreSettingsTarget(storedValue = null, legacyPreferVendorApp = null),
        )
        assertEquals(
            MoreSettingsTarget.HYPERQCY,
            resolveMoreSettingsTarget(
                storedValue = "HYPERQCY",
                legacyPreferVendorApp = true,
            ),
        )
    }

    @Test
    fun remotePreferenceSetsAlwaysUseAPlatformCollection() {
        val empty = emptySet<String>().toRemotePreferencesSet()
        val populated = setOf("qcy-standard-gatt-family", "qcy-crossky-c50s").toRemotePreferencesSet()

        assertEquals(HashSet::class.java, empty.javaClass)
        assertEquals(HashSet::class.java, populated.javaClass)
        assertTrue(empty.isEmpty())
        assertEquals(setOf("qcy-standard-gatt-family", "qcy-crossky-c50s"), populated)
    }
}
