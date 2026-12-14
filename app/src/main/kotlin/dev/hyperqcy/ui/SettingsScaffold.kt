package dev.hyperqcy.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.Card
import dev.hyperqcy.designsystem.IconButton
import dev.hyperqcy.designsystem.MiuixScrollBehavior
import dev.hyperqcy.designsystem.Scaffold
import dev.hyperqcy.designsystem.SmallTitle
import dev.hyperqcy.designsystem.TopAppBar
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * One MIUI/HyperOS Settings page.
 *
 * The chrome is identical on every screen: a collapsible large-title top bar over a
 * black background, grouped preference cards and small grey group titles — the same
 * visual grammar as the first-party Settings app.
 */
@Composable
fun SettingsPageScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    subtitle: String = "",
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        topBar = {
            TopAppBar(
                title = title,
                largeTitle = title,
                subtitle = subtitle,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Back,
                                contentDescription = "Back",
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                },
                actions = actions,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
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