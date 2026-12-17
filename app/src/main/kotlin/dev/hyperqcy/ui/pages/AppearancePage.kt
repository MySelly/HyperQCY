package dev.hyperqcy.ui.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zeroui.kit.components.HighRefreshRate
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.navigation.PageTransition
import com.zeroui.kit.theme.DarkMode
import com.zeroui.kit.theme.DialogPosition
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.ListDensity
import com.zeroui.kit.theme.MotionMode
import com.zeroui.kit.theme.PaletteStyle
import com.zeroui.kit.theme.TopBarStyle
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.AppearanceCode
import dev.hyperqcy.rememberSupportedRefreshRates
import dev.hyperqcy.designsystem.AppearanceSettings
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Button
import dev.hyperqcy.designsystem.InterfaceStyle
import dev.hyperqcy.designsystem.OverlayDialog
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SliderPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.TextField
import dev.hyperqcy.ui.SettingsGroup
import kotlin.math.roundToInt

/**
 * App-wide look and feel, the counterpart of CZero's theme settings.
 *
 * Everything here is local to the phone: none of these choices is written to the headset.
 * The page renders through the same preference cards as the rest of the settings tree, so
 * changing a value shows its effect immediately, including on this page itself.
 */
fun LazyListScope.SettingsAppearancePage(
    settings: AppearanceSettings,
    onChange: (AppearanceSettings) -> Unit,
) {
    item(key = "appearance-preview") {
        AppearancePreview()
    }

    SettingsGroup(key = "appearance-theme", title = "Theme") {
        OverlayDropdownPreference(
            items = DarkModeChoices.map { it.second },
            selectedIndex = DarkModeChoices.indexOfFirst { it.first == settings.darkMode }
                .coerceAtLeast(0),
            title = "Appearance mode",
            summary = darkModeLabel(settings.darkMode),
            onSelectedIndexChange = { index ->
                DarkModeChoices.getOrNull(index)?.first?.let { onChange(settings.copy(darkMode = it)) }
            },
        )
        SwitchPreference(
            title = "Dynamic colour",
            summary = if (settings.interfaceStyle == InterfaceStyle.Material) {
                "Material 3 always tints from the accent; this also tints Miuix"
            } else {
                "Generate the palette from an accent colour instead of the fixed theme"
            },
            checked = settings.dynamicColor,
            onCheckedChange = { onChange(settings.copy(dynamicColor = it)) },
        )
        if (settings.dynamicColor || settings.interfaceStyle == InterfaceStyle.Material) {
            KeyColorRow(settings = settings, onChange = onChange)
            OverlayDropdownPreference(
                items = PaletteStyleChoices.map { it.second },
                selectedIndex = PaletteStyleChoices.indexOfFirst { it.first == settings.palette }
                    .coerceAtLeast(0),
                title = "Palette style",
                summary = PaletteStyleChoices
                    .firstOrNull { it.first == settings.palette }?.second,
                onSelectedIndexChange = { index ->
                    PaletteStyleChoices.getOrNull(index)?.first?.let {
                        onChange(settings.copy(palette = it))
                    }
                },
            )
        }
        if (settings.darkMode != DarkMode.Light) {
            SwitchPreference(
                title = "Pure black",
                summary = "Use true black behind the interface in dark mode",
                checked = settings.pureBlack,
                onCheckedChange = { onChange(settings.copy(pureBlack = it)) },
            )
        }
    }

    SettingsGroup(key = "appearance-interface", title = "Interface") {
        val material = settings.interfaceStyle == InterfaceStyle.Material
        OverlayDropdownPreference(
            items = InterfaceStyleChoices.map { it.second },
            selectedIndex = InterfaceStyleChoices
                .indexOfFirst { it.first == settings.interfaceStyle }.coerceAtLeast(0),
            title = "Interface style",
            summary = interfaceStyleLabel(settings.interfaceStyle),
            onSelectedIndexChange = { index ->
                InterfaceStyleChoices.getOrNull(index)?.first?.let {
                    onChange(settings.copy(interfaceStyle = it))
                }
            },
        )
        // Glass and squircles belong to the Miuix family; Material has its own surfaces.
        if (!material) {
            OverlayDropdownPreference(
                items = GlassModeChoices.map { it.second },
                selectedIndex = GlassModeChoices.indexOfFirst { it.first == settings.glassMode }
                    .coerceAtLeast(0),
                title = "Advanced material",
                summary = GlassModeChoices.firstOrNull { it.first == settings.glassMode }?.second,
                onSelectedIndexChange = { index ->
                    GlassModeChoices.getOrNull(index)?.first?.let {
                        onChange(settings.copy(glassMode = it))
                    }
                },
            )
            if (settings.glassMode == GlassMode.Liquid) {
                IntensitySlider(
                    title = "Glass intensity",
                    value = settings.glassIntensity,
                    range = 0..100,
                    onCommit = { onChange(settings.copy(glassIntensity = it)) },
                )
            }
        }
        UiScaleSlider(settings = settings, onChange = onChange)
        OverlayDropdownPreference(
            items = ListDensityChoices.map { it.second },
            selectedIndex = ListDensityChoices.indexOfFirst { it.first == settings.listDensity }
                .coerceAtLeast(0),
            title = "List density",
            summary = ListDensityChoices.firstOrNull { it.first == settings.listDensity }?.second,
            onSelectedIndexChange = { index ->
                ListDensityChoices.getOrNull(index)?.first?.let {
                    onChange(settings.copy(listDensity = it))
                }
            },
        )
        OverlayDropdownPreference(
            items = TopBarChoices.map { it.second },
            selectedIndex = TopBarChoices.indexOfFirst { it.first == settings.topBar }
                .coerceAtLeast(0),
            title = "Title bar",
            summary = TopBarChoices.firstOrNull { it.first == settings.topBar }?.second,
            onSelectedIndexChange = { index ->
                TopBarChoices.getOrNull(index)?.first?.let { onChange(settings.copy(topBar = it)) }
            },
        )
        SwitchPreference(
            title = "Title bar blur",
            summary = "Blur the content scrolling under the title bar",
            checked = settings.topBarBlur,
            onCheckedChange = { onChange(settings.copy(topBarBlur = it)) },
        )
        if (!material) {
            SwitchPreference(
                title = "Smooth corners",
                summary = "Draw cards and buttons with squircles",
                checked = settings.smoothCorners,
                onCheckedChange = { onChange(settings.copy(smoothCorners = it)) },
            )
        }
        SwitchPreference(
            title = "Elastic scroll",
            summary = "Stretch the list when it reaches its end",
            checked = settings.elasticScroll,
            onCheckedChange = { onChange(settings.copy(elasticScroll = it)) },
        )
        SwitchPreference(
            title = "Old EQ design",
            summary = "Use rows of horizontal sliders instead of the side-by-side board",
            checked = settings.oldEqSliders,
            onCheckedChange = { onChange(settings.copy(oldEqSliders = it)) },
        )
        OverlayDropdownPreference(
            items = DialogPositionChoices.map { it.second },
            selectedIndex = DialogPositionChoices
                .indexOfFirst { it.first == settings.dialogPosition }.coerceAtLeast(0),
            title = "Dialogs",
            summary = DialogPositionChoices
                .firstOrNull { it.first == settings.dialogPosition }?.second,
            onSelectedIndexChange = { index ->
                DialogPositionChoices.getOrNull(index)?.first?.let {
                    onChange(settings.copy(dialogPosition = it))
                }
            },
        )
    }

    SettingsGroup(key = "appearance-motion", title = "Motion") {
        OverlayDropdownPreference(
            items = MotionModeChoices.map { it.second },
            selectedIndex = MotionModeChoices.indexOfFirst { it.first == settings.motion }
                .coerceAtLeast(0),
            title = "Animations",
            summary = MotionModeChoices.firstOrNull { it.first == settings.motion }?.second,
            onSelectedIndexChange = { index ->
                MotionModeChoices.getOrNull(index)?.first?.let {
                    onChange(settings.copy(motion = it))
                }
            },
        )
        val reduced = LocalReducedMotion.current
        OverlayDropdownPreference(
            items = PageTransitionChoices.map { it.second },
            selectedIndex = PageTransitionChoices
                .indexOfFirst { it.first == settings.pageTransition }.coerceAtLeast(0),
            title = "Page transition",
            summary = if (reduced) {
                "Reduced motion is on, so pages cross-fade"
            } else {
                PageTransitionChoices.firstOrNull { it.first == settings.pageTransition }?.second
            },
            enabled = !reduced,
            onSelectedIndexChange = { index ->
                PageTransitionChoices.getOrNull(index)?.first?.let {
                    onChange(settings.copy(pageTransition = it))
                }
            },
        )
        SwitchPreference(
            title = "Haptics",
            summary = "Vibrate when a switch or slider moves",
            checked = settings.haptics,
            onCheckedChange = { onChange(settings.copy(haptics = it)) },
        )
        RefreshRateRow(settings = settings, onChange = onChange)
    }

    SettingsGroup(key = "appearance-manage", title = "Manage") {
        AppearanceManageRows(settings = settings, onChange = onChange)
    }
}

