package dev.hyperqcy.ui.island

import android.animation.TimeInterpolator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.hyperqcy.R
import dev.hyperqcy.hyperos.bridge.ModuleContract
import dev.hyperqcy.protocol.BatteryStatus
import dev.hyperqcy.ui.batterySummary

/**
 * The connection island HyperQCY draws itself.
 *
 * Newer HyperOS builds render this capsule from `com.xiaomi.bluetooth`; ROMs that removed that
 * app have no native host left, so the app paints the same thing over the status bar with an
 * `TYPE_APPLICATION_OVERLAY` window. It is deliberately dumb: a black capsule with the headset
 * name and a three-slot battery readout that slides in under the status bar and fades away on
 * its own, the way the AirPods card behaves.
 *
 * The window is not focusable or touchable, so it never steals input from whatever is on screen.
 */
object IslandOverlay {
    /** How long the capsule stays before it fades out. */
    private const val HOLD_MILLIS = 3_800L

    private val handler = Handler(Looper.getMainLooper())
    private val interpolator: TimeInterpolator = DecelerateInterpolator(1.6f)

    private var manager: WindowManager? = null
    private var attached: View? = null

    /** True when the one-time "Display over other apps" grant is in place. */
    fun canShow(context: Context): Boolean =
        runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

    /**
     * True when the app should draw the capsule itself.
     *
     * Builds that ship `com.xiaomi.bluetooth` already render the native island for a connected
     * headset, so drawing on top of it would stack two cards. The drawn capsule is therefore
     * only used when that app is missing, which is exactly the ROMs with no native host left.
     */
    fun shouldDraw(context: Context): Boolean =
        canShow(context) && runCatching {
            context.packageManager.getPackageInfo(ModuleContract.NATIVE_HEADSET_PACKAGE, 0)
        }.isFailure

    /**
     * Shows the capsule for [deviceName], with [battery] when the headset has reported it.
     *
     * Safe to call from any thread and from a service. A second call replaces the first, so a
     * reconnect never stacks two windows.
     */
    fun show(context: Context, deviceName: String, battery: BatteryStatus? = null) {
        if (!canShow(context)) return
        val app = context.applicationContext ?: context
        handler.post {
            val windowManager = app.getSystemService(WindowManager::class.java) ?: return@post
            manager = windowManager
            dismissNow(windowManager)
            val view = buildCapsule(app, deviceName, battery) ?: return@post
            runCatching { windowManager.addView(view, layoutParams(app)) }
                .onFailure { return@post }
            attached = view
            animateIn(view)
            handler.postDelayed(
                { dismissNow(windowManager) },
                HOLD_MILLIS,
            )
        }
    }

    /** Removes the capsule immediately, if one is showing. */
    fun hide() {
        handler.post { manager?.let(::dismissNow) }
    }

    private fun dismissNow(windowManager: WindowManager) {
        val view = attached ?: return
        attached = null
        view.animate().cancel()
        view.animate()
            .alpha(0f)
            .scaleX(0.94f)
            .scaleY(0.94f)
            .setDuration(FADE_MILLIS)
            .setInterpolator(interpolator)
            .withEndAction { runCatching { windowManager.removeViewImmediate(view) } }
            .start()
    }

    private fun animateIn(view: ViewGroup) {
        val slide = dp(view.context, 18)
        view.alpha = 0f
        view.scaleX = 0.86f
        view.scaleY = 0.86f
        view.translationY = -slide.toFloat()
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(ENTER_MILLIS)
            .setInterpolator(interpolator)
            .start()

        // The battery detail fades in a beat later, so the capsule first reads as the name.
        for (index in 1 until view.childCount) {
            val detail = view.getChildAt(index)
            detail.alpha = 0f
            detail.translationX = dp(view.context, 8).toFloat()
            detail.animate()
                .alpha(1f)
                .translationX(0f)
                .setStartDelay(DETAIL_DELAY_MILLIS)
                .setDuration(ENTER_MILLIS)
                .setInterpolator(interpolator)
                .start()
        }
    }

