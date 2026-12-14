package dev.hyperqcy.hyperos.hook

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.hyperqcy.hyperos.integration.EarbudState
import dev.hyperqcy.hyperos.integration.MiLinkCardPresentationId
import dev.hyperqcy.hyperos.integration.NoiseMode
import dev.hyperqcy.hyperos.integration.QcyEarbudAdapter

/**
 * Appends a HyperQCY information section to the stock MiLink headset card.
 *
 * The host card keeps its native layout, artwork and controls; this adapter only adds a
 * detail block and never replaces or reorders host views. Everything it shows is read from the
 * shared [EarbudState] snapshot, so the card cannot claim a value the session has not reported
 * (for example, a missing case percentage stays hidden instead of becoming 0%).
 *
 * Mounting is deliberately best-effort. MiLink's detail hierarchy is host-owned and may change
 * between releases, so an unrecognised container simply yields no binding and the stock card
 * remains exactly as Xiaomi shipped it.
 */
internal object QcyHeadsetCardAdapter : MiLinkCardAdapter {
    override val presentationId: MiLinkCardPresentationId =
        MiLinkCardPresentationId(QcyEarbudAdapter.MILINK_CARD_PRESENTATION_ID)

    override fun bind(
        root: View,
        address: String,
        environment: MiLinkCardEnvironment,
    ): MiLinkCardBinding? {
        val container = root.cardContentContainer() ?: return null
        val header = TextView(root.context).apply {
            text = HEADER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(root.context.themeColor(android.R.attr.textColorPrimary, Color.GRAY))
        }
        val details = TextView(root.context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(root.context.themeColor(android.R.attr.textColorSecondary, Color.GRAY))
        }
        val section = LinearLayout(root.context).apply {
            orientation = LinearLayout.VERTICAL
            val horizontal = dp(root.context, 16)
            setPadding(horizontal, dp(root.context, 12), horizontal, dp(root.context, 12))
            addView(header)
            addView(details)
        }
        val attached = runCatching {
            container.addView(
                section,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
            true
        }.getOrDefault(false)
        if (!attached) return null
        return SectionBinding(container, section, details)
    }

    private class SectionBinding(
        private val container: ViewGroup,
        private val section: View,
        private val details: TextView,
    ) : MiLinkCardBinding {
        override fun render(state: EarbudState) {
            val lines = buildList {
                val battery = state.battery
                val cells = listOfNotNull(
                    battery.left.percent?.let { "L $it%" },
                    battery.right.percent?.let { "R $it%" },
                    battery.case?.percent?.let { "Case $it%" },
                )
                if (cells.isNotEmpty()) add(cells.joinToString(" · "))
                state.noiseMode?.let { add(noiseLabel(it)) }
                state.adapter?.displayName?.let(::add)
                add(if (state.connected) "Connected" else "Session unavailable")
            }
            details.text = lines.joinToString("\n")
        }

        override fun unbind() {
            runCatching { container.removeView(section) }
        }
    }

    private fun noiseLabel(mode: NoiseMode): String = when (mode) {
        NoiseMode.ANC -> "Noise cancelling"
        NoiseMode.TRANSPARENCY -> "Transparency"
        NoiseMode.WIND -> "Wind noise reduction"
        NoiseMode.OFF -> "Noise cancelling off"
    }

    private const val HEADER = "HyperQCY"

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun Context.themeColor(attribute: Int, fallback: Int): Int {
        val value = TypedValue()
        if (!theme.resolveAttribute(attribute, value, true)) return fallback
        return if (value.resourceId != 0) {
            resources.getColor(value.resourceId, theme)
        } else {
            value.data
        }
    }
}

/**
 * Finds the scrollable content column that owns the card body.
 *
 * MiLink's detail window is a scrolling column; appending to the scroll content keeps the
 * section laid out below the stock rows instead of overlapping or clipping them. A plain
 * vertical container is the fallback, and a hierarchy with neither shape yields null so the
 * adapter never insets itself into an unknown layout.
 */
private fun View.cardContentContainer(): ViewGroup? {
    var scrollContent: ViewGroup? = null
    var verticalColumn: ViewGroup? = null
    fun visit(view: View) {
        if (view !is ViewGroup) return
        if (scrollContent == null && view is ScrollView && view.childCount > 0) {
            scrollContent = view.getChildAt(0) as? ViewGroup
        }
        if (verticalColumn == null &&
            view is LinearLayout &&
            view.orientation == LinearLayout.VERTICAL
        ) {
            verticalColumn = view
        }
        for (index in 0 until view.childCount) visit(view.getChildAt(index))
    }
    visit(this)
    return scrollContent ?: verticalColumn
}
