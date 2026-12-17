package dev.hyperqcy

import com.zeroui.kit.navigation.PageTransition
import com.zeroui.kit.theme.DarkMode
import com.zeroui.kit.theme.DialogPosition
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.ListDensity
import com.zeroui.kit.theme.MotionMode
import com.zeroui.kit.theme.PaletteStyle
import com.zeroui.kit.theme.TopBarStyle
import dev.hyperqcy.designsystem.AppearanceSettings
import dev.hyperqcy.designsystem.InterfaceStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceCodeTest {

    private val custom = AppearanceSettings(
        interfaceStyle = InterfaceStyle.Material,
        darkMode = DarkMode.Light,
        dynamicColor = true,
        keyColor = 0xFFE5484D.toInt(),
        palette = PaletteStyle.Vibrant,
        pureBlack = false,
        glassMode = GlassMode.Liquid,
        glassIntensity = 40,
        uiScale = 90,
        motion = MotionMode.Reduced,
        listDensity = ListDensity.Compact,
        topBar = TopBarStyle.Compact,
        topBarBlur = true,
        smoothCorners = false,
        elasticScroll = false,
        oldEqSliders = true,
        haptics = false,
        dialogPosition = DialogPosition.Center,
        pageTransition = PageTransition.SlideFade,
        refreshRate = 120,
    )

    @Test
    fun `round trip restores every look choice`() {
        val code = AppearanceCode.export(custom)
        assertTrue(AppearanceCode.looksLike(code))

        val applied = AppearanceCode.apply(AppearanceSettings(), code)

        // Refresh rate belongs to the receiving device, so it keeps that device's value.
        assertEquals(custom.copy(refreshRate = AppearanceSettings().refreshRate), applied)
    }

    @Test
    fun `code inside a longer message still applies`() {
        val code = AppearanceCode.export(custom)
        val message = "Here is my theme, enjoy: $code\nThanks!"
        assertEquals(custom.copy(refreshRate = AppearanceSettings().refreshRate), AppearanceCode.apply(AppearanceSettings(), message))
    }

    @Test
    fun `text without a code is rejected`() {
        assertNull(AppearanceCode.apply(AppearanceSettings(), "nothing useful here"))
        assertTrue(!AppearanceCode.looksLike("nothing useful here"))
    }

    @Test
    fun `unknown fields are ignored instead of failing the whole code`() {
        val body = "style=Miuix;theme=Dark;future=1;palette=Neutral"
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(body.toByteArray())
        val applied = AppearanceCode.apply(AppearanceSettings(), "HQC1-$encoded")

        assertEquals(InterfaceStyle.Miuix, applied?.interfaceStyle)
        assertEquals(DarkMode.Dark, applied?.darkMode)
        assertEquals(PaletteStyle.Neutral, applied?.palette)
        // Fields the code omits keep the receiver's current values.
        assertEquals(AppearanceSettings().glassMode, applied?.glassMode)
    }

    @Test
    fun `out of range numbers are clamped`() {
        val body = "scale=500;glassIntensity=-20;haptics=false"
        val encoded = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(body.toByteArray())
        val applied = AppearanceCode.apply(AppearanceSettings(), "HQC1-$encoded")

        assertEquals(150, applied?.uiScale)
        assertEquals(0, applied?.glassIntensity)
        assertEquals(false, applied?.haptics)
    }
}