// ---------------------------------------------------------------------------
// Rows with local state
// ---------------------------------------------------------------------------

/** Accent swatches plus a custom colour entry; shown only while dynamic colour is on. */
@Composable
private fun KeyColorRow(
    settings: AppearanceSettings,
    onChange: (AppearanceSettings) -> Unit,
) {
    var showCustom by remember { mutableStateOf(false) }
    val colors = ZeroTheme.colors
    val outline = colors.outline
    val accent = colors.accent

    Column {
        ArrowPreference(
            title = "Accent colour",
            summary = "The colour the interface is tinted with",
            onClick = null,
            enabled = false,
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(KeyColorPresets.size) { index ->
                val color = KeyColorPresets[index]
                val selected = settings.keyColor == color
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) accent else outline,
                            shape = CircleShape,
                        )
                        .padding(if (selected) 4.dp else 5.dp)
                        .clip(CircleShape)
                        .background(Color(color))
                        .clickable { onChange(settings.copy(keyColor = color)) },
                )
            }
        }
        ArrowPreference(
            title = "Custom colour",
            summary = "#%06X".format(settings.keyColor and 0xFFFFFF),
            onClick = { showCustom = true },
        )
    }

    if (showCustom) {
        CustomKeyColorDialog(
            initial = settings.keyColor,
            onDismiss = { showCustom = false },
            onConfirm = {
                showCustom = false
                onChange(settings.copy(dynamicColor = true, keyColor = it))
            },
        )
    }
}

