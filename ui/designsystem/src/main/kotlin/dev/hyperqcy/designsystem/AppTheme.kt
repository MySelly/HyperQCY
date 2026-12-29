package dev.hyperqcy.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.zeroui.kit.components.HighRefreshRate
import com.zeroui.kit.navigation.PageTransition
import com.zeroui.kit.theme.DarkMode
import com.zeroui.kit.theme.DialogPosition
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.ListDensity
import com.zeroui.kit.theme.MotionMode
import com.zeroui.kit.theme.PaletteStyle
import com.zeroui.kit.theme.ThemeSettings
import com.zeroui.kit.theme.TopBarStyle
import com.zeroui.kit.theme.UiStyle
import com.zeroui.kit.theme.ZeroTheme

/** Component family the app renders with. */
enum class InterfaceStyle {
    /** HyperOS-style Miuix components (the app's original look). */
    Miuix,

    /** Material 3 components from the same ZeroUI design system. */
    Material,
}

/** The HyperQCY accent blue, the default seed for generated palettes. */
const val HYPER_ACCENT: Long = 0xFF78A9FF

/**
 * Every appearance choice the app offers, as persisted in preferences.
 *
 * The defaults reproduce the look HyperQCY shipped with: Miuix components, dark, true-black
 * background, no dynamic colour, no glass. Everything here is app-side only — none of it is
 * sent to the headset.
 */
@Immutable
data class AppearanceSettings(
    val interfaceStyle: InterfaceStyle = InterfaceStyle.Miuix,
    val darkMode: DarkMode = DarkMode.Dark,
    /** Tint the palette from [keyColor] instead of the fixed theme. */
    val dynamicColor: Boolean = false,
    /** ARGB accent the generated palette is seeded from. */
    val keyColor: Int = HYPER_ACCENT.toInt(),
    val palette: PaletteStyle = PaletteStyle.Neutral,
    val pureBlack: Boolean = true,
    val glassMode: GlassMode = GlassMode.Off,
    val glassIntensity: Int = 100,
    /** Scale of dp and sp in percent. */
    val uiScale: Int = 100,
    val motion: MotionMode = MotionMode.System,
    val listDensity: ListDensity = ListDensity.Standard,
    val topBar: TopBarStyle = TopBarStyle.Large,
    val topBarBlur: Boolean = false,
    val smoothCorners: Boolean = true,
    val elasticScroll: Boolean = true,
    /** Draw equaliser bands as stacked horizontal sliders instead of the side-by-side board. */
    val oldEqSliders: Boolean = false,
    val haptics: Boolean = true,
    val dialogPosition: DialogPosition = DialogPosition.Bottom,
    val pageTransition: PageTransition = PageTransition.Slide,
    /** Requested display refresh rate; see [HighRefreshRate]. */
    val refreshRate: Int = HighRefreshRate.SYSTEM,
)

/**
 * Application theme.
 *
 * HyperQCY renders through the ZeroUI design system, which carries both component families:
 * the Miuix style keeps the HyperOS look the app was built with (grouped grey cards,
 * collapsible title bars), while the Material style swaps in Material 3. Miuix keeps its own
 * fixed scheme unless the user turns on dynamic colour; Material always derives a palette
 * from the accent, since it has no fixed scheme of its own.
 */
@Composable
fun HyperQCYTheme(
    settings: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit,
) {
    val material = settings.interfaceStyle == InterfaceStyle.Material
    val dark = when (settings.darkMode) {
        DarkMode.System -> isSystemInDarkTheme()
        DarkMode.Light -> false
        DarkMode.Dark -> true
    }
    // The kit keeps its pure black palette for as long as Miuix hands it the same colours object,
    // and Miuix changes that object in place: after a new accent or a return from Material the old
    // colours stayed. The theme is therefore built anew when its colours change, and the screens
    // move over to it with everything they remember.
    val currentContent by rememberUpdatedState(content)
    val screens = remember { movableContentOf { currentContent() } }
    key(material, dark, settings.dynamicColor, settings.keyColor, settings.palette) {
        ZeroTheme(
            settings = ThemeSettings(
                style = if (material) UiStyle.Material else UiStyle.Miuix,
                darkMode = settings.darkMode,
                // Miuix keeps its own blue-and-grey scheme until dynamic colour is turned on;
                // Material needs a generated palette and uses the accent as its seed.
                dynamicColor = settings.dynamicColor || material,
                seedColor = settings.keyColor,
                palette = settings.palette,
                pureBlack = settings.pureBlack,
                motion = settings.motion,
                uiScale = settings.uiScale,
                glassMode = settings.glassMode,
                glassIntensity = settings.glassIntensity,
                listDensity = settings.listDensity,
                topBar = settings.topBar,
                topBarBlur = settings.topBarBlur,
                smoothCorners = settings.smoothCorners,
                elasticScroll = settings.elasticScroll,
                haptics = settings.haptics,
                dialogPosition = settings.dialogPosition,
            ),
        ) {
            HqFoundation(material, screens)
        }
    }
}
