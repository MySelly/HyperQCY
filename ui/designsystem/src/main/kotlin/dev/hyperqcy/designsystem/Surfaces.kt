package dev.hyperqcy.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.glass.rememberSquircleShape
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.ZeroTheme

/*
 * The parts of the interface that are HyperQCY's own: the sliding mode selector, choice chips,
 * quick tiles and buttons. They take every colour from [ZeroTheme], so dynamic colour, the
 * accent picker and the Material family reach them like any other component.
 */

/** Quiet fill for controls that sit on a card. */
val controlFill: Color
    @Composable get() = ZeroTheme.colors.content.copy(alpha = 0.07f)

/** Black or white, whichever reads better on [fill]. */
fun readableOn(fill: Color): Color = if (fill.luminance() > 0.42f) Color(0xFF0B0D10) else Color.White

/** One option of a [ModeSelector]. */
@Immutable
data class ModeOption(val label: String, val icon: ImageVector? = null)

/**
 * Sliding selector for two to five options of equal weight, e.g. the noise modes.
 *
 * The thumb travels to the new choice instead of blinking there, which shows what changed.
 * [selectedIndex] -1 means the headset reported none of them; no option is highlighted then.
 */
@Composable
fun ModeSelector(
    options: List<ModeOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = ZeroTheme.colors.accent,
    height: Dp = if (options.any { it.icon != null }) 76.dp else 46.dp,
) {
    if (options.isEmpty()) return
    val reducedMotion = LocalReducedMotion.current
    val haptics = LocalHapticFeedback.current
    val shape = rememberSquircleShape(22.dp)
    val thumbShape = rememberSquircleShape(18.dp)
    val thumbColor by animateColorAsState(tint, label = "mode-thumb")
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(controlFill)
            .padding(4.dp)
            .selectableGroup(),
    ) {
        val cell = maxWidth / options.size
        val target = cell * selectedIndex.coerceAtLeast(0)
        val thumbOffset by animateDpAsState(
            targetValue = target,
            animationSpec = if (reducedMotion) {
                androidx.compose.animation.core.snap()
            } else {
                spring(dampingRatio = 0.78f, stiffness = 420f)
            },
            label = "mode-offset",
        )
        if (selectedIndex in options.indices) {
            Box(
                Modifier
                    .offset(x = thumbOffset)
                    .size(cell, maxHeight)
                    .clip(thumbShape)
                    .background(thumbColor),
            )
        }
        Row {
            options.forEachIndexed { index, option ->
                val selected = index == selectedIndex
                val color by animateColorAsState(
                    if (selected) readableOn(tint) else ZeroTheme.colors.contentMuted,
                    label = "mode-label",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(this@BoxWithConstraints.maxHeight)
                        .clip(thumbShape)
                        .selectable(selected = selected, role = Role.RadioButton) {
                            if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelect(index)
                        }
                        .padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (option.icon != null) {
                        HqIcon(option.icon, tint = color)
                        Spacer(Modifier.height(5.dp))
                    }
                    Text(
                        text = option.label,
                        color = color,
                        fontSize = if (options.size > 3) 11.5.sp else 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Wrapping row of pill-shaped choices; for short names such as presets and timers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoiceChips(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { index, label ->
            ChoiceChip(label, selected = index == selectedIndex, enabled = enabled) { onSelect(index) }
        }
    }
}

/** A single pill of [ChoiceChips]. */
@Composable
fun ChoiceChip(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = ZeroTheme.colors
    val haptics = LocalHapticFeedback.current
    val fill by animateColorAsState(if (selected) colors.accent else controlFill, label = "chip")
    Box(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .background(fill)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onClick()
            }
            .heightIn(min = 40.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) readableOn(colors.accent) else colors.content,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/**
 * Quick toggle for the home page: what it is, whether it is on, one tap to change it.
 *
 * On fills the tile with the accent's tint; off leaves it as quiet as the page's cards.
 */
@Composable
fun QuickTile(
    title: String,
    state: String,
    icon: ImageVector,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ZeroTheme.colors
    val haptics = LocalHapticFeedback.current
    val fill by animateColorAsState(
        if (checked) colors.accent.copy(alpha = 0.20f).compositeOver(colors.card) else colors.card,
        label = "tile",
    )
    val badge by animateColorAsState(if (checked) colors.accent else controlFill, label = "tile-badge")
    Row(
        modifier = modifier
            .clip(rememberSquircleShape(HqCardRadius))
            .background(fill)
            .toggleable(value = checked, role = Role.Switch) {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onToggle(it)
            }
            .heightIn(min = 76.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(badge),
            contentAlignment = Alignment.Center,
        ) {
            HqIcon(icon, tint = if (checked) readableOn(colors.accent) else colors.contentMuted, size = 22.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.content,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = state,
                color = if (checked) colors.accent else colors.contentMuted,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Weight of an [ActionButton]. */
enum class ActionStyle {
    /** The one thing this page is for. */
    Primary,

    /** Everything else. */
    Quiet,

    /** Cannot be undone. */
    Danger,
}

/** Full-height pill button with a label and an optional icon. */
@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ActionStyle = ActionStyle.Quiet,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = ZeroTheme.colors
    val fill = when (style) {
        ActionStyle.Primary -> colors.accent
        ActionStyle.Quiet -> controlFill
        ActionStyle.Danger -> colors.danger.copy(alpha = 0.16f)
    }
    val content = when (style) {
        ActionStyle.Primary -> readableOn(colors.accent)
        ActionStyle.Quiet -> colors.content
        ActionStyle.Danger -> lerp(colors.danger, colors.content, 0.15f)
    }
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .background(fill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 50.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            HqIcon(icon, tint = content, size = 20.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = content,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

/** Explains something inside a card without looking like a setting. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, icon: ImageVector? = HqIcons.Info, tint: Color = Color.Unspecified) {
    val color = if (tint == Color.Unspecified) ZeroTheme.colors.contentMuted else tint
    Row(modifier.fillMaxWidth().padding(horizontal = HqCardInset, vertical = 12.dp)) {
        if (icon != null) {
            HqIcon(icon, tint = color, size = 18.dp)
            Spacer(Modifier.width(12.dp))
        }
        Text(text = text, color = color, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}
