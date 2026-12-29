package dev.hyperqcy.ui

import android.Manifest
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.hyperqcy.MainViewModel
import dev.hyperqcy.R
import dev.hyperqcy.appText
import dev.hyperqcy.apps.hasUsageAccess
import dev.hyperqcy.integration.CompanionLink
import dev.hyperqcy.location.LastSeen
import dev.hyperqcy.location.LastSeenStore
import dev.hyperqcy.location.PlacePermission
import dev.hyperqcy.location.placePermission
import dev.hyperqcy.monitor.NoiseTileService
import dev.hyperqcy.ui.pages.PhoneActions
import dev.hyperqcy.ui.pages.PhoneState
import dev.hyperqcy.widget.HeadsetWidget

/** What the phone itself allows, read again whenever the app comes back to the front. */
private data class PhoneFacts(
    val linked: Boolean = false,
    val place: PlacePermission = PlacePermission.None,
    val lastSeen: LastSeen? = null,
)

private fun readPhoneFacts(context: Context, viewModel: MainViewModel) = PhoneFacts(
    linked = viewModel.rememberedHeadset()?.let { CompanionLink.isLinked(context, it) } == true,
    place = placePermission(context),
    lastSeen = LastSeenStore.read(context),
)

/** State and actions of the "On this phone" page, with the system dialogs behind them. */
@Composable
fun rememberPhoneIntegration(viewModel: MainViewModel): Pair<PhoneState, PhoneActions> {
    val context = LocalContext.current
    val settings by viewModel.integrations.collectAsState()
    var facts by remember { mutableStateOf(readPhoneFacts(context, viewModel)) }
    fun reread() {
        facts = readPhoneFacts(context, viewModel)
    }
    LifecycleResumeEffect(context) {
        reread()
        onPauseOrDispose { }
    }
    fun tell(english: String) =
        Toast.makeText(context, context.appText(english), Toast.LENGTH_LONG).show()

    // The outcome of the dialog also reaches the callback given to CompanionLink.link.
    val linkDialog = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { reread() }

    val placeDialog = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        reread()
        val granted = placePermission(context) != PlacePermission.None
        viewModel.setIntegrations(viewModel.integrations.value.copy(rememberPlace = granted))
        if (!granted) tell("Without location access the place cannot be saved")
    }
    val backgroundDialog = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        reread()
        if (!granted) tell("Choose \"Allow all the time\" on the app's location permission page")
    }

    fun setLinked(linked: Boolean) {
        if (!linked) {
            CompanionLink.unlink(context)
            reread()
            return
        }
        val headset = viewModel.rememberedHeadset() ?: return
        CompanionLink.link(
            context = context,
            headset = headset,
            onDialog = { sender -> linkDialog.launch(IntentSenderRequest.Builder(sender).build()) },
            onDone = { done ->
                reread()
                if (!done) tell("The phone did not link the headset. Keep it switched on and near.")
            },
        )
    }

    fun setRememberPlace(remember: Boolean) {
        when {
            !remember -> {
                viewModel.setIntegrations(settings.copy(rememberPlace = false))
                LastSeenStore.clear(context)
                reread()
            }
            placePermission(context) == PlacePermission.None -> placeDialog.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                ),
            )
            else -> viewModel.setIntegrations(settings.copy(rememberPlace = true))
        }
    }

    val state = PhoneState(
        keepConnected = settings.keepConnected,
        linked = facts.linked,
        rememberPlace = settings.rememberPlace && facts.place != PlacePermission.None,
        placeInBackground = facts.place == PlacePermission.Always,
        lastSeen = facts.lastSeen,
    )
    val actions = PhoneActions(
        onKeepConnected = { viewModel.setIntegrations(settings.copy(keepConnected = it)) },
        onLinked = ::setLinked,
        onAddTile = { addNoiseTile(context) { tell("Add the tile from the edit view of Quick Settings") } },
        onAddWidget = {
            val pinned = runCatching {
                AppWidgetManager.getInstance(context)
                    .requestPinAppWidget(HeadsetWidget.component(context), null, null)
            }.getOrDefault(false)
            if (!pinned) tell("Add the widget from the widget list of your home screen")
        },
        onRememberPlace = ::setRememberPlace,
        onPlaceInBackground = {
            backgroundDialog.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        },
        onOpenPlace = { openPlace(context, it) },
    )
    return state to actions
}

private fun addNoiseTile(context: Context, onUnsupported: () -> Unit) {
    val bar = context.getSystemService(StatusBarManager::class.java) ?: return onUnsupported()
    runCatching {
        bar.requestAddTileService(
            NoiseTileService.component(context),
            context.getString(R.string.tile_noise),
            Icon.createWithResource(context, R.drawable.ic_noise_anc),
            context.mainExecutor,
        ) { result ->
            // Codes from 1000 on are errors; a tile that is there or was declined needs no word.
            if (result >= StatusBarManager.TILE_ADD_REQUEST_ERROR_MISMATCHED_PACKAGE) onUnsupported()
        }
    }.onFailure { onUnsupported() }
}

/** Whether steps may be counted, and the way to ask for it. */
class StepPermission(val granted: Boolean, val request: (onGranted: () -> Unit) -> Unit)

@Composable
fun rememberStepPermission(viewModel: MainViewModel): StepPermission {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(viewModel.maySeeSteps) }
    var whenGranted by remember { mutableStateOf<(() -> Unit)?>(null) }
    // It can be taken away or given in the system settings while the app is in the background.
    LifecycleResumeEffect(viewModel) {
        if (viewModel.maySeeSteps != granted) {
            granted = viewModel.maySeeSteps
            viewModel.onStepPermissionChanged()
        }
        onPauseOrDispose { }
    }
    val dialog = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = allowed
        viewModel.onStepPermissionChanged()
        if (allowed) {
            whenGranted?.invoke()
        } else {
            Toast.makeText(
                context,
                context.appText("Allow \"Physical activity\" for HyperQCY in the phone's settings to count steps"),
                Toast.LENGTH_LONG,
            ).show()
        }
        whenGranted = null
    }
    return StepPermission(granted) { onGranted ->
        if (viewModel.maySeeSteps) {
            onGranted()
        } else {
            whenGranted = onGranted
            dialog.launch(Manifest.permission.ACTIVITY_RECOGNITION)
        }
    }
}

/** Shows [place] in the user's map app. */
fun openPlace(context: Context, place: LastSeen) {
    runCatching { context.startActivity(place.mapIntent()) }.onFailure {
        Toast.makeText(context, context.appText("No map app on this phone"), Toast.LENGTH_SHORT).show()
    }
}

/** Whether profiles may see the open app, and the way to the system page that decides it. */
@Composable
fun rememberUsageAccess(): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(hasUsageAccess(context)) }
    LifecycleResumeEffect(context) {
        allowed = hasUsageAccess(context)
        onPauseOrDispose { }
    }
    return allowed to {
        val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
        // Not every phone has the page for a single app; the list of all apps always exists.
        runCatching { context.startActivity(own) }.recoverCatching {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        Unit
    }
}