/** Interface scale; the draft follows the finger and commits when released. */
@Composable
private fun UiScaleSlider(
    settings: AppearanceSettings,
    onChange: (AppearanceSettings) -> Unit,
) {
    var draft by remember(settings.uiScale) { mutableFloatStateOf(settings.uiScale.toFloat()) }
    SliderPreference(
        title = "Interface scale",
        summary = "Size of text and controls across the app",
        value = draft,
        valueText = "${draft.roundToInt()}%",
        valueRange = 80f..110f,
        onValueChange = { draft = it },
        onValueChangeFinished = {
            val percent = draft.roundToInt()
            if (percent != settings.uiScale) onChange(settings.copy(uiScale = percent))
        },
    )
}

/** Percent slider that stores an integer value. */
@Composable
private fun IntensitySlider(
    title: String,
    value: Int,
    range: IntRange,
    onCommit: (Int) -> Unit,
) {
    var draft by remember(value) { mutableFloatStateOf(value.toFloat()) }
    SliderPreference(
        title = title,
        value = draft,
        valueText = "${draft.roundToInt()}%",
        valueRange = range.first.toFloat()..range.last.toFloat(),
        onValueChange = { draft = it },
        onValueChangeFinished = {
            val percent = draft.roundToInt()
            if (percent != value) onCommit(percent)
        },
    )
}

