package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqCardInset
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.protocol.TouchTest
import dev.hyperqcy.ui.SettingsGroup
import kotlinx.coroutines.delay

/**
 * Touch check (APK `TouchCheckActivity`) — turns test mode on while the screen is
 * open and lights up the row for every gesture the headset reports on cmd 13.
 *
 * The APK's 60-second idle timer is reproduced: any report restarts it, and once it
 * expires the "Keep testing" button re-arms it exactly the way the exit dialog's OK
 * button does (`setTestMode(mac, true)`).
 */
fun LazyListScope.SettingsTouchCheckPage(
    event: Int?,
    pulse: Int,
    onTestMode: (Boolean) -> Unit,
) {
    SettingsGroup(key = "touchcheck") {
        TouchCheckSession(onTestMode)
        TouchCheckStatus(event, pulse, onTestMode)
    }

    SettingsGroup(key = "touchcheck-gestures", title = "Gestures") {
        val detected = if (event == null || event == TouchTest.REPORT_ON || event == TouchTest.REPORT_OFF) {
            null
        } else {
            event
        }
        for (id in TouchTest.gestureIds) {
            val hit = id == detected
            ArrowPreference(
                title = TouchTest.gestureLabel(id) ?: "Gesture $id",
                value = if (hit) "Detected" else null,
                icon = if (hit) HqIcons.Check else HqIcons.Touch,
                titleColor = if (hit) ZeroTheme.colors.accent else Color.Unspecified,
            )
        }
    }
}

/** `setTestMode(mac, true)` on open, `setTestMode(mac, false)` on close. */
@Composable
private fun TouchCheckSession(onTestMode: (Boolean) -> Unit) {
    LaunchedEffect(Unit) { onTestMode(true) }
    DisposableEffect(Unit) {
        onDispose { onTestMode(false) }
    }
}

/** Tip, last report and the idle-timer row. */
@Composable
private fun TouchCheckStatus(event: Int?, pulse: Int, onTestMode: (Boolean) -> Unit) {
    var idle by remember { mutableStateOf(false) }
    LaunchedEffect(event, pulse) {
        // A `REPORT_OFF` is the device's own timer expiring, the same edge the APK's
        // handler turns into the exit dialog.
        idle = event == TouchTest.REPORT_OFF
        if (!idle) {
            delay(TouchTest.IDLE_TIMEOUT_MILLIS)
            idle = true
        }
        // Any report — even the same gesture twice — restarts the idle timer.
    }

    Note(
        "Tap each gesture on the earbuds while this screen is open. " +
            "The matching row lights up when the touch is received.",
    )

    ArrowPreference(
        title = "Last touch",
        summary = if (event != null) {
            listOfNotNull(
                touchTestEventLabel(event),
                "report #$pulse".takeIf { pulse > 0 },
            ).joinToString(" · ")
        } else {
            "Waiting for a touch…"
        },
    )

    if (idle) {
        Note(
            "No touches have been received for a while. " +
                "Still testing? Press Keep testing to continue.",
            icon = HqIcons.Warning,
        )
        ActionButton(
            text = "Keep testing",
            style = ActionStyle.Primary,
            onClick = {
                idle = false
                onTestMode(true)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HqCardInset, vertical = 8.dp),
        )
    }
}

/** Human label for a cmd-13 report value. */
private fun touchTestEventLabel(event: Int): String = when (event) {
    TouchTest.REPORT_ON -> "Touch registered"
    TouchTest.REPORT_OFF -> "No touches for 60 seconds"
    else -> TouchTest.gestureLabel(event) ?: "Gesture $event"
}
