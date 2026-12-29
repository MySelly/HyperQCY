package dev.hyperqcy.eq

import dev.hyperqcy.FakePreferencesContext
import dev.hyperqcy.protocol.SharedEq
import dev.hyperqcy.protocol.SharedEqBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EqLibraryTest {
    private val fake = FakePreferencesContext()
    private val library = EqLibrary(fake.context)

    private fun curve(gain: Int) = SharedEq(
        model = "QCY H3S",
        bands = listOf(SharedEqBand(100, gain), SharedEqBand(1_000, -gain, qHundredths = 140)),
    )

    @Test
    fun `a saved curve is there after a restart`() {
        library.save("Akşam · 1", curve(300))
        assertEquals(library.curves.value, EqLibrary(fake.context).curves.value)
        assertEquals(curve(300).bands, EqLibrary(fake.context).find("akşam · 1")?.shared?.bands)
    }

    @Test
    fun `the same name replaces the curve in place`() {
        library.save("Bass", curve(100))
        library.save("Voice", curve(200))
        library.save(" bass ", curve(300))
        assertEquals(listOf("bass", "Voice"), library.curves.value.map { it.name })
        assertEquals(300, library.find("Bass")?.shared?.bands?.first()?.gainCentiDb)
    }

    @Test
    fun `names are one short line and never empty`() {
        library.save("  \n ", curve(1))
        assertTrue(library.curves.value.isEmpty())
        assertEquals("Late night", cleanCurveName("  Late\n night "))
        assertEquals(MAX_CURVE_NAME, cleanCurveName("x".repeat(90)).length)
    }

    @Test
    fun `the oldest curve goes when the library is full`() {
        repeat(EqLibrary.MAX_CURVES + 1) { library.save("Curve $it", curve(it)) }
        assertEquals(EqLibrary.MAX_CURVES, library.curves.value.size)
        assertNull(library.find("Curve 0"))
    }

    @Test
    fun `a damaged line does not lose the others`() {
        library.save("One", curve(100))
        library.save("Two", curve(200))
        val prefs = fake.file(EqLibrary.PREFERENCES)
        val lines = (prefs.values[EqLibrary.KEY_CURVES] as String).lines()
        prefs.values[EqLibrary.KEY_CURVES] = listOf(lines[0], "%%% broken", "", lines[1]).joinToString("\n")
        library.reload()
        assertEquals(listOf("One", "Two"), library.curves.value.map { it.name })
    }

    @Test
    fun `delete removes only that curve`() {
        library.save("One", curve(100))
        library.save("Two", curve(200))
        library.delete("ONE")
        assertEquals(listOf("Two"), library.curves.value.map { it.name })
    }
}
