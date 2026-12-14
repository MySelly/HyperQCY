package dev.hyperqcy.designsystem

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.zeroui.kit.components.ArrowPreference as KitArrowPreference
import com.zeroui.kit.components.Button as KitButton
import com.zeroui.kit.components.Card as KitCard
import com.zeroui.kit.components.DropdownPreference as KitDropdownPreference
import com.zeroui.kit.components.IconButton as KitIconButton
import com.zeroui.kit.components.RadioPreference as KitRadioPreference
import com.zeroui.kit.components.Scaffold as KitScaffold
import com.zeroui.kit.components.SectionTitle as KitSectionTitle
import com.zeroui.kit.components.SliderPreference as KitSliderPreference
import com.zeroui.kit.components.Switch as KitSwitch
import com.zeroui.kit.components.SwitchPreference as KitSwitchPreference
import com.zeroui.kit.components.Text as KitText
import com.zeroui.kit.components.TextField as KitTextField
import com.zeroui.kit.components.TopAppBar as KitTopAppBar
import com.zeroui.kit.components.WindowDialog as KitWindowDialog
import com.zeroui.kit.components.rememberTopBarScrollBehavior as rememberKitTopBarScroll
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.i18n.tr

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
        style = style ?: ZeroTheme.typography.body,
        fontSize = fontSize,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = overflow,
    )
}

/** Navigation row. */
@Composable
fun ArrowPreference(
    title: String,
    summary: String? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    titleColor: Color = Color.Unspecified,
    startAction: @Composable (() -> Unit)? = null,
    endActions: @Composable RowScope.() -> Unit = {},
) {
    KitArrowPreference(
        title = tr(title),
        summary = summary?.let { tr(it) },
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        titleColor = titleColor,
        startAction = startAction,
        endActions = endActions,
    )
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
) {
    KitSwitchPreference(
        checked = checked,
        onCheckedChange = onCheckedChange,
        title = tr(title),
        modifier = modifier,
        summary = summary?.let { tr(it) },
        enabled = enabled,
    )
}

/** Row with a slider underneath. */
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
) {
    KitSliderPreference(
        value = value,
        onValueChange = onValueChange,
        title = tr(title),
        summary = summary?.let { tr(it) },
        valueText = valueText?.let { tr(it) },
        valueRange = valueRange,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
    )
}

/** Row that selects one of several mutually exclusive options. */
@Composable
fun RadioButtonPreference(
    title: String,
    selected: Boolean,
    onClick: (() -> Unit)?,
    summary: String? = null,
    enabled: Boolean = true,
) {
    KitRadioPreference(
        title = tr(title),
        selected = selected,
        onClick = onClick,
        summary = summary?.let { tr(it) },
        enabled = enabled,
    )
}

/** Row that selects one value from a dropdown. */
@Composable
fun OverlayDropdownPreference(
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
) {
    KitDropdownPreference(
        items = items.map { tr(it) },
        selectedIndex = selectedIndex,
        onSelectedIndexChange = onSelectedIndexChange,
        title = tr(title),
        summary = summary?.let { tr(it) },
        enabled = enabled,
    )
}

/**
 * Group heading above a card.
 *
 * The lists inset their cards by 12 dp and each row by 16 dp, so the heading is inset by the
 * same 16 dp: 12 + 16 puts it exactly over the card's text instead of 12 dp further right.
 */
@Composable
fun SmallTitle(text: String) {
    KitSectionTitle(
        text = tr(text),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Rounded card that holds a group of rows. */
@Composable
fun Card(
    insideMargin: PaddingValues,
    content: @Composable ColumnScope.() -> Unit,
) {
    KitCard(contentPadding = insideMargin, content = content)
}

/** Page container. */
@Composable
fun Scaffold(topBar: @Composable () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    KitScaffold(topBar = topBar, content = content)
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
    KitWindowDialog(
        show = show,
        title = title?.let { tr(it) },
        summary = summary?.let { tr(it) },
        onDismissRequest = onDismissRequest,
        content = content,
    )
}
