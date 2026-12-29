package dev.hyperqcy.backup

import dev.hyperqcy.AppearanceStore
import dev.hyperqcy.FakePreferencesContext
import dev.hyperqcy.apps.AppProfileStore
import dev.hyperqcy.automation.SituationSettings
import dev.hyperqcy.eq.EqLibrary
import dev.hyperqcy.eq.SoundSettingsStore
import dev.hyperqcy.integration.IntegrationStore
import dev.hyperqcy.scenes.SceneStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FullBackupTest {
    private val phone = FakePreferencesContext().apply {
        file(AppearanceStore.PREFERENCES).values += mapOf("haptics" to true)
        file(IntegrationStore.PREFERENCES).values += mapOf(IntegrationStore.KEY_KEEP_CONNECTED to false)
        file("device_automation").values += mapOf(
            "AA:BB.sleep" to 45, "AA:BB.schedule" to true, "AA:BB.inside" to "ANC",
        )
        file("autoeq_profiles").values += mapOf("AA:BB" to "Şarkı\nikinci satır")
        file(EqLibrary.PREFERENCES).values += mapOf(EqLibrary.KEY_CURVES to "")
        file(AppProfileStore.PREFERENCES).values += mapOf(AppProfileStore.KEY_PROFILES to "a b c d e f")
        file(SoundSettingsStore.PREFERENCES).values += mapOf(
            "AA:BB.bass" to 3, "AA:BB.quiet" to true, "AA:BB.curve.ANC" to "Akşam · 1",
        )
        file(SceneStore.PREFERENCES).values += mapOf(SceneStore.KEY_SCENES to "")
        file(SituationSettings.PREFERENCES).values += mapOf("motion" to true, "call" to "TRANSPARENCY")
        file(SoundSettingsStore.BASE_PREFERENCES).values += mapOf("AA:BB" to "g;255;0,0,0,0,0,0,0,0,0,0")
        file("last_seen").values += mapOf("latitude" to "41.0")
    }
    private val names = listOf(
        AppearanceStore.PREFERENCES, IntegrationStore.PREFERENCES, "device_automation",
        "autoeq_profiles", EqLibrary.PREFERENCES, AppProfileStore.PREFERENCES,
        SoundSettingsStore.PREFERENCES, SceneStore.PREFERENCES, SituationSettings.PREFERENCES,
    )

    @Test
    fun `another phone gets every setting and loses its own`() {
        val other = FakePreferencesContext()
        other.file("device_automation").values["CC:DD.sleep"] = 5
        assertTrue(FullBackup.restore(other.context, FullBackup.export(phone.context)))
        names.filter { it != AppearanceStore.PREFERENCES }.forEach { name ->
            assertEquals(name, phone.file(name).values, other.file(name).values)
        }
    }

    @Test
    fun `the last place is not in the file`() {
        assertFalse("last_seen" in FullBackup.export(phone.context))
    }

    @Test
    fun `what the headset plays right now is not in the file`() {
        assertFalse(SoundSettingsStore.BASE_PREFERENCES in FullBackup.export(phone.context))
    }

    @Test
    fun `a file that is not a backup changes nothing`() {
        val before = phone.file("device_automation").values.toMap()
        for (text in listOf("", "hello", "HyperQCY backup 2\n", "<html>")) {
            assertFalse(FullBackup.restore(phone.context, text))
        }
        assertEquals(before, phone.file("device_automation").values)
    }

    @Test
    fun `values of the wrong type or range never reach the settings`() {
        val text = FullBackup.encode(
            listOf(
                BackupEntry("device_automation", "AA:BB.sleep", "soon"),
                BackupEntry("device_automation", "AA:BB.start", 5_000),
                BackupEntry("device_automation", "AA:BB.unknown", 1),
                BackupEntry("device_automation", "AA:BB.end", 60),
                BackupEntry(IntegrationStore.PREFERENCES, IntegrationStore.KEY_KEEP_CONNECTED, 1),
                BackupEntry(SoundSettingsStore.PREFERENCES, "AA:BB.bass", "loud"),
                BackupEntry(SoundSettingsStore.PREFERENCES, "AA:BB.curve.LOUD", "x"),
                BackupEntry(SituationSettings.PREFERENCES, "call", "LOUD"),
                BackupEntry(SituationSettings.PREFERENCES, "motion", 1),
                BackupEntry(SceneStore.PREFERENCES, SceneStore.KEY_SCENES, 1),
                BackupEntry("last_seen", "latitude", "1.0"),
            ),
        )
        val other = FakePreferencesContext()
        assertTrue(FullBackup.restore(other.context, text))
        assertEquals(mapOf<String, Any?>("AA:BB.end" to 60), other.file("device_automation").values)
        assertTrue(other.file(IntegrationStore.PREFERENCES).values.isEmpty())
        for (name in listOf(SoundSettingsStore.PREFERENCES, SituationSettings.PREFERENCES, SceneStore.PREFERENCES)) {
            assertTrue(name, other.file(name).values.isEmpty())
        }
        assertTrue(other.file("last_seen").values.isEmpty())
    }

    @Test
    fun `line ends and a byte order mark added on a computer do no harm`() {
        val entries = listOf(BackupEntry("a", "k", 3), BackupEntry("a", "empty", ""))
        val edited = "\uFEFF" + FullBackup.encode(entries).replace("\n", "\r\n")
        assertEquals(entries, FullBackup.decode(edited))
        assertNull(FullBackup.decode("x$edited"))
    }
}