    private fun buildCapsule(
        context: Context,
        deviceName: String,
        battery: BatteryStatus?,
    ): ViewGroup? {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 14), dp(context, 9), dp(context, 16), dp(context, 9))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(context, 28).toFloat()
                setColor(CAPSULE_COLOR)
            }
            elevation = dp(context, 14).toFloat()
            clipToOutline = true
        }

        row.addView(
            ImageView(context).apply {
                setImageResource(R.drawable.ic_stat_headset)
                setColorFilter(Color.WHITE)
                contentDescription = null
                layoutParams = LinearLayout.LayoutParams(dp(context, 22), dp(context, 22)).apply {
                    marginEnd = dp(context, 10)
                }
            },
        )

        val text = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        text.addView(
            TextView(context).apply {
                this.text = deviceName
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        val summary = battery?.let(::batterySummary)
        if (summary != null) {
            text.addView(
                TextView(context).apply {
                    this.text = summary
                    setTextColor(DETAIL_COLOR)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    maxLines = 1
                },
            )
        }
        row.addView(
            text,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val cells = battery?.let(::cellsOf).orEmpty()
        if (cells.isNotEmpty()) {
            row.addView(
                BatteryMeterView(context, cells).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        dp(context, 14),
                    ).apply {
                        marginStart = dp(context, 12)
                    }
                },
            )
        }
        return row
    }

    /** L/R/case cells for separate reporting; a single cell for aggregate firmware (the H3). */
    private fun cellsOf(battery: BatteryStatus): List<BatteryMeterView.Cell> =
        if (battery.isAggregate) {
            listOf(BatteryMeterView.Cell(battery.leftPercent, battery.leftCharging))
        } else {
            buildList {
                add(BatteryMeterView.Cell(battery.leftPercent, battery.leftCharging))
                add(BatteryMeterView.Cell(battery.rightPercent, battery.rightCharging))
                // No case (or a case that reports nothing) reads as 0 on the wire; skip the
                // cell rather than drawing an empty case battery.
                if (battery.hasCase) {
                    add(BatteryMeterView.Cell(battery.casePercent, battery.caseCharging))
                }
            }
        }

    private fun layoutParams(context: Context): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = statusBarHeight(context) + dp(context, 6)
            title = "HyperQCY connection island"
        }
    }

    private fun statusBarHeight(context: Context): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else dp(context, 28)
    }

    internal fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    private const val ENTER_MILLIS = 280L
    private const val DETAIL_DELAY_MILLIS = 120L
    private const val FADE_MILLIS = 180L
    private const val CAPSULE_COLOR = 0xF2141414.toInt()
    private const val DETAIL_COLOR = 0xB3FFFFFF.toInt()
}

/**
 * Three little batteries, each filled by its own percentage.
 *
 * A rounded track with a proportionally filled body reads faster than a percentage string when
 * the capsule is only on screen for a few seconds.
 */
internal class BatteryMeterView(
    context: Context,
    private val cells: List<Cell>,
) : View(context) {
    data class Cell(val percent: Int, val charging: Boolean)

    private val density = resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TRACK_COLOR }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val body = RectF()
    private val nub = RectF()

    private val cellWidth = (22 * density).toInt()
    private val cellHeight = (11 * density).toInt()
    private val gap = (5 * density).toInt()
    private val nubWidth = (2 * density).toInt()
    private val radius = 3 * density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = cells.size * (cellWidth + nubWidth + gap) - gap
        setMeasuredDimension(width.coerceAtLeast(0), cellHeight)
    }

    override fun onDraw(canvas: Canvas) {
        var x = 0f
        for (cell in cells) {
            val top = (height - cellHeight) / 2f
            body.set(x, top, x + cellWidth, top + cellHeight)
            canvas.drawRoundRect(body, radius, radius, trackPaint)

            val percent = cell.percent.coerceIn(0, 100)
            fillPaint.color = fillColor(percent, cell.charging)
            val inset = 1.5f * density
            val usable = (cellWidth - inset * 2).coerceAtLeast(0f)
            val filled = usable * percent / 100f
            if (filled > 0f) {
                body.set(
                    x + inset,
                    top + inset,
                    x + inset + filled.coerceAtLeast(radius),
                    top + cellHeight - inset,
                )
                canvas.drawRoundRect(body, radius * 0.7f, radius * 0.7f, fillPaint)
            }

            nub.set(
                x + cellWidth + 0.5f * density,
                top + cellHeight * 0.28f,
                x + cellWidth + nubWidth.toFloat(),
                top + cellHeight * 0.72f,
            )
            canvas.drawRoundRect(nub, 1f * density, 1f * density, trackPaint)

            x += cellWidth + nubWidth + gap
        }
    }

    private fun fillColor(percent: Int, charging: Boolean): Int = when {
        charging -> CHARGING_COLOR
        percent <= 15 -> LOW_COLOR
        percent <= 30 -> MEDIUM_COLOR
        else -> Color.WHITE
    }

    private companion object {
        const val TRACK_COLOR = 0x33FFFFFF
        const val CHARGING_COLOR = 0xFF7BD97B.toInt()
        const val LOW_COLOR = 0xFFFF5A5A.toInt()
        const val MEDIUM_COLOR = 0xFFFFB74D.toInt()
    }
}
