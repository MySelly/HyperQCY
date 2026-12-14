package dev.hyperqcy.designsystem

import androidx.compose.runtime.Composable
import com.zeroui.kit.theme.DarkMode
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.PaletteStyle
import com.zeroui.kit.theme.ThemeSettings
import com.zeroui.kit.theme.UiStyle
import com.zeroui.kit.theme.ZeroTheme

/** Component family the app renders with. */
enum class InterfaceStyle {
    /** HyperOS-style Miuix components (the app's original look). */
    Miuix,

    /** Material 3 components from the same ZeroUI design system. */
    Material,
}

/** The HyperQCY accent blue, source of the generated palette. */
private const val HYPER_ACCENT = 0xFF78A9FF

/**
 * Application theme.
 *
 * HyperQCY renders through the ZeroUI design system, which carries both component families:
 * the Miuix style keeps the fixed dark HyperOS look the app was built with (true-black
 * background, grouped grey cards, collapsible title bars), while the Material style swaps in
 * Material 3. Miuix deliberately runs on its own scheme — its blue accent and neutral
 * surfaces are part of the HyperOS look and must not be regenerated from a Monet key colour.
 * Only the Material style derives a palette from the app's accent. Both always run dark
 * because the app has no light appearance.
 */
@Composable
fun HyperQCYTheme(
    style: InterfaceStyle = InterfaceStyle.Miuix,
    content: @Composable () -> Unit,
) {
    ZeroTheme(
        settings = ThemeSettings(
            style = if (style == InterfaceStyle.Material) UiStyle.Material else UiStyle.Miuix,
            darkMode = DarkMode.Dark,
            // Monet regeneration would tint every Miuix surface with the seed, which is not
            // how HyperOS looks; Miuix keeps its own fixed scheme.
            dynamicColor = style == InterfaceStyle.Material,
            seedColor = HYPER_ACCENT.toInt(),
            palette = PaletteStyle.Neutral,
            pureBlack = true,
            glassMode = GlassMode.Off,
        ),
        content = content,
    )
}
