package dev.hyperqcy.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.zeroui.kit.theme.DarkMode
import dev.hyperqcy.designsystem.AppearanceSettings
import dev.hyperqcy.designsystem.HyperQCYTheme
import dev.hyperqcy.designsystem.InterfaceStyle
import dev.hyperqcy.designsystem.i18n.LocalUiLanguage
import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.ui.pages.DemoModeScreen
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Opens every page of the demo and lays it out for real, so a page that crashes fails here.
 *
 * With `-Pscreenshots=<folder>` it also saves what each page looks like, which is how the
 * interface can be reviewed without a phone. `-PshotFilter=HOME,SOUND` limits the pages.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class PageScreenshots {
    @get:Rule
    val compose = createComposeRule()

    private val folder = System.getProperty("screenshots")?.let(::File)
    private val filter = System.getProperty("shotFilter")?.split(',')?.map { it.trim() }

    private class Look(
        val name: String,
        val settings: AppearanceSettings = AppearanceSettings(),
        val language: UiLanguage = UiLanguage.Turkish,
        val fontScale: Float = 1f,
    )

    private var look by mutableStateOf(Look("dark"))
    private var page by mutableStateOf<SettingsDestination?>(null)

    private fun shoot(prefix: String, looks: List<Look>, pages: List<SettingsDestination?>) {
        // The home illustration never stops moving, so the clock is driven by hand.
        compose.mainClock.autoAdvance = false
        compose.setContent { Subject() }
        for (next in looks) for (destination in pages) {
            val name = destination?.name ?: "SCAN"
            if (filter != null && name !in filter) continue
            compose.runOnUiThread {
                look = next
                page = destination
            }
            // A page that stands still is only drawn again when something asks for it, so the change is
            // let through first and the animations are given their time after it.
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(2_500)
            compose.waitForIdle()
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            if (folder != null) {
                folder.mkdirs()
                File(folder, "$prefix-${next.name}-$name.png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
    }

    @Composable
    private fun Subject() {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalUiLanguage provides look.language,
            LocalDensity provides Density(density.density, look.fontScale),
        ) {
            HyperQCYTheme(look.settings) {
                key(look, page) {
                    val destination = page
                    if (destination == null) {
                        ScanScreen(
                            devices = emptyList(),
                            scanning = false,
                            reconnecting = false,
                            connecting = false,
                            busy = false,
                            error = null,
                            permissionsGranted = true,
                            onRequestPermissions = {},
                            onToggleScan = {},
                            onConnect = {},
                            onCancelConnect = {},
                            onDismissError = {},
                            onOpenAppearance = {},
                            onOpenDemo = {},
                            onOpenUsbProbe = {},
                        )
                    } else {
                        DemoModeScreen(
                            appearance = look.settings,
                            onAppearanceChange = {},
                            uiLanguage = look.language,
                            onUiLanguageChange = {},
                            onExit = {},
                            start = destination,
                        )
                    }
                }
            }
        }
    }

    /** Tall enough to show whole pages at once. */
    @Test
    @Config(qualifiers = "w411dp-h2000dp-xhdpi")
    fun everyPage() = shoot("tall", listOf(Look("dark")), listOf(null) + SettingsDestination.entries)

    /** The pages people see most, at a phone's size and in the looks that differ the most. */
    @Test
    @Config(qualifiers = "w411dp-h891dp-xhdpi")
    fun everyLook() = shoot(
        "phone",
        listOf(
            Look("dark"),
            Look("light", AppearanceSettings(darkMode = DarkMode.Light, pureBlack = false)),
            Look("material", AppearanceSettings(interfaceStyle = InterfaceStyle.Material)),
            Look("large", fontScale = 1.6f),
            Look("english", language = UiLanguage.English),
        ),
        listOf(null, SettingsDestination.DEVICE, SettingsDestination.SOUND, SettingsDestination.CONTROLS, SettingsDestination.SETTINGS),
    )
}
