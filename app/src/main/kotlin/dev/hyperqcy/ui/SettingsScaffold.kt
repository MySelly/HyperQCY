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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Card
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.PageScaffold
import dev.hyperqcy.designsystem.SmallTitle

/**
 * One screen of the app: a large collapsing title over a scrolling column of groups.
 *
 * [wash] tints the top of the page with a soft glow. The headset's own pages pass the colour of
 * the current listening mode, so the state is visible before anything is read; everywhere else
 * it stays unset and the page is plain.
 */
@Composable
fun SettingsPageScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String = "",
    actions: @Composable RowScope.() -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    wash: Color = Color.Unspecified,
    content: LazyListScope.() -> Unit,
) {
    PageScaffold(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        actions = actions,
        bottomInset = 24.dp,
        wash = wash,
        scrolled = { listState.canScrollBackward },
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
