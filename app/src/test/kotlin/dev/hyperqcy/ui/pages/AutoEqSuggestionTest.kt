package dev.hyperqcy.ui.pages

import dev.hyperqcy.autoEqLimitDbFor
import dev.hyperqcy.protocol.autoeq.QcyAutoEqProfiles
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoEqSuggestionTest {

    private val profiles = QcyAutoEqProfiles.profiles

    @Test
    fun `the H3 selects its ANC-on profile`() {
        val index = suggestedAutoEqIndex("QCY H3 app", profiles)

        assertEquals("QCY H3 (ANC on)", profiles[index].name)
    }

    @Test
    fun `a T13 ANC2 selects its ANC-on profile`() {
        val index = suggestedAutoEqIndex("QCY-T13 ANC2", profiles)

        assertEquals("QCY T13 ANC2 (ANC on)", profiles[index].name)
    }

    @Test
    fun `an unknown model falls back to the first profile`() {
        assertEquals(0, suggestedAutoEqIndex("OnePlus Buds", profiles))
        assertEquals(0, suggestedAutoEqIndex(null, profiles))
    }

    @Test
    fun `model keys ignore brand, companion suffix and variants`() {
        assertEquals("h3", autoEqModelKey("QCY H3 app"))
        assertEquals("t13 anc2", autoEqModelKey("QCY-T13 ANC2"))
    }

    @Test
    fun `equaliser limit follows the vendor panel`() {
        assertEquals(6, autoEqLimitDbFor("QCY T13 ANC"))
        assertEquals(6, autoEqLimitDbFor("QCY-T13 ANC2"))
        assertEquals(8, autoEqLimitDbFor("QCY H3"))
        assertEquals(8, autoEqLimitDbFor(null))
    }
}
