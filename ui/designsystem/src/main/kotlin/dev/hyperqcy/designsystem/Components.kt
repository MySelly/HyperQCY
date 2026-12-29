package dev.hyperqcy.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.components.BackButton as KitBackButton
import com.zeroui.kit.components.Button as KitButton
import com.zeroui.kit.components.Card as KitCard
import com.zeroui.kit.components.IconButton as KitIconButton
import com.zeroui.kit.components.Scaffold as KitScaffold
import com.zeroui.kit.components.Slider as KitSlider
import com.zeroui.kit.components.Switch as KitSwitch
import com.zeroui.kit.components.Text as KitText
import com.zeroui.kit.components.TextField as KitTextField
import com.zeroui.kit.components.TopAppBar as KitTopAppBar
import com.zeroui.kit.components.WindowDialog as KitWindowDialog
import com.zeroui.kit.components.rememberTopBarScrollBehavior as rememberKitTopBarScroll
import com.zeroui.kit.glass.BlurredTopBar
import com.zeroui.kit.glass.LiquidSlider
import com.zeroui.kit.glass.LocalCardGlass
import com.zeroui.kit.glass.LocalLiquidIntensity
import com.zeroui.kit.glass.isLiquidEnabled
import com.zeroui.kit.glass.rememberSquircleShape
import com.zeroui.kit.glass.rememberTopBarBackdrop
import com.zeroui.kit.glass.topBarBlurSource
import com.zeroui.kit.glass.topBarColor
import com.zeroui.kit.theme.ListDensity
import com.zeroui.kit.theme.LocalListDensity
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.i18n.tr
import top.yukonga.miuix.kmp.theme.MiuixTheme

/*
 * HyperQCY's component vocabulary.
 *
 * Every screen imports these wrappers instead of a component family directly. Each wrapper
 * forwards to the ZeroUI kit, which renders either Miuix or Material 3 depending on the
 * active [InterfaceStyle]; this layer also translates the English literals passed by the
 * screens into the selected UI language. Screens therefore stay free of both concerns.
 */

/** Text; [style] defaults to the active family's body style. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    fontWeight: androidx.compose.ui.text.font.FontWeight? = null,
    textAlign: androidx.compose.ui.text.style.TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: androidx.compose.ui.text.style.TextOverflow = androidx.compose.ui.text.style.TextOverflow.Clip,
) {
    KitText(
        text = tr(text),
        modifier = modifier,
        color = color,
        style = style ?: ZeroTheme.typography.body.copy(fontFamily = HqFont),
        fontSize = fontSize,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = overflow,
    )
}

/** Corner radius shared by cards, tiles and panels. */
val HqCardRadius: Dp = 26.dp

/** Horizontal inset of everything inside a card. */
val HqCardInset: Dp = 20.dp

/**
 * The one list row every settings row is built from.
 *
 * An optional icon in a tinted badge, a title with a quiet explanation under it, a trailing slot, and an
 * optional full-width control below. Rows carry no dividers: spacing and type do that work.
 */
@Composable
fun HqRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    titleColor: Color = Color.Unspecified,
    inset: Dp = HqCardInset,
    startAction: @Composable (() -> Unit)? = null,
    bottom: @Composable (() -> Unit)? = null,
    end: @Composable RowScope.() -> Unit = {},
) {
    val colors = ZeroTheme.colors
    val compact = LocalListDensity.current == ListDensity.Compact
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f)
            .padding(horizontal = inset, vertical = if (compact) 8.dp else 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = if (compact) 32.dp else 36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                IconBadge(icon, tint = if (titleColor == Color.Unspecified) colors.accent else titleColor)
                Spacer(Modifier.width(14.dp))
            } else if (startAction != null) {
                startAction()
                Spacer(Modifier.width(16.dp))
            }
            TitleAndEnd(Modifier.weight(1f), end) {
                KitText(
                    text = tr(title),
                    color = if (titleColor == Color.Unspecified) colors.content else titleColor,
                    style = ZeroTheme.typography.body.copy(fontFamily = HqFont),
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!summary.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    KitText(
                        text = tr(summary),
                        color = colors.contentMuted,
                        style = ZeroTheme.typography.caption.copy(fontFamily = HqFont),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }
        if (bottom != null) {
            Spacer(Modifier.height(if (compact) 6.dp else 10.dp))
            bottom()
        }
    }
}

