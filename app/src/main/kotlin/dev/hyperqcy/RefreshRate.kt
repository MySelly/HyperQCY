package dev.hyperqcy

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import com.zeroui.kit.components.HighRefreshRate
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Applies the chosen display refresh rate to the activity window.
 *
 * Requests both the display mode and the refresh rate: some OEM builds ignore
 * `preferredDisplayModeId` on its own but honour `preferredRefreshRate`, and the pair is
 * what the display mode picker ends up using. Modes are matched by their shorter and
 * longer screen edges so a portrait/landscape width swap cannot hide every mode.
 */
@Composable
fun ApplyRefreshRate(preference: Int) {
    val view = LocalView.current
    DisposableEffect(view, preference) {
        val activity = view.context.findActivity() ?: return@DisposableEffect onDispose { }
        val window = activity.window
        val original = window.attributes
        val previousModeId = original.preferredDisplayModeId
        val previousRefreshRate = original.preferredRefreshRate
        val previousPowerSavings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            runCatching { window.isFrameRatePowerSavingsBalanced }.getOrNull()
        } else {
            null
        }

        fun apply() {
            val modes = sameSizeModes(window)
            if (modes.size < 2) return
            val target = when {
                preference == HighRefreshRate.SYSTEM -> null
                preference == HighRefreshRate.MAX -> modes.maxBy { it.refreshRate }
                else -> modes.minBy { abs(it.refreshRate - preference) }
            }
            val modeId = target?.modeId ?: 0
            val refreshRate = target?.refreshRate ?: 0f
            val attributes = window.attributes
            if (
                attributes.preferredDisplayModeId != modeId ||
                attributes.preferredRefreshRate != refreshRate
            ) {
                attributes.preferredDisplayModeId = modeId
                attributes.preferredRefreshRate = refreshRate
                window.attributes = attributes
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                runCatching {
                    window.setFrameRatePowerSavingsBalanced(preference == HighRefreshRate.SYSTEM)
                }
            }
        }

        // Attributes set before the decor view is attached can be dropped by the window
        // manager, so apply now and once more when the view attaches.
        apply()
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = apply()
            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        view.addOnAttachStateChangeListener(attachListener)
        view.post { apply() }

        // Mode ids belong to a display configuration; after a resolution or fold change
        // the old id may point at nothing.
        val displayManager = view.context.getSystemService(DisplayManager::class.java)
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == view.display?.displayId) apply()
            }
        }
        displayManager?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))

        onDispose {
            displayManager?.unregisterDisplayListener(displayListener)
            view.removeOnAttachStateChangeListener(attachListener)
            val attributes = window.attributes
            attributes.preferredDisplayModeId = previousModeId
            attributes.preferredRefreshRate = previousRefreshRate
            window.attributes = attributes
            previousPowerSavings?.let {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    runCatching { window.setFrameRatePowerSavingsBalanced(it) }
                }
            }
        }
    }
}

/** Refresh rates offered by the activity's display, descending; empty when there is only one. */
@Composable
fun rememberSupportedRefreshRates(): List<Int> {
    val view = LocalView.current
    return remember(view) {
        val window = view.context.findActivity()?.window ?: return@remember emptyList()
        sameSizeModes(window)
            .map { it.refreshRate.roundToInt() }
            .distinct()
            .sortedDescending()
            .takeIf { it.size >= 2 }
            .orEmpty()
    }
}

private fun sameSizeModes(window: Window): List<Display.Mode> {
    val display = displayOf(window) ?: return emptyList()
    val current = display.mode ?: return emptyList()
    val short = minOf(current.physicalWidth, current.physicalHeight)
    val long = maxOf(current.physicalWidth, current.physicalHeight)
    return display.supportedModes.filter {
        minOf(it.physicalWidth, it.physicalHeight) == short &&
            maxOf(it.physicalWidth, it.physicalHeight) == long
    }
}

@Suppress("DEPRECATION")
private fun displayOf(window: Window): Display? =
    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) window.context.display else null)
        ?: window.windowManager.defaultDisplay

private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
