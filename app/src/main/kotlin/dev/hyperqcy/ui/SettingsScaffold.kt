package dev.hyperqcy.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.Card
import dev.hyperqcy.designsystem.PageScaffold
import dev.hyperqcy.designsystem.SmallTitle

/**
 * One MIUI/HyperOS Settings page.
 *
 * The chrome is identical on every screen: a collapsible large-title top bar over the page
 * surface, grouped preference cards and small grey group titles — the same visual grammar as
 * the first-party Settings app. The top bar itself comes from the design-system
 * [PageScaffold], so the appearance settings for blur and glass reach every page.
 */
@Composable
fun SettingsPageScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String = "",
    actions: @Composable RowScope.() -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    PageScaffold(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        actions = actions,
        bottomInset = 24.dp,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding(),
            ),
            content = content,
        )
    }
}

/**
 * A titled group of preference rows, laid out the way miuix's settings example does:
 * a small grey caption over one rounded card that stacks every row inside it.
 *
 * [key] must be unique on the page. Skip the group entirely when every row inside is
 * gated away — an empty card reads as a bug in HyperOS Settings.
 */
fun LazyListScope.SettingsGroup(
    key: String,
    title: String? = null,
    rows: @Composable ColumnScope.() -> Unit,
) {
    item(key = "group-$key") {
        Column(modifier = Modifier.padding(bottom = 12.dp)) {
            if (title != null) {
                SmallTitle(text = title)
            }
            Card(
                insideMargin = PaddingValues(0.dp),
                content = rows,
            )
        }
    }
}
