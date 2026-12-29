package dev.hyperqcy.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

/**
 * Whether the app may post notifications, and the two ways to change that.
 *
 * [request] shows the system dialog, which Android stops showing after two refusals;
 * [openSettings] works at any time.
 */
data class NotificationPermissionState(
    val granted: Boolean,
    val request: () -> Unit,
    val openSettings: () -> Unit,
)

@Composable
fun rememberNotificationPermission(): NotificationPermissionState {
    val context = LocalContext.current

    fun enabled(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    var granted by remember { mutableStateOf(enabled()) }
    // The switch in the system settings can change while the app is in the background.
    LifecycleResumeEffect(context) {
        granted = enabled()
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        granted = enabled()
    }

    return NotificationPermissionState(
        granted = granted,
        request = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) },
        openSettings = {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        },
    )
}
