package dev.hyperqcy.monitor

import dev.hyperqcy.FakePreferencesContext
import dev.hyperqcy.apps.AppProfile
import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.designsystem.i18n.translate
import dev.hyperqcy.protocol.BatteryStatus
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.ui.pages.summary
import dev.hyperqcy.ui.pages.wearText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The composed texts of the notification, the widget and the new pages, in both languages. */
class HeadsetSnapshotTest {
    private fun turkish(text: String?) = translate(text.orEmpty(), UiLanguage.Turkish, "en")

    private val earbuds = BatteryStatus(80, 75, 40, false, false, false)

    @Test
    fun `the battery line names every part that reported`() {
        assertEquals("Sol %80 · Sağ %75 · Kutu %40", turkish(HeadsetSnapshot(battery = earbuds).batteryLine()))
        val headband = BatteryStatus(60, 60, 0, false, false, false, isAggregate = true)
        assertEquals("Pil %60", turkish(HeadsetSnapshot(battery = headband).batteryLine()))
        val none = BatteryStatus(0, 0, 0, false, false, false)
        assertNull(HeadsetSnapshot(battery = none).batteryLine())
        assertNull(HeadsetSnapshot().batteryLine())
    }

    @Test
    fun `the time left is rounded down`() {
        assertEquals("About 3 h 20 min left", remainingText(209))
        assertEquals("Yaklaşık 3 sa 20 dk kaldı", turkish(remainingText(209)))
        assertEquals("Yaklaşık 2 sa kaldı", turkish(remainingText(120)))
        assertEquals("Yaklaşık 50 dk kaldı", turkish(remainingText(59)))
        assertEquals("10 dakikadan az kaldı", turkish(remainingText(9)))
    }

    @Test
    fun `one button steps through every noise mode`() {
        val seen = generateSequence(NoiseMode.OFF, ::nextNoiseMode).take(4).toList()
        assertEquals(NoiseMode.entries.toSet(), seen.toSet())
        assertEquals(NoiseMode.OFF, seen.last())
    }

    @Test
    fun `a stored snapshot is never connected`() {
        val context = FakePreferencesContext().context
        SnapshotStore.write(context, HeadsetSnapshot("H3S", connected = true, battery = earbuds))
        val read = SnapshotStore.read(context)
        assertFalse(read.connected)
        assertEquals("H3S", read.name)
        assertEquals(earbuds, read.battery)
    }

    @Test
    fun `wear and profile summaries are translated`() {
        assertEquals("Şarj, ilk aya göre %12 daha kısa dayanıyor", turkish(wearText(-12)))
        assertEquals("Şarj, ilk aya göre %7 daha uzun dayanıyor", turkish(wearText(7)))
        assertEquals("Şarj, ilk aydaki kadar dayanıyor", turkish(wearText(-4)))
        assertEquals("Henüz bir şey değiştirmiyor", turkish(AppProfile("a", "A").summary()))
        assertEquals(
            "Gürültü engelleme · Oyun modu açık · Akşam",
            turkish(AppProfile("a", "A", NoiseMode.ANC, true, "Akşam").summary()),
        )
    }
}
