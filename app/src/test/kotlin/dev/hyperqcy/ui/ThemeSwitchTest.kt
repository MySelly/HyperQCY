package dev.hyperqcy.ui

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import com.zeroui.kit.theme.PaletteStyle
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.AppearanceSettings
import dev.hyperqcy.designsystem.HyperQCYTheme
import dev.hyperqcy.designsystem.InterfaceStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Changing the look changes every colour at once, and the screens keep what they remember. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ThemeSwitchTest {
    @get:Rule
    val compose = createComposeRule()

    private var settings by mutableStateOf(AppearanceSettings())
    private var accent = Color.Unspecified
    private var remembered: Any? = null

    private fun show(next: AppearanceSettings): Color {
        compose.runOnUiThread { settings = next }
        compose.waitForIdle()
        return accent
    }

    private fun start() {
        compose.setContent {
            HyperQCYTheme(settings) {
                val token = remember { Any() }
                val now = ZeroTheme.colors.accent
                SideEffect {
                    accent = now
                    remembered = token
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `the Miuix colours come back after Material`() {
        start()
        val before = accent
        val token = remembered
        assertNotEquals(before, show(AppearanceSettings(interfaceStyle = InterfaceStyle.Material)))
        assertEquals(before, show(AppearanceSettings()))
        assertSame(token, remembered)
    }

    @Test
    fun `a new accent shows on a pure black page`() {
        start()
        val red = AppearanceSettings(
            dynamicColor = true,
            keyColor = 0xFFD03030.toInt(),
            palette = PaletteStyle.TonalSpot,
        )
        val first = show(red)
        assertNotEquals(first, show(red.copy(keyColor = 0xFF30A040.toInt())))
    }
}
