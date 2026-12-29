package dev.hyperqcy.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import com.zeroui.kit.components.TopBarScroll
import com.zeroui.kit.components.rememberTopBarScrollBehavior

/** How far under the bar the page is assumed to be when only "something is there" is known. */
private const val COVERED_PX = 2_000f

/** Far more than any bar can shrink; the bar stops at its own limit. */
private const val COLLAPSE_PX = 100_000f

/**
 * Where the title bar of one page stands: open or collapsed, and how far the page has gone under it.
 *
 * The kit's bar only learns about scrolling from the drags that pass through it. A page that comes
 * back with its list already scrolled, or a list moved by the keyboard, never tells it, and then an
 * open, see-through title sits on top of the rows. So this is kept next to the page's list state,
 * and [KeepInStep] tells the bar whatever it has missed.
 */
@Stable
class PageBarState internal constructor(internal val kit: TopBarScroll) {
    /** The same sum the kit keeps privately: zero at the top of the page, negative below it. */
    internal var contentOffset by mutableFloatStateOf(0f)
        private set

    internal val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            kit.nestedScrollConnection.onPreScroll(available, source)

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            contentOffset += consumed.y
            return kit.nestedScrollConnection.onPostScroll(consumed, available, source)
        }

        override suspend fun onPreFling(available: Velocity): Velocity =
            kit.nestedScrollConnection.onPreFling(available)

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
            kit.nestedScrollConnection.onPostFling(consumed, available)
    }

    /** The page is under the bar and the bar does not know: collapse it and count the distance. */
    private fun cover() {
        connection.onPreScroll(Offset(0f, -COLLAPSE_PX), NestedScrollSource.SideEffect)
        connection.onPostScroll(Offset(0f, -COVERED_PX - contentOffset), Offset.Zero, NestedScrollSource.SideEffect)
    }

    /** The page is at its top again: whatever the count drifted to is over. */
    private fun rest() {
        connection.onPostScroll(Offset(0f, -contentOffset), Offset.Zero, NestedScrollSource.SideEffect)
    }

    @Composable
    internal fun KeepInStep(scrolled: () -> Boolean) {
        LaunchedEffect(this, scrolled) {
            // The bar knows how far it can shrink only after it has been laid out once.
            withFrameNanos { }
            snapshotFlow {
                val under = scrolled()
                when {
                    under && contentOffset >= 0f -> Step.Cover
                    !under && contentOffset != 0f -> Step.Rest
                    else -> Step.None
                }
            }.collect { step ->
                when (step) {
                    Step.Cover -> cover()
                    Step.Rest -> rest()
                    Step.None -> Unit
                }
            }
        }
    }

    private enum class Step { Cover, Rest, None }
}

@Composable
fun rememberPageBarState(): PageBarState {
    val kit = rememberTopBarScrollBehavior()
    return remember(kit) { PageBarState(kit) }
}