/** Refresh rate choices offered by this display, if it supports more than one. */
@Composable
private fun RefreshRateRow(
    settings: AppearanceSettings,
    onChange: (AppearanceSettings) -> Unit,
) {
    val rates = rememberSupportedRefreshRates()
    if (rates.isEmpty()) return
    val items = listOf("System", "Highest") + rates.map { "$it Hz" }
    val selected = when (settings.refreshRate) {
        HighRefreshRate.SYSTEM -> 0
        HighRefreshRate.MAX -> 1
        else -> rates.indexOf(settings.refreshRate).takeIf { it >= 0 }?.plus(2) ?: 1
    }
    OverlayDropdownPreference(
        items = items,
        selectedIndex = selected,
        title = "Refresh rate",
        summary = items[selected],
        onSelectedIndexChange = { index ->
            val value = when (index) {
                0 -> HighRefreshRate.SYSTEM
                1 -> HighRefreshRate.MAX
                else -> rates[index - 2]
            }
            onChange(settings.copy(refreshRate = value))
        },
    )
}

/** Share, apply and reset the appearance; state lives here so the dialogs survive row taps. */
@Composable
private fun AppearanceManageRows(
    settings: AppearanceSettings,
    onChange: (AppearanceSettings) -> Unit,
) {
    val context = LocalContext.current
    var showShare by remember { mutableStateOf(false) }
    var showApply by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }

    ArrowPreference(
        title = "Share appearance",
        summary = "Copy a code that carries these choices to another phone",
        onClick = {
            code = AppearanceCode.export(settings)
            showShare = true
        },
    )
    ArrowPreference(
        title = "Apply a code",
        summary = "Paste an appearance code from elsewhere",
        onClick = { showApply = true },
    )
    ArrowPreference(
        title = "Reset appearance",
        summary = "Go back to the app's original look",
        onClick = { showReset = true },
    )

    if (showShare) {
        OverlayDialog(
            show = true,
            title = "Share appearance",
            summary = "Anyone can paste this code in HyperQCY to copy the look.",
            onDismissRequest = { showShare = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = code, style = ZeroTheme.typography.caption)
                Button(
                    onClick = {
                        context.copyToClipboard(code)
                        showShare = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Copy code")
                }
                Button(
                    onClick = { showShare = false },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Cancel")
                }
            }
        }
    }

    if (showApply) {
        var input by remember { mutableStateOf("") }
        var invalid by remember { mutableStateOf(false) }
        OverlayDialog(
            show = true,
            title = "Apply a code",
            summary = "Paste an appearance code shared from another HyperQCY.",
            onDismissRequest = { showApply = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextField(
                    value = input,
                    onValueChange = {
                        input = it
                        invalid = false
                    },
                    label = "HQC1-…",
                    singleLine = true,
                )
                if (invalid) {
                    Text(
                        text = "That code is not valid.",
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.danger,
                    )
                }
                Button(
                    onClick = {
                        val applied = AppearanceCode.apply(settings, input)
                        if (applied == null) {
                            invalid = true
                        } else {
                            onChange(applied)
                            showApply = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Apply")
                }
                Button(
                    onClick = { showApply = false },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Cancel")
                }
            }
        }
    }

    if (showReset) {
        OverlayDialog(
            show = true,
            title = "Reset appearance?",
            summary = "Interface style, colours, layout and motion go back to their defaults.",
            onDismissRequest = { showReset = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        showReset = false
                        onChange(AppearanceSettings(refreshRate = settings.refreshRate))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Reset")
                }
                Button(
                    onClick = { showReset = false },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Cancel")
                }
            }
        }
    }
}

/** Colour picker for a hex value, pre-filled with the current accent. */
@Composable
private fun CustomKeyColorDialog(
    initial: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var input by remember(initial) { mutableStateOf("#%06X".format(initial and 0xFFFFFF)) }
    val parsed = remember(input) { parseHexColor(input) }
    OverlayDialog(
        show = true,
        title = "Custom colour",
        summary = "A hex colour such as #78A9FF.",
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = input,
                onValueChange = { input = it },
                label = "#RRGGBB",
                singleLine = true,
            )
            Button(
                onClick = { parsed?.let(onConfirm) },
                enabled = parsed != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "Apply")
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "Cancel")
            }
        }
    }
}

