package dev.hyperqcy.hyperos.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HyperosServiceCatalogTest {

    @Test
    fun catalogCoversTheThreeHookedSystemProcesses() {
        assertEquals(
            listOf("com.android.bluetooth", "com.xiaomi.bluetooth", "com.milink.service"),
            HyperosServiceCatalog.packageNames,
        )
    }

    @Test
    fun everySpecResolvesBackToItself() {
        HyperosServiceCatalog.all.forEach { spec ->
            assertEquals(spec, HyperosServiceCatalog.find(spec.packageName))
        }
    }

    @Test
    fun unknownPackagesAreNotRestartable() {
        assertNull(HyperosServiceCatalog.find("com.example.app"))
        assertNull(HyperosServiceCatalog.find(null))
        assertEquals("com.example.app", HyperosServiceCatalog.displayName("com.example.app"))
    }

    @Test
    fun displayNamesAreTheOnesShownToTheUser() {
        assertEquals("Bluetooth", HyperosServiceCatalog.displayName("com.android.bluetooth"))
        assertEquals("Xiaomi Bluetooth", HyperosServiceCatalog.displayName("com.xiaomi.bluetooth"))
        assertEquals("MiLink", HyperosServiceCatalog.displayName("com.milink.service"))
    }
}
