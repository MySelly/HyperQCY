package dev.hyperqcy.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Card
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.LocalTabBarInset
import dev.hyperqcy.designsystem.PageBarState
import dev.hyperqcy.designsystem.PageScaffold
import dev.hyperqcy.designsystem.rememberPageBarState
import dev.hyperqcy.designsystem.SmallTitle

/** Where a page was left: its list, and the title bar that has to agree with it. */
@Stable
class PageScroll(val list: LazyListState, val bar: PageBarState)

@Composable
fun rememberPageScroll(): PageScroll {
    val list = rememberLazyListState()
    val bar = rememberPageBarState()
    return remember(list, bar) { PageScroll(list, bar) }
}

/** The scroll state of every page, kept above the navigation so that coming back finds it again. */
@Composable
fun rememberPageScrolls(): Map<SettingsDestination, PageScroll> =
    SettingsDestination.entries.associateWith { destination -> key(destination) { rememberPageScroll() } }

/**
 * One screen of the app: a large collapsing title over a scrolling column of groups.
 *
 * [wash] tints the top of the page with a soft glow. The headset's own pages pass the colour of
 * the current listening mode, so the state is visible before anything is read; everywhere else
 * it stays unset and the page is plain. [aboveTabBar] ends the list above the floating tab bar.
 */
@Composable
fun SettingsPageScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String = "",
    actions: @Composable RowScope.() -> Unit = {},
    scroll: PageScroll = rememberPageScroll(),
    wash: Color = Color.Unspecified,
    aboveTabBar: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val listState = scroll.list
    // One instance per list, so the bar does not start watching afresh on every recomposition.
    val scrolled = remember(listState) { { listState.canScrollBackward } }
    PageScaffold(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        actions = actions,
        bottomInset = 24.dp + if (aboveTabBar) LocalTabBarInset.current else 0.dp,
        wash = wash,
        bar = scroll.bar,
        scrolled = scrolled,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding(),
            ),
            content = content,
        )
    }
}

/**
 * A titled group of rows: a small caption over one rounded card that stacks every row.
 *
 * [key] must be unique on the page. Skip the group entirely when every row inside is gated
 * away: an empty card reads as a bug.
 */
fun LazyListScope.SettingsGroup(
    key: String,
    title: String? = null,
    rows: @Composable ColumnScope.() -> Unit,
) {
    item(key = "group-$key") {
        Column(modifier = Modifier.padding(bottom = 14.dp)) {
            if (title != null) SmallTitle(text = title)
            Card(insideMargin = PaddingValues(vertical = 6.dp), content = rows)
        }
    }
}

/** A free-standing element of a page (a chart, a note, a button) with the groups' spacing. */
fun LazyListScope.PageItem(
    key: String,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    item(key = "item-$key") {
        Column(modifier = Modifier.padding(bottom = 14.dp)) {
            if (title != null) SmallTitle(text = title)
            content()
        }
    }
}

/** The last failure, on top of whichever page is open; tapping it takes it away. */
fun LazyListScope.ErrorNotice(message: String, onDismiss: () -> Unit) {
    SettingsGroup(key = "error") {
        ArrowPreference(
            title = message,
            summary = "Tap to dismiss",
            icon = HqIcons.Warning,
            titleColor = ZeroTheme.colors.danger,
            onClick = onDismiss,
        )
    }
}
