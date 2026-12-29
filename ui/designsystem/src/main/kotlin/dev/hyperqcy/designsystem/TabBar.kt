package dev.hyperqcy.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeroui.kit.components.NavBarItem
import com.zeroui.kit.components.ZeroNavigationRail
import com.zeroui.kit.components.rememberIsWideWindow
import com.zeroui.kit.glass.BlurBackdrop
import com.zeroui.kit.glass.LiquidBottomTab
import com.zeroui.kit.glass.LiquidBottomTabs
import com.zeroui.kit.glass.LocalLiquidIntensity
import com.zeroui.kit.glass.blurSource
import com.zeroui.kit.glass.frostedEdge
import com.zeroui.kit.glass.frostedGlass
import com.zeroui.kit.glass.isLiquidEnabled
import com.zeroui.kit.glass.liquidSource
import com.zeroui.kit.glass.rememberBlurBackdrop
import com.zeroui.kit.glass.rememberLiquidBackdrop
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.theme.LocalIsDark
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.i18n.tr

/** One place of the app, as shown in the tab bar. */
@Immutable
data class TabItem(val label: String, val icon: ImageVector)

/** Space the floating tab bar covers at the bottom of the page; pages end their lists above it. */
val LocalTabBarInset = compositionLocalOf { 0.dp }

private val BarHeight = 66.dp
private val BarMargin = 10.dp

/**
 * The app's frame: the pages, and a floating bar to move between them.
 *
 * The bar belongs to the top level only. It leaves with [selectedIndex] -1, when a page is open
 * on top of a tab, and gives that page the whole screen. Wide windows get a rail at the side.
 */
@Composable
fun TabFrame(
    tabs: List<TabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    content: @Composable () -> Unit,
) {
    val shown = selectedIndex in tabs.indices
    if (rememberIsWideWindow()) {
        Row(Modifier.fillMaxSize().background(ZeroTheme.colors.page)) {
            if (shown) {
                ZeroNavigationRail(
                    items = tabs.map { NavBarItem(tr(it.label), it.icon) },
                    selectedIndex = selectedIndex,
                    onSelect = onSelect,
                )
            }
            Box(Modifier.weight(1f)) { content() }
        }
        return
    }
    val liquid = if (isLiquidEnabled()) rememberLiquidBackdrop() else null
    val frosted = rememberBlurBackdrop()
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .blurSource(frosted)
                .then(if (liquid != null) Modifier.liquidSource(liquid) else Modifier),
        ) {
            CompositionLocalProvider(LocalTabBarInset provides BarHeight + BarMargin * 2, content = content)
        }
        TabBarSlot(shown) {
            if (liquid != null) {
                LiquidBottomTabs(
                    selectedTabIndex = { selectedIndex.coerceAtLeast(0) },
                    onTabSelected = onSelect,
                    backdrop = liquid,
                    tabsCount = tabs.size,
                    barHeight = BarHeight,
                    activeColor = ZeroTheme.colors.accent,
                    intensity = LocalLiquidIntensity.current,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    tabs.forEachIndexed { index, tab ->
                        LiquidBottomTab(onClick = { onSelect(index) }) {
                            TabFace(tab, if (index == selectedIndex) ZeroTheme.colors.accent else ZeroTheme.colors.content, index == selectedIndex)
                        }
                    }
                }
            } else {
                FloatingTabBar(tabs, selectedIndex, onSelect, frosted)
            }
        }
    }
}

@Composable
private fun BoxScope.TabBarSlot(shown: Boolean, bar: @Composable () -> Unit) {
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(
        visible = shown,
        enter = if (reduced) fadeIn() else slideInVertically(spring(0.86f, 380f)) { it } + fadeIn(),
        exit = if (reduced) fadeOut() else slideOutVertically { it } + fadeOut(),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        // Content fades out under the bar instead of being cut by it.
        val page = ZeroTheme.colors.page
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(page.copy(alpha = 0f), page.copy(alpha = 0.92f))))
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = BarMargin),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.widthIn(max = 460.dp)) { bar() }
        }
    }
}

@Composable
private fun FloatingTabBar(
    tabs: List<TabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: BlurBackdrop?,
) {
    val colors = ZeroTheme.colors
    val dark = LocalIsDark.current
    val haptics = LocalHapticFeedback.current
    val reduced = LocalReducedMotion.current
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(BarHeight)
            .then(if (dark) Modifier else Modifier.shadow(14.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f)))
            .then(
                if (backdrop != null) {
                    Modifier
                        .clip(CircleShape)
                        .frostedGlass(backdrop, CircleShape, cardFill.copy(alpha = 0.62f))
                        .frostedEdge(backdrop, CircleShape, dark)
                } else {
                    Modifier.hqSurface(CircleShape)
                },
            )
            .padding(6.dp)
            .selectableGroup(),
    ) {
        val cell: Dp = maxWidth / tabs.size
        val offset by animateDpAsState(
            targetValue = cell * selectedIndex.coerceAtLeast(0),
            animationSpec = if (reduced) snap() else spring(dampingRatio = 0.76f, stiffness = 420f),
            label = "tab",
        )
        Box(
            Modifier
                .offset(x = offset)
                .size(cell, maxHeight)
                .clip(CircleShape)
                .background(colors.accent.copy(alpha = if (dark) 0.20f else 0.14f)),
        )
        Row {
            tabs.forEachIndexed { index, tab ->
                val selected = index == selectedIndex
                val tint by animateColorAsState(if (selected) colors.accent else colors.contentMuted, label = "tab-tint")
                Column(
                    modifier = Modifier
                        .size(cell, this@BoxWithConstraints.maxHeight)
                        .clip(CircleShape)
                        .selectable(selected = selected, role = Role.Tab) {
                            if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelect(index)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) { TabFace(tab, tint, selected) }
            }
        }
    }
}

@Composable
private fun TabFace(tab: TabItem, tint: Color, selected: Boolean) {
    HqIcon(tab.icon, tint = tint, size = 23.dp)
    Spacer(Modifier.height(3.dp))
    Text(
        text = tab.label,
        color = tint,
        fontSize = boundedSp(11.dp),
        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