/**
 * Puts [title] and [end] side by side. The end takes what it needs, but never so much that the
 * title is squeezed below its longest word: with large system fonts it is the value that gives way.
 */
@Composable
private fun TitleAndEnd(
    modifier: Modifier,
    end: @Composable RowScope.() -> Unit,
    title: @Composable ColumnScope.() -> Unit,
) {
    Layout(
        modifier = modifier,
        content = {
            Column(content = title)
            Row(verticalAlignment = Alignment.CenterVertically, content = end)
        },
    ) { (titleSlot, endSlot), constraints ->
        val width = constraints.maxWidth
        val gap = 12.dp.roundToPx()
        val natural = titleSlot.maxIntrinsicWidth(Constraints.Infinity)
        val reserved = maxOf(
            titleSlot.minIntrinsicWidth(Constraints.Infinity),
            minOf(natural, (width * MIN_TITLE_SHARE).toInt()),
        )
        val endPlaceable = endSlot.measure(Constraints(maxWidth = (width - gap - reserved).coerceAtLeast(0)))
        val taken = if (endPlaceable.width > 0) endPlaceable.width + gap else 0
        val titlePlaceable = titleSlot.measure(Constraints(maxWidth = (width - taken).coerceAtLeast(0)))
        val height = maxOf(titlePlaceable.height, endPlaceable.height, constraints.minHeight)
        layout(width, height) {
            titlePlaceable.placeRelative(0, (height - titlePlaceable.height) / 2)
            endPlaceable.placeRelative(width - endPlaceable.width, (height - endPlaceable.height) / 2)
        }
    }
}

/** Share of the row a title keeps when the value beside it is long. */
private const val MIN_TITLE_SHARE = 0.42f

/** Row that opens a page or runs an action; [value] is the current state, shown at its end. */
@Composable
fun ArrowPreference(
    title: String,
    summary: String? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    titleColor: Color = Color.Unspecified,
    icon: ImageVector? = null,
    value: String? = null,
    startAction: @Composable (() -> Unit)? = null,
    endActions: @Composable RowScope.() -> Unit = {},
) {
    HqRow(
        title = title,
        summary = summary,
        icon = icon,
        enabled = enabled,
        titleColor = titleColor,
        startAction = startAction,
        modifier = if (onClick != null) {
            modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        } else {
            modifier
        },
    ) {
        if (value != null) {
            KitText(
                text = tr(value),
                color = ZeroTheme.colors.contentMuted,
                style = ZeroTheme.typography.caption.copy(fontFamily = HqFont),
                fontSize = 14.sp,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        endActions()
        if (onClick != null) {
            Spacer(Modifier.width(6.dp))
            HqIcon(HqIcons.Chevron, tint = ZeroTheme.colors.contentMuted.copy(alpha = 0.55f), size = 18.dp)
        }
    }
}

/** Row that toggles a switch. */
@Composable
fun SwitchPreference(
    title: String,
    summary: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val haptics = LocalHapticFeedback.current
    HqRow(
        title = title,
        summary = summary,
        icon = icon,
        enabled = enabled,
        modifier = modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onCheckedChange(it)
            },
        ),
    ) {
        // The row already announces itself as a switch; the control inside only draws it.
        Box(Modifier.clearAndSetSemantics {}) {
            KitSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        }
    }
}

