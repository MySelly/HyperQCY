package dev.hyperqcy

import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.designsystem.i18n.translate
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslateTest {
    private fun turkish(text: String) = translate(text, UiLanguage.Turkish, "en")

    @Test
    fun `whole literals come from the table`() {
        assertEquals("Gürültü engelleme", turkish("Noise cancellation"))
    }

    @Test
    fun `numbers keep their value and order`() {
        assertEquals("12 cihaz", turkish("12 devices"))
        assertEquals("Zamanlama 22:00–07:30", turkish("Schedule 22:00–07:30"))
        assertEquals("Sol %80", turkish("Left 80%"))
    }

    @Test
    fun `a literal with digits wins over the number template`() {
        assertEquals("15 dk", turkish("15 min"))
        assertEquals("10 bant grafik", turkish("10-band graphic"))
    }

    @Test
    fun `a name inside a phrase is left alone`() {
        assertEquals("Pixel 9 silinsin mi?", turkish("Delete Pixel 9?"))
    }

    @Test
    fun `every part of a composed summary is translated`() {
        assertEquals("İç mekân · Seviye 2", turkish("Indoor · Level 2"))
        assertEquals("Kayıtlı: Gürültü engelleme · Bas", turkish("Saved: Noise cancellation · Bass"))
    }

    @Test
    fun `unknown text and unknown parts stay as they are`() {
        assertEquals("QCY H3S", turkish("QCY H3S"))
        assertEquals("AA:BB:CC:11:22:33 · RSSI -60", turkish("AA:BB:CC:11:22:33 · RSSI -60"))
    }

    @Test
    fun `english is never touched and system follows the device`() {
        assertEquals("3 devices", translate("3 devices", UiLanguage.English, "tr"))
        assertEquals("3 cihaz", translate("3 devices", UiLanguage.System, "tr"))
        assertEquals("3 devices", translate("3 devices", UiLanguage.System, "de"))
    }
}