private fun parseHexColor(text: String): Int? {
    val trimmed = text.trim().removePrefix("#")
    if (trimmed.length != 6 && trimmed.length != 8) return null
    if (!trimmed.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return runCatching { android.graphics.Color.parseColor("#$trimmed") }.getOrNull()
}

private fun Context.copyToClipboard(text: String) {
    val manager = getSystemService(ClipboardManager::class.java) ?: return
    manager.setPrimaryClip(ClipData.newPlainText("HyperQCY appearance", text))
}

// ---------------------------------------------------------------------------
// Preview
// ---------------------------------------------------------------------------

/** A miniature settings screen drawn with the active palette. */
@Composable
private fun AppearancePreview() {
    val colors = ZeroTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Column(
            modifier = Modifier
                .width(190.dp)
                .clip(shape)
                .background(colors.page)
                .border(1.dp, colors.outline, shape)
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "HyperQCY", style = ZeroTheme.typography.label)
            MiniCard(colors.card) {
                MiniLine(colors.content, 0.55f)
                MiniLine(colors.contentMuted, 0.35f)
            }
            MiniCard(colors.card) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(colors.accent),
                    )
                    Spacer(Modifier.width(8.dp))
                    MiniLine(colors.content, 0.5f)
                }
                MiniLine(colors.contentMuted, 0.3f)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                )
                MiniLine(colors.accentContainer, 0.4f)
                Spacer(Modifier.weight(1f))
                MiniLine(colors.contentMuted, 0.15f)
            }
        }
    }
}

@Composable
private fun MiniCard(color: Color, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(color)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        content()
    }
}

@Composable
private fun MiniLine(color: Color, widthFraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(color.copy(alpha = 0.5f)),
    )
}

// ---------------------------------------------------------------------------
// Choices
// ---------------------------------------------------------------------------

private val KeyColorPresets: List<Int> = listOf(
    0xFF78A9FF, 0xFFE5484D, 0xFFD6409F, 0xFF8E4EC6, 0xFF6E56CF,
    0xFF3E63DD, 0xFF1B6BFF, 0xFF05A2C2, 0xFF12A594, 0xFF30A46C,
    0xFFF5D90A, 0xFFFFB224, 0xFFF76808, 0xFFAD7F58, 0xFF687D91,
    0xFFF5A3B7,
).map { it.toInt() }

private val DarkModeChoices = listOf(
    DarkMode.System to "System",
    DarkMode.Light to "Light",
    DarkMode.Dark to "Dark",
)

private val InterfaceStyleChoices = listOf(
    InterfaceStyle.Miuix to "Miuix",
    InterfaceStyle.Material to "Material 3",
)

private val GlassModeChoices = listOf(
    GlassMode.Off to "Off",
    GlassMode.Frosted to "Frosted glass",
    GlassMode.Liquid to "Liquid glass",
    GlassMode.Hyper to "HyperOS glass",
)

private val ListDensityChoices = listOf(
    ListDensity.Standard to "Standard",
    ListDensity.Compact to "Compact",
)

private val TopBarChoices = listOf(
    TopBarStyle.Large to "Large",
    TopBarStyle.Compact to "Compact",
)

private val DialogPositionChoices = listOf(
    DialogPosition.Bottom to "Bottom sheet",
    DialogPosition.Center to "Centre",
)

private val MotionModeChoices = listOf(
    MotionMode.System to "System",
    MotionMode.Reduced to "Reduced",
    MotionMode.Full to "Full",
)

private val PageTransitionChoices = listOf(
    PageTransition.Slide to "Slide",
    PageTransition.SlideFade to "Slide and fade",
)

private val PaletteStyleChoices = listOf(
    PaletteStyle.TonalSpot to "Tonal spot",
    PaletteStyle.Neutral to "Neutral",
    PaletteStyle.Vibrant to "Vibrant",
    PaletteStyle.Expressive to "Expressive",
    PaletteStyle.Rainbow to "Rainbow",
    PaletteStyle.FruitSalad to "Fruit salad",
    PaletteStyle.Monochrome to "Monochrome",
    PaletteStyle.Fidelity to "Fidelity",
    PaletteStyle.Content to "Content",
)

private fun darkModeLabel(mode: DarkMode): String =
    DarkModeChoices.firstOrNull { it.first == mode }?.second ?: mode.name

private fun interfaceStyleLabel(style: InterfaceStyle): String =
    InterfaceStyleChoices.firstOrNull { it.first == style }?.second ?: style.name