/** Row with a slider underneath and its value in large figures at the end. */
@Composable
fun SliderPreference(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    summary: String? = null,
    valueText: String? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    HqRow(
        title = title,
        summary = summary,
        icon = icon,
        enabled = enabled,
        bottom = {
            if (isLiquidEnabled() && enabled) {
                val currentValue = rememberUpdatedState(value)
                val valueProvider = remember { { currentValue.value } }
                LiquidSlider(
                    value = valueProvider,
                    onValueChange = onValueChange,
                    onValueChangeFinished = onValueChangeFinished,
                    valueRange = valueRange,
                    intensity = LocalLiquidIntensity.current,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                KitSlider(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    valueRange = valueRange,
                    onValueChangeFinished = onValueChangeFinished,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) {
        if (valueText != null) {
            KitText(
                text = tr(valueText),
                color = ZeroTheme.colors.accent,
                style = ZeroTheme.typography.body.copy(fontFamily = HqFont),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** Row that selects one of several mutually exclusive options. */
@Composable
fun RadioButtonPreference(
    title: String,
    selected: Boolean,
    onClick: (() -> Unit)?,
    summary: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val colors = ZeroTheme.colors
    val background by animateColorAsState(
        if (selected) colors.accent.copy(alpha = 0.13f) else Color.Transparent,
        label = "choice-background",
    )
    val shape = rememberSquircleShape(20.dp)
    Box(
        Modifier
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .clip(shape)
            .background(background)
            .selectable(
                selected = selected,
                enabled = enabled && onClick != null,
                role = Role.RadioButton,
                onClick = { onClick?.invoke() },
            ),
    ) {
        HqRow(
            title = title,
            summary = summary,
            icon = icon,
            enabled = enabled,
            titleColor = if (selected) colors.accent else Color.Unspecified,
            // The highlight is inset by 6 dp; the row gives those back so its text lines up
            // with every other row on the page.
            inset = HqCardInset - 6.dp,
        ) {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                if (selected) HqIcon(HqIcons.Check, tint = colors.accent, size = 22.dp)
            }
        }
    }
}

/** Row showing the chosen value; tapping it offers the alternatives in a dialog. */
@Composable
fun OverlayDropdownPreference(
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    var choosing by remember { mutableStateOf(false) }
    val chosen = items.getOrNull(selectedIndex)
    ArrowPreference(
        title = title,
        // The choice itself stands at the end of the row; repeating it underneath says nothing.
        summary = summary?.takeIf { it != chosen },
        icon = icon,
        enabled = enabled,
        value = chosen,
        onClick = { choosing = true },
    )
    OverlayDialog(show = choosing, title = title, onDismissRequest = { choosing = false }) {
        Column(
            Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            items.forEachIndexed { index, item ->
                RadioButtonPreference(
                    title = item,
                    selected = index == selectedIndex,
                    onClick = {
                        choosing = false
                        if (index != selectedIndex) onSelectedIndexChange(index)
                    },
                )
            }
        }
    }
}

/** A row's icon on a tile of its own colour, so a list can be scanned by its left edge. */
@Composable
fun IconBadge(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = ZeroTheme.colors.accent, size: Dp = 38.dp) {
    Box(
        modifier
            .size(size)
            .clip(rememberSquircleShape(size * 0.34f))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        HqIcon(icon, tint = tint, size = size * 0.55f)
    }
}

/** Section heading above a card, aligned with the text inside it. */
@Composable
fun SmallTitle(text: String) {
    KitText(
        text = tr(text),
        color = ZeroTheme.colors.contentMuted,
        style = ZeroTheme.typography.label.copy(fontFamily = HqFont),
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .padding(start = HqCardInset, end = HqCardInset, top = 14.dp, bottom = 10.dp)
            .semantics { heading() },
    )
}

/** Rounded card that holds a group of rows. */
@Composable
fun Card(
    insideMargin: PaddingValues,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Cards of glass draw their own edge.
    val edge = if (LocalCardGlass.current == null) Modifier.hairline(rememberSquircleShape(HqCardRadius)) else Modifier
    KitCard(modifier = modifier.then(edge), cornerRadius = HqCardRadius, contentPadding = insideMargin, content = content)
}

/** Page container. */
@Composable
fun Scaffold(topBar: @Composable () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    KitScaffold(topBar = topBar, content = content)
}

/**
 * The page every screen sits on: a collapsing title bar over the page surface, with an
 * optional coloured [wash] glowing down from the top edge.
 *
 * The wash is how a page shows the headset's state at a glance (see [ambienceTint]). It stays put
 * while content scrolls; the bar turns opaque as soon as [scrolled] reports that something is
 * underneath it. [bar] belongs with the state of the list on the page: whoever remembers the one
 * across navigation has to remember the other. The kit's backdrop plumbing is kept, so the title bar blur and HyperOS glass
 * settings work on every page.
 */
@Composable
fun PageScaffold(
    title: String,
    subtitle: String = "",
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomInset: Dp = 24.dp,
    wash: Color = Color.Unspecified,
    bar: PageBarState = rememberPageBarState(),
    scrolled: () -> Boolean,
    content: @Composable (PaddingValues) -> Unit,
) {
    val scrollBehavior = bar.kit
    bar.KeepInStep(scrolled)
    val backdrop = rememberTopBarBackdrop()
    val pageColor = ZeroTheme.colors.page
    val hasWash = wash != Color.Unspecified
    val washColor by animateColorAsState(if (hasWash) wash else Color.Transparent, tween(600), label = "wash")
    val barColor by animateColorAsState(
        if (hasWash && !scrolled()) pageColor.copy(alpha = 0f) else pageColor,
        label = "bar",
    )
    KitScaffold(
        modifier = Modifier.nestedScroll(bar.connection),
        topBar = {
            BlurredTopBar(backdrop, scrollBehavior) {
                KitTopAppBar(
                    title = tr(title),
                    largeTitle = tr(title),
                    subtitle = tr(subtitle),
                    color = if (backdrop != null) topBarColor(backdrop) else barColor,
                    navigationIcon = { if (onBack != null) KitBackButton(onBack) },
                    actions = actions,
                    scrollBehavior = scrollBehavior,
                    backdrop = backdrop,
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().topBarBlurSource(backdrop)) {
            if (washColor.alpha > 0f) {
                Canvas(Modifier.fillMaxSize()) {
                    val radius = size.width * 1.15f
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(washColor.copy(alpha = 0.30f), washColor.copy(alpha = 0.10f), Color.Transparent),
                            center = Offset(size.width * 0.5f, -radius * 0.12f),
                            radius = radius,
                        ),
                        size = Size(size.width, radius),
                    )
                }
            }
            content(
                PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + bottomInset,
                ),
            )
        }
    }
}

/** Collapsing page title bar. */
@Composable
fun TopAppBar(
    title: String,
    largeTitle: String = title,
    subtitle: String = "",
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: com.zeroui.kit.components.TopBarScroll,
) {
    KitTopAppBar(
        title = tr(title),
        largeTitle = tr(largeTitle),
        subtitle = tr(subtitle),
        navigationIcon = navigationIcon,
        actions = actions,
        scrollBehavior = scrollBehavior,
    )
}

/** Scroll behavior of [TopAppBar]. */
@Composable
fun MiuixScrollBehavior(): com.zeroui.kit.components.TopBarScroll = rememberKitTopBarScroll()

/** On/off switch control. */
@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    KitSwitch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier, enabled = enabled)
}

/** Text input. */
@Composable
fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    enabled: Boolean = true,
    singleLine: Boolean = false,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    KitTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = tr(label),
        enabled = enabled,
        singleLine = singleLine,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
    )
}

/** Slot button. */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    KitButton(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
}

/** Icon button. */
@Composable
fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    KitIconButton(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
}

/** Modal dialog with an optional title and summary. */
@Composable
fun OverlayDialog(
    show: Boolean,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    RaisedOnBlack {
        KitWindowDialog(
            show = show,
            title = title?.let { tr(it) },
            summary = summary?.let { tr(it) },
            onDismissRequest = onDismissRequest,
            content = content,
        )
    }
}

/**
 * A dialog paints itself with the page background. On a pure black page that leaves no visible
 * edge between the two, so there the dialog gets a surface of its own.
 */
@Composable
private fun RaisedOnBlack(content: @Composable () -> Unit) {
    val colors = MiuixTheme.colorScheme
    if (colors.background == Color.Black) {
        MiuixTheme(colors = remember(colors) { colors.copy(background = RaisedDark) }, content = content)
    } else {
        content()
    }
}

private val RaisedDark = Color(0xFF1B1B1E)
