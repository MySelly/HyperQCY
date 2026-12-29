package dev.hyperqcy.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.zeroui.kit.theme.LocalIsDark
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.TextStyles

/*
 * What lies under every component: the typeface, and the surface cards are cut from.
 */

/** Manrope, one variable file for every weight. Its licence ships in assets/licenses. */
@OptIn(ExperimentalTextApi::class)
val HqFont: FontFamily = FontFamily(
    listOf(300, 400, 500, 600, 700, 800).map { weight ->
        Font(
            resId = R.font.manrope,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
        )
    },
)

private val LocalCardFill = compositionLocalOf { Color.Unspecified }

/** Surface of cards, tiles and the tab bar. Lighter than the kit's own on a pure black page. */
val cardFill: Color
    @Composable get() = LocalCardFill.current.let { if (it == Color.Unspecified) ZeroTheme.colors.card else it }

/** The hairline of light along the top of a surface; only dark pages need it to show an edge. */
@Composable
fun Modifier.hairline(shape: Shape): Modifier {
    if (!LocalIsDark.current) return this
    return border(0.8.dp, HairlineBrush, shape)
}

private val HairlineBrush = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.11f), Color.White.copy(alpha = 0.035f)),
)

/** A raised surface in [shape]: clipped, filled and edged. */
@Composable
fun Modifier.hqSurface(shape: Shape, fill: Color = cardFill): Modifier =
    clip(shape).background(fill).hairline(shape)

/**
 * Text size for a figure or label in a place of fixed size, such as the tab bar or a gauge.
 * It follows the system font size only up to [most], since the place cannot grow with it.
 */
@Composable
fun boundedSp(size: Dp, most: Float = 1.15f): TextUnit = with(LocalDensity.current) {
    (size * fontScale.coerceAtMost(most)).toSp()
}

/**
 * Applies HyperQCY's typeface and card surface over the kit's theme, for both component
 * families, so that kit parts the app does not wrap (titles, dialogs) follow as well.
 */
@Composable
internal fun HqFoundation(material: Boolean, content: @Composable () -> Unit) {
    val colors = ZeroTheme.colors
    // The kit darkens containers on a pure black page until cards and page can hardly be
    // told apart. Lifting them back keeps the page black and the cards visible.
    val fill = if (colors.page == Color.Black) {
        lerp(colors.card, colors.content, 0.05f)
    } else {
        colors.card
    }
    val miuix = MiuixTheme.colorScheme
    val styles = MiuixTheme.textStyles
    MiuixTheme(
        colors = remember(miuix, fill, material) { if (material) miuix else miuix.copy(surfaceContainer = fill) },
        textStyles = remember(styles) { styles.inHqFont() },
    ) {
        val inner: @Composable () -> Unit = {
            CompositionLocalProvider(LocalCardFill provides fill, content = content)
        }
        if (material) {
            val scheme = MaterialTheme.colorScheme
            val type = MaterialTheme.typography
            MaterialTheme(
                colorScheme = remember(scheme, fill) { scheme.copy(surfaceBright = fill) },
                typography = remember(type) { type.inHqFont() },
                content = inner,
            )
        } else {
            inner()
        }
    }
}

private fun TextStyle.hq() = copy(fontFamily = HqFont)

private fun TextStyles.inHqFont() = copy(
    main = main.hq(),
    paragraph = paragraph.hq(),
    body1 = body1.hq(),
    body2 = body2.hq(),
    button = button.hq(),
    footnote1 = footnote1.hq(),
    footnote2 = footnote2.hq(),
    headline1 = headline1.hq(),
    headline2 = headline2.hq(),
    subtitle = subtitle.hq(),
    title1 = title1.hq(),
    title2 = title2.hq(),
    title3 = title3.hq(),
    title4 = title4.hq(),
)

private fun Typography.inHqFont() = copy(
    displayLarge = displayLarge.hq(),
    displayMedium = displayMedium.hq(),
    displaySmall = displaySmall.hq(),
    headlineLarge = headlineLarge.hq(),
    headlineMedium = headlineMedium.hq(),
    headlineSmall = headlineSmall.hq(),
    titleLarge = titleLarge.hq(),
    titleMedium = titleMedium.hq(),
    titleSmall = titleSmall.hq(),
    bodyLarge = bodyLarge.hq(),
    bodyMedium = bodyMedium.hq(),
    bodySmall = bodySmall.hq(),
    labelLarge = labelLarge.hq(),
    labelMedium = labelMedium.hq(),
    labelSmall = labelSmall.hq(),
)
