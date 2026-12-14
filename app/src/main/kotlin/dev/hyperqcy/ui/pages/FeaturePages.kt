package dev.hyperqcy.ui.pages

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.hyperqcy.BuildConfig
import dev.hyperqcy.designsystem.InterfaceStyle
import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.hyperos.bridge.ModuleContract
import dev.hyperqcy.hyperos.bridge.ModuleDiagnostics
import dev.hyperqcy.hyperos.bridge.ModuleSettingsLink
import dev.hyperqcy.hyperos.bridge.NativeIsland
import dev.hyperqcy.hyperos.bridge.ServiceRestart
import dev.hyperqcy.hyperos.settings.HeadsetConnectionPresentation
import dev.hyperqcy.hyperos.settings.MoreSettingsTarget
import dev.hyperqcy.protocol.AiAncState
import dev.hyperqcy.protocol.AncScene
import dev.hyperqcy.protocol.AncSetting
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.Compactness
import dev.hyperqcy.protocol.EqCurveBand
import dev.hyperqcy.protocol.EqPanelPresets
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.EqPresetCurve
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.GameConfig
import dev.hyperqcy.protocol.HearHealth
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.SingleValuePicker
import dev.hyperqcy.protocol.TouchAction
import dev.hyperqcy.protocol.TouchGesture
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.protocol.WearDetection
import dev.hyperqcy.protocol.asCurve
import dev.hyperqcy.ui.SettingsGroup
import dev.hyperqcy.ui.island.IslandOverlay
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.Button
import dev.hyperqcy.designsystem.OverlayDialog
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.RadioButtonPreference
import dev.hyperqcy.designsystem.SliderPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

// ---------------------------------------------------------------------------
// Shared rows
// ---------------------------------------------------------------------------

/** Placeholder shown when a page has no reported feature at all. */
@Composable
fun NotReportedRow() {
    ArrowPreference(
        title = "Not reported",
        summary = "This headset has not exposed this feature yet",
        onClick = null,
        enabled = false,
    )
}

/**
 * A slider that writes to the headset once, when the drag ends.
 *
 * [SliderPreference] reports every dragged pixel through `onValueChange`. Forwarding those
 * straight to the device sent dozens of writes a second, and each one raised and cleared the
 * "Applying…" state, so the whole screen strobed while a value was dragged. This keeps the
 * drag in local state — the thumb and [valueText] follow the finger — and calls [onCommit]
 * once on release. The committed value is held until the reported one catches up (or for a
 * short grace period, if the headset never echoes it), so the thumb does not jump back while
 * the write is still in flight.
 */
@Composable
private fun CommitSliderPreference(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onCommit: (Float) -> Unit,
    valueText: (Float) -> String,
    enabled: Boolean = true,
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var pending by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(value, pending) {
        val held = pending ?: return@LaunchedEffect
        if (abs(value - held) < 0.001f) {
            pending = null
            return@LaunchedEffect
        }
        delay(700)
        if (pending == held) pending = null
    }
    val shown = drag ?: pending ?: value
    SliderPreference(
        title = title,
        value = shown,
        onValueChange = { drag = it },
        onValueChangeFinished = {
            val committed = drag
            drag = null
            if (committed != null) {
                pending = committed
                onCommit(committed)
            }
        },
        valueRange = valueRange,
        valueText = valueText(shown),
        enabled = enabled,
    )
}

/**
 * Destructive action row that asks for confirmation first, the way HyperOS
 * Settings handles factory reset and similar.
 */
@Composable
fun ConfirmPreferenceRow(
    title: String,
    summary: String,
    confirmTitle: String,
    confirmBody: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    ArrowPreference(
        title = title,
        summary = summary,
        onClick = { show = true },
    )
    OverlayDialog(
        show = show,
        title = confirmTitle,
        summary = confirmBody,
        onDismissRequest = { show = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    show = false
                    onConfirm()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = confirmLabel, style = MiuixTheme.textStyles.button)
            }
            Button(
                onClick = { show = false },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "Cancel", style = MiuixTheme.textStyles.button)
            }
        }
    }
}

/** How long to wait for system processes to acknowledge a restart request. */
private const val RESTART_ACK_TIMEOUT_MILLIS = 2_500L

/**
 * Restarts the hooked HyperOS system processes.
 *
 * The system bridge hooks processes when they start, so a process left running from before the
 * module was installed or updated can keep Xiaomi's own state and leave the connection island or
 * the Smart Hub card empty. Only a process that actually runs the module can acknowledge the
 * request, which makes an unanswered restart an honest signal that the module is not active.
 */
@Composable
fun RestartServicesPreference() {
    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf<String?>(null) }
    val acknowledged = remember { mutableStateListOf<String>() }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                if (intent == null) return
                val target = with(ModuleContract) { intent.readRestartTarget() } ?: return
                if (!ServiceRestart.acceptsAck(context, sentFromPackage, sentFromUid, target)) {
                    return
                }
                if (target !in acknowledged) acknowledged.add(target)
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(ModuleContract.ACTION_RESTART_SERVICE_ACK),
            Context.RECEIVER_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    LaunchedEffect(attempt) {
        if (attempt == 0) return@LaunchedEffect
        delay(RESTART_ACK_TIMEOUT_MILLIS)
        val restarted = ServiceRestart.packageNames
            .filter { it in acknowledged }
            .map(ServiceRestart::label)
        val silent = ServiceRestart.packageNames
            .filterNot { it in acknowledged }
            .map(ServiceRestart::label)
        result = when {
            restarted.isEmpty() ->
                "No response — is the HyperQCY module enabled for these processes?"
            silent.isEmpty() ->
                "Restarted ${restarted.joinToString(", ")}"
            else ->
                "Restarted ${restarted.joinToString(", ")} · no response from " +
                    silent.joinToString(", ")
        }
    }

    ArrowPreference(
        title = "Restart HyperOS services",
        summary = result
            ?: "Bluetooth, Xiaomi Bluetooth and MiLink — try this if the island or Smart Hub " +
            "stays empty",
        onClick = { showDialog = true },
    )
    OverlayDialog(
        show = showDialog,
        title = "Restart HyperOS services?",
        summary = "Bluetooth, Xiaomi Bluetooth and MiLink restart themselves, so the headset " +
            "disconnects for a few seconds and reconnects on its own. A process answers only " +
            "when the HyperQCY module is active inside it.",
        onDismissRequest = { showDialog = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    showDialog = false
                    acknowledged.clear()
                    result = null
                    attempt += 1
                    ServiceRestart.request(context)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "Restart", style = MiuixTheme.textStyles.button)
            }
            Button(
                onClick = { showDialog = false },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "Cancel", style = MiuixTheme.textStyles.button)
            }
        }
    }
}

private val PRESENTATION_CHOICES = listOf(
    HeadsetConnectionPresentation.SMART to "Smart",
    HeadsetConnectionPresentation.BATTERY_POPUP to "Battery popup",
    HeadsetConnectionPresentation.SYSTEM_HINT to "Island only",
    HeadsetConnectionPresentation.OFF to "Off",
)

/**
 * Chooses how a connection is announced.
 *
 * "Island only" is the default; a ROM whose super-island entry point is missing needs
 * "Battery popup" or "Smart" instead, so this stays switchable from the app.
 */
@Composable
fun PresentationPreference() {
    val context = LocalContext.current
    var current by remember {
        mutableStateOf(ModuleSettingsLink.presentation(context))
    }
    val selectedIndex = PRESENTATION_CHOICES
        .indexOfFirst { it.first == current }
        .coerceAtLeast(0)
    val summary = when (current) {
        HeadsetConnectionPresentation.SMART -> "Island or popup, chosen by the system"
        HeadsetConnectionPresentation.BATTERY_POPUP -> "Native battery popup"
        HeadsetConnectionPresentation.SYSTEM_HINT -> "Native super island only"
        HeadsetConnectionPresentation.OFF -> "No connection announcement"
    }
    OverlayDropdownPreference(
        items = PRESENTATION_CHOICES.map { it.second },
        selectedIndex = selectedIndex,
        title = "Connection presentation",
        summary = summary,
        onSelectedIndexChange = { index ->
            val choice = PRESENTATION_CHOICES.getOrNull(index)?.first ?: return@OverlayDropdownPreference
            ModuleSettingsLink.setPresentation(context, choice)
            current = choice
        },
    )
}

private val SETTINGS_TARGET_CHOICES = listOf(
    MoreSettingsTarget.HYPERQCY to "HyperQCY",
    MoreSettingsTarget.SYSTEM_SETTINGS to "System Bluetooth",
    MoreSettingsTarget.VENDOR_APP to "QCY app",
)

/**
 * Where the Smart Hub card's settings entry leads.
 *
 * Xiaomi's own Bluetooth page only shows what Xiaomi's protocol reports — for a QCY headset
 * that is the battery and the media volume. Sending the tap to HyperQCY is what exposes the
 * rest of the headset's settings from the system card.
 */
@Composable
fun MoreSettingsTargetPreference() {
    val context = LocalContext.current
    var current by remember {
        mutableStateOf(ModuleSettingsLink.settingsTarget(context))
    }
    val summary = when (current) {
        MoreSettingsTarget.HYPERQCY -> "Opens this app — every reported setting"
        MoreSettingsTarget.SYSTEM_SETTINGS -> "Opens Xiaomi's Bluetooth page"
        MoreSettingsTarget.VENDOR_APP -> "Opens the official QCY app when installed"
    }
    OverlayDropdownPreference(
        items = SETTINGS_TARGET_CHOICES.map { it.second },
        selectedIndex = SETTINGS_TARGET_CHOICES
            .indexOfFirst { it.first == current }
            .coerceAtLeast(0),
        title = "Card settings destination",
        summary = summary,
        onSelectedIndexChange = { index ->
            val choice = SETTINGS_TARGET_CHOICES.getOrNull(index)?.first
                ?: return@OverlayDropdownPreference
            ModuleSettingsLink.setSettingsTarget(context, choice)
            current = choice
        },
    )
}

/**
 * The drawn connection island and its one-time permission.
 *
 * The native capsule belongs to a Xiaomi process that some ROMs no longer ship, so HyperQCY
 * draws the same card itself. That needs "Display over other apps"; without it the app falls
 * back to the Focus notification, so this row explains the grant and previews the capsule.
 */
@Composable
fun ConnectAnimationPreference(deviceName: String) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(IslandOverlay.canShow(context)) }

    LifecycleResumeEffect(context) {
        allowed = IslandOverlay.canShow(context)
        onPauseOrDispose { }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        allowed = IslandOverlay.canShow(context)
    }

    ArrowPreference(
        title = "Connect animation",
        summary = when {
            allowed -> "Drawn by HyperQCY when the headset connects · tap to preview"
            else -> "Allow “Display over other apps” so HyperQCY can draw the island itself"
        },
        onClick = {
            if (allowed) {
                IslandOverlay.show(context, deviceName)
            } else {
                runCatching {
                    launcher.launch(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                }
            }
        },
    )
}

/** How long the hooked processes get to answer a liveness ping. */
private const val MODULE_PING_WINDOW_MILLIS = 2_500L

/** How long the native host gets to answer a preview request. */
private const val ISLAND_TEST_TIMEOUT_MILLIS = 4_000L

/**
 * Liveness check for the system module.
 *
 * A process answers only while the module runs inside it, so the answer doubles as the
 * installation check: an island or Smart Hub that never appears is almost always a module
 * that is enabled but not scoped, or not active in the process that renders it.
 */
@Composable
fun ModuleStatusPreference() {
    val context = LocalContext.current
    var attempt by remember { mutableStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    var answers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val installed = remember(context) {
        ModuleDiagnostics.packageNames.associateWith { packageName ->
            runCatching {
                context.packageManager.getPackageInfo(packageName, 0)
                true
            }.getOrDefault(false)
        }
    }
    val present = ModuleDiagnostics.packageNames.filter { installed[it] == true }
    val absent = ModuleDiagnostics.packageNames - present.toSet()

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                if (intent == null) return
                val pong = ModuleDiagnostics.readPong(intent) ?: return
                if (!ModuleDiagnostics.acceptsPong(
                        context,
                        sentFromPackage,
                        sentFromUid,
                        pong.packageName,
                    )
                ) {
                    return
                }
                answers = answers + (pong.packageName to pong.capabilities)
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(ModuleContract.ACTION_PONG),
            Context.RECEIVER_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    LaunchedEffect(attempt) {
        if (attempt == 0) return@LaunchedEffect
        delay(MODULE_PING_WINDOW_MILLIS)
        checking = false
    }

    val active = present.filter { it in answers }.map(ModuleDiagnostics::label)
    val silent = present.filterNot { it in answers }.map(ModuleDiagnostics::label)
    val summary = when {
        checking -> "Checking…"
        attempt == 0 -> buildString {
            append("Checks whether the module is running inside the HyperOS processes")
            if (absent.isNotEmpty()) {
                append(" · not installed: ")
                append(absent.map(ModuleDiagnostics::label).joinToString(", "))
            }
        }
        silent.isEmpty() -> "Active in ${active.joinToString(", ")}"
        active.isEmpty() ->
            "No response — enable the module and add these to its scope, then reboot"
        else -> "Active in ${active.joinToString(", ")} · no response from ${silent.joinToString(", ")}"
    }

    ArrowPreference(
        title = "Module status",
        summary = summary,
        onClick = {
            answers = emptyMap()
            checking = true
            attempt += 1
            ModuleDiagnostics.request(context, present)
        },
    )

    if (attempt > 0) {
        ModuleDiagnostics.packageNames.forEach { packageName ->
            val capabilities = answers[packageName]
            ArrowPreference(
                title = ModuleDiagnostics.label(packageName),
                summary = when {
                    installed[packageName] != true -> "Not installed on this ROM"
                    capabilities != null -> "Active · $capabilities"
                    checking -> "Waiting for answer…"
                    else -> "No response"
                },
                onClick = null,
                enabled = false,
            )
        }
    }

    if (installed[ModuleContract.NATIVE_HEADSET_PACKAGE] != true) {
        ArrowPreference(
            title = "Native island host",
            summary = "Xiaomi Bluetooth is not installed on this ROM. The native headset " +
                "island comes from that app; without it the module hosts the island inside " +
                "the Bluetooth app when that ROM carries the same code.",
            onClick = null,
            enabled = false,
        )
    }
}

/**
 * Asks the native host to present the last connected headset.
 *
 * This exercises the same path a real connection uses, so its answer says exactly why the
 * island stayed empty (no device, ownership, screen state, or a disabled system prompt).
 */
@Composable
fun IslandTestPreference() {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) {
                if (intent == null) return
                val answer = NativeIsland.readResult(intent) ?: return
                if (!NativeIsland.acceptsResult(context, sentFromPackage, sentFromUid)) return
                if (answer.id != pending) return
                pending = null
                result = NativeIsland.describe(answer.result)
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(NativeIsland.resultAction),
            Context.RECEIVER_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    LaunchedEffect(pending) {
        val id = pending ?: return@LaunchedEffect
        delay(ISLAND_TEST_TIMEOUT_MILLIS)
        if (pending == id) {
            pending = null
            result = "No answer — the island host did not respond (check Module status)"
        }
    }

    ArrowPreference(
        title = "Test dynamic island",
        summary = when {
            pending != null -> "Requesting…"
            result != null -> result.orEmpty()
            else -> "Presents the connected headset through the native island"
        },
        onClick = {
            result = null
            val id = NativeIsland.request(context, NativeIsland.Mode.HINT)
            if (id == null) {
                result = "Could not send the request"
            } else {
                pending = id
            }
        },
    )
}

/** Pair-name editor: an arrow row that opens a text dialog. */
@Composable
fun PairNameEditorRow(
    currentName: String?,
    onCommit: (String) -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    var draft by remember(currentName) { mutableStateOf(currentName ?: "QCY") }
    ArrowPreference(
        title = "Pair name",
        summary = currentName ?: "Not reported",
        onClick = { show = true },
        enabled = currentName != null,
    )
    OverlayDialog(
        show = show,
        title = "Rename headset",
        summary = "This is the name other devices see while pairing",
        onDismissRequest = { show = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = draft,
                onValueChange = { draft = it },
                label = "Device name",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        show = false
                        onCommit(draft.trim().ifEmpty { currentName ?: "QCY" })
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "OK", style = MiuixTheme.textStyles.button)
                }
                Button(
                    onClick = { show = false },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Cancel", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Noise cancellation
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsNoisePage(
    noiseMode: NoiseMode?,
    anc: AncSetting?,
    monitor: Boolean?,
    onMode: (NoiseMode) -> Unit,
    onScene: (AncScene) -> Unit,
    onLevel: (Int) -> Unit,
    onMonitor: (Boolean) -> Unit,
    available: Boolean = false,
) {
    if (noiseMode == null && anc == null && monitor == null && !available) {
        SettingsGroup(key = "noise-empty") { NotReportedRow() }
        return
    }

    // A JieLi headset without a reported mode still takes these writes: the vendor app
    // always shows the three-mode switch, and the T13 ANC in particular never answers the
    // custom ANC read on some firmwares.
    if (noiseMode != null || available) {
        SettingsGroup(key = "noise-mode", title = "Mode") {
            RadioButtonPreference(
                title = "Off",
                selected = noiseMode == NoiseMode.OFF,
                onClick = { onMode(NoiseMode.OFF) },
            )
            RadioButtonPreference(
                title = "Noise cancellation",
                selected = noiseMode == NoiseMode.ANC,
                onClick = { onMode(NoiseMode.ANC) },
            )
            RadioButtonPreference(
                title = "Transparency",
                selected = noiseMode == NoiseMode.TRANSPARENCY,
                onClick = { onMode(NoiseMode.TRANSPARENCY) },
            )
        }
    }

    val showAncSettings = noiseMode == NoiseMode.ANC ||
        (noiseMode == null && (anc != null || available))
    if (showAncSettings) {
        val current = anc ?: AncSetting(NoiseMode.ANC, level = 100)
        SettingsGroup(key = "noise-scene", title = "Scene") {
            val selectedScene = remember(current.subScene) { AncScene.fromSubScene(current.subScene) }
            for (scene in AncScene.entries) {
                RadioButtonPreference(
                    title = scene.label,
                    selected = selectedScene == scene,
                    onClick = { onScene(scene) },
                )
            }
        }
        SettingsGroup(key = "noise-level", title = "Strength") {
            CommitSliderPreference(
                title = "Noise reduction",
                value = current.level.toFloat(),
                onCommit = { onLevel(it.toInt()) },
                valueRange = 0f..100f,
                valueText = { "${it.toInt()}" + if (anc == null) " (not reported)" else "" },
            )
        }
    }

    if (monitor != null) {
        SettingsGroup(key = "noise-monitor", title = "Transparency") {
            SwitchPreference(
                title = "Transparency monitor",
                summary = "Hear your surroundings without removing the earbuds",
                checked = monitor,
                onCheckedChange = onMonitor,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Sound / Equaliser
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsSoundPage(
    eq: EqSettings?,
    eqLeft: EqSettings?,
    eqRight: EqSettings?,
    earLeftSelected: Boolean,
    onSelectEar: (Boolean) -> Unit,
    onPreset: (EqSettings, Int) -> Unit,
    onBand: (EqSettings, Int, Int) -> Unit,
    onMasterGain: (EqSettings, Int) -> Unit,
    onReset: (EqSettings) -> Unit,
    classicEq: ClassicEqualizer? = null,
    available: Boolean = false,
    onClassicPreset: (Int) -> Unit = {},
    onClassicBand: (Int, Int, List<Int>?) -> Unit = { _, _, _ -> },
    onClassicReset: () -> Unit = {},
    onOpenAutoEq: () -> Unit = {},
    deviceName: String? = null,
    onPanelEq: (EqSettings) -> Unit = {},
) {
    // Offered on every model: AutoEQ fits whichever equaliser the headset reports, and on a
    // model that reports none it explains that instead of writing blindly.
    SettingsGroup(key = "sound-autoeq", title = "Correction") {
        ArrowPreference(
            title = "AutoEQ",
            summary = "Correction profiles from measured QCY models",
            onClick = onOpenAutoEq,
        )
    }

    val perEar = eqLeft != null && eqRight != null
    val active: EqSettings? = when {
        perEar -> if (earLeftSelected) eqLeft else eqRight
        else -> eq ?: eqLeft ?: eqRight
    }
    if (active == null) {
        // Models without a panel-defined parametric EQ — the T13 ANC among them — keep their
        // curve in the JieLi SDK equaliser instead, which is what we render here.
        if (classicEq != null || available) {
            classicEqualizerSection(
                eq = classicEq ?: ClassicEqualizer.flat(),
                deviceName = deviceName,
                onPreset = onClassicPreset,
                onBand = onClassicBand,
                onReset = onClassicReset,
            )
        } else {
            SettingsGroup(key = "sound-empty") { NotReportedRow() }
        }
        return
    }

    if (perEar) {
        SettingsGroup(key = "sound-ear", title = "Equaliser target") {
            OverlayDropdownPreference(
                items = listOf("Left ear", "Right ear"),
                selectedIndex = if (earLeftSelected) 0 else 1,
                title = "Ear",
                summary = if (earLeftSelected) "Left ear" else "Right ear",
                onSelectedIndexChange = { onSelectEar(it == 0) },
            )
        }
    }

    SettingsGroup(key = "sound-preset", title = "Equaliser") {
        val presets = remember(active.index) {
            val known = EqPreset.DEFAULT_PRESETS.map { it.name }
            val current = EqPreset.fromIndex(active.index).name
            if (current in known) known else known + current
        }
        val selectedIndex = remember(active.index, presets) {
            val current = EqPreset.fromIndex(active.index).name
            presets.indexOf(current).coerceAtLeast(0)
        }
        OverlayDropdownPreference(
            items = presets,
            selectedIndex = selectedIndex,
            title = "Preset",
            summary = EqPreset.fromIndex(active.index).name,
            onSelectedIndexChange = { index ->
                val name = presets.getOrNull(index) ?: return@OverlayDropdownPreference
                val preset = EqPreset.DEFAULT_PRESETS.firstOrNull { it.name == name }
                    ?: EqPreset.fromIndex(active.index)
                onPreset(active, preset.index)
            },
        )
        CommitSliderPreference(
            title = "Master gain",
            value = active.masterGainCentiDb / 100f,
            onCommit = { onMasterGain(active, (it * 100).toInt().coerceIn(-1270, 1270)) },
            valueRange = -12.7f..12.7f,
            valueText = { "%.1f dB".format(it) },
        )
    }

    // A preset's shape lives on the headset, and the readback only carries the index, so the
    // chart draws the curve the vendor panel publishes for that preset. On the user curve the
    // reported curve is drawn instead.
    val panelPreset = if ((active.index and 0xFF) == EqPreset.CUSTOM_INDEX) {
        null
    } else {
        EqPanelPresets.curveFor(deviceName, active.index)
    }
    val previewCurve: EqPresetCurve? = panelPreset
        ?: active.takeIf { it.bands.isNotEmpty() }?.asCurve()
    if (previewCurve != null) {
        SettingsGroup(key = "sound-curve", title = "Curve preview") {
            EqCurveChart(
                caption = if (panelPreset != null) {
                    panelPreset.name + " · vendor preset curve"
                } else {
                    "User curve reported by the headset"
                },
                bands = previewCurve.bands,
                responseDb = previewCurve::responseDb,
                rangeDb = 8f,
            )
        }
    }

    if (active.bands.isNotEmpty()) {
        SettingsGroup(key = "sound-bands", title = "Frequency bands") {
            active.bands.forEachIndexed { index, band ->
                CommitSliderPreference(
                    title = "${band.frequencyHz} Hz",
                    value = band.gainCentiDb / 100f,
                    onCommit = { onBand(active, index, (it * 100).toInt()) },
                    valueRange = -12.7f..12.7f,
                    valueText = { "%.1f dB".format(it) },
                )
            }
        }
    }

    // The H3 panel exposes a ten-band parametric grid while most presets report seven bands.
    // Offer to lift the reported curve onto the panel's full grid so every band is editable.
    val panelLayout = EqPanelPresets.layoutFor(deviceName)
    if (panelLayout != null) {
        val reportedHz = active.bands.map { it.frequencyHz }
        val onLayout = reportedHz == panelLayout.map { it.frequencyHz }
        if (!onLayout) {
            SettingsGroup(key = "sound-panel-layout", title = "Panel layout") {
                ArrowPreference(
                    title = "Use the 10-band parametric curve",
                    summary = "Rewrites this curve on the panel's 55 Hz – 22 kHz grid, adding " +
                        "the bands the current preset does not expose",
                    onClick = { onPanelEq(active) },
                )
            }
        }
    }

    SettingsGroup(key = "sound-reset") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = { onReset(active) },
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "Reset equaliser", style = MiuixTheme.textStyles.button)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Touch controls / buttons
// ---------------------------------------------------------------------------

/**
 * Ten-band graphic equaliser editor for [ClassicEqualizer].
 *
 * The SDK reports a preset index plus a curve. A preset selection is written as the index
 * with every band filled ([ClassicEqualizer.PRESET_GAIN_FILL]); moving a slider writes the
 * user curve (`-1`) with the band gains, which is exactly the vendor app's behaviour.
 *
 * A preset answer carries no usable curve, so the vendor panel's `sys_eq` table for
 * [deviceName] supplies both the preview and the gains a first edit starts from.
 */
private fun LazyListScope.classicEqualizerSection(
    eq: ClassicEqualizer,
    deviceName: String?,
    onPreset: (Int) -> Unit,
    onBand: (Int, Int, List<Int>?) -> Unit,
    onReset: () -> Unit,
) {
    val customSelected = eq.isCustom
    val reportedMode = eq.mode and 0xFF
    // Preset slots are model-defined and never enumerated by the SDK; offer the labelled
    // conventional slots plus any higher index the headset actually reported.
    val presetCount = maxOf(
        ClassicEqualizer.PRESET_LABELS.size,
        if (customSelected) 0 else reportedMode + 1,
    )
    val selectedIndex = if (customSelected) 0 else reportedMode + 1

    SettingsGroup(key = "sound-preset", title = "Equaliser") {
        val items = remember(presetCount) {
            listOf("Custom curve") + (0 until presetCount).map { ClassicEqualizer.presetLabel(it) }
        }
        OverlayDropdownPreference(
            items = items,
            selectedIndex = selectedIndex,
            title = "Preset",
            summary = items.getOrNull(selectedIndex) ?: "Custom curve",
            onSelectedIndexChange = { index ->
                // Index 0 is the user curve; the session writes a flat curve when no custom
                // curve is known yet instead of sending the preset filler with mode -1.
                onPreset(if (index <= 0) ClassicEqualizer.MODE_CUSTOM else index - 1)
            },
        )
    }

    val panelPreset = if (customSelected) {
        null
    } else {
        EqPanelPresets.curveFor(deviceName, reportedMode)
    }
    val displayGains: List<Int> = when {
        // A preset answer is filler; the panel's table is the curve the preset actually is.
        panelPreset != null -> {
            val gains = panelPreset.bands.take(ClassicEqualizer.BAND_COUNT)
                .map { it.gainDb.roundToInt() }
            if (gains.size == ClassicEqualizer.BAND_COUNT) {
                gains
            } else {
                List(ClassicEqualizer.BAND_COUNT) { 0 }
            }
        }
        eq.isPresetFill -> List(ClassicEqualizer.BAND_COUNT) { 0 }
        else -> eq.gains
    }

    val previewCurve: EqPresetCurve? = when {
        panelPreset != null -> panelPreset
        !eq.isPresetFill -> EqPresetCurve(
            name = "Current curve",
            bands = ClassicEqualizer.BAND_FREQUENCIES_HZ.indices.map { index ->
                EqCurveBand(ClassicEqualizer.BAND_FREQUENCIES_HZ[index], eq.gains[index].toFloat())
            },
        )
        else -> null
    }
    if (previewCurve != null) {
        SettingsGroup(key = "sound-curve", title = "Curve preview") {
            EqCurveChart(
                caption = if (panelPreset != null) {
                    panelPreset.name + " · vendor preset curve"
                } else {
                    "User curve reported by the headset"
                },
                bands = previewCurve.bands,
                responseDb = previewCurve::responseDb,
                rangeDb = ClassicEqualizer.GAIN_LIMIT_DB.toFloat(),
            )
        }
    }

    SettingsGroup(key = "sound-bands", title = "Frequency bands") {
        if (!customSelected) {
            ArrowPreference(
                title = "Preset curve",
                summary = if (panelPreset != null) {
                    "This is the panel's curve; move a slider to edit it as a custom curve"
                } else {
                    "Move a slider to create a custom curve"
                },
                onClick = null,
                enabled = false,
            )
        }
        ClassicEqualizer.BAND_FREQUENCIES_HZ.forEachIndexed { index, hz ->
            val gain = displayGains[index]
            CommitSliderPreference(
                title = if (hz >= 1_000) "${hz / 1_000} kHz" else "$hz Hz",
                value = gain.toFloat(),
                onCommit = { onBand(
                    index,
                    it.toInt().coerceIn(
                        -ClassicEqualizer.GAIN_LIMIT_DB,
                        ClassicEqualizer.GAIN_LIMIT_DB,
                    ),
                    displayGains,
                ) },
                valueRange = -ClassicEqualizer.GAIN_LIMIT_DB.toFloat()..ClassicEqualizer.GAIN_LIMIT_DB.toFloat(),
                valueText = { "${it.toInt()} dB" },
            )
        }
    }

    SettingsGroup(key = "sound-reset") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onReset,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "Reset equaliser", style = MiuixTheme.textStyles.button)
            }
        }
    }
}

fun LazyListScope.SettingsTouchPage(
    settings: TouchSettings?,
    useButtonIds: Boolean,
    deviceName: String? = null,
    onAction: (Int, TouchAction) -> Unit,
    onOpenTouchCheck: () -> Unit,
    onReload: () -> Unit,
    available: Boolean = false,
) {
    val actions = settings?.actions
    if (actions.isNullOrEmpty()) {
        if (available && !useButtonIds) {
            // The map is unknown (its first answer is regularly lost on connection setup), but
            // the headset still accepts a write for one gesture at a time. Offer the standard
            // gesture ids so a button can be assigned without waiting for the map.
            //
            // Only for earbuds: over-ear models have physical buttons whose ids and names come
            // from the vendor panel data, and the tap-gesture table below uses ear ids that are
            // not those buttons. Listing them would invite writes for keys the headset lacks,
            // so an unknown over-ear map shows the honest empty state instead.
            SettingsGroup(key = "touch-gestures", title = "Gestures") {
                ArrowPreference(
                    title = "Button map not reported",
                    summary = "Tap a gesture below to write it anyway",
                    onClick = onReload,
                )
                // Only the functions this model's vendor panel offers; unknown models
                // keep the full table.
                val choices = remember(deviceName) { TouchAction.panelActions(deviceName) }
                val actionLabels = remember(deviceName) {
                    choices.map { it.pickerLabelFor(deviceName) }
                }
                val noneIndex = choices.indexOf(TouchAction.NONE).coerceAtLeast(0)
                for (gesture in TouchGesture.entries) {
                    OverlayDropdownPreference(
                        items = actionLabels,
                        selectedIndex = noneIndex,
                        title = gesture.label,
                        summary = "Not reported — tap to set",
                        onSelectedIndexChange = { index ->
                            choices.getOrNull(index)?.let { onAction(gesture.wireId, it) }
                        },
                    )
                }
            }
        } else {
            SettingsGroup(
                key = "touch-empty",
                title = if (useButtonIds) "Buttons" else null,
            ) {
                ArrowPreference(
                    title = if (useButtonIds) "Button map not reported" else "Not reported",
                    summary = if (useButtonIds) {
                        // Physical buttons are named and numbered by the headset's panel data.
                        // Without that read there is nothing truthful to list, so say so rather
                        // than showing the earbud gesture table.
                        "Physical buttons are only listed once the headset reports them"
                    } else {
                        "This headset has not exposed this feature yet"
                    },
                    onClick = null,
                    enabled = false,
                )
                ArrowPreference(
                    title = "Read buttons again",
                    summary = "Asks the headset for its button map without reconnecting",
                    onClick = onReload,
                )
            }
        }
    } else {
        SettingsGroup(
            key = "touch-gestures",
            title = if (useButtonIds) "Buttons" else "Gestures",
        ) {
            val panelActions = remember(deviceName) { TouchAction.panelActions(deviceName) }
            for ((keyId, wireAction) in actions.toSortedMap()) {
                val current = TouchAction.fromWire(wireAction) ?: TouchAction.NONE
                val label = touchKeyLabel(keyId, useButtonIds)
                // The panel's list, plus whatever the headset actually reported even if the
                // panel does not offer it — the reported state must stay selectable.
                val choices = remember(deviceName, current) {
                    if (current in panelActions) panelActions else panelActions + current
                }
                val actionLabels = remember(deviceName, current) {
                    choices.map { it.pickerLabelFor(deviceName) }
                }
                val selectedIndex = choices.indexOf(current).coerceAtLeast(0)
                OverlayDropdownPreference(
                    items = actionLabels,
                    selectedIndex = selectedIndex,
                    title = label,
                    summary = current.pickerLabelFor(deviceName),
                    onSelectedIndexChange = { index ->
                        choices.getOrNull(index)?.let { onAction(keyId, it) }
                    },
                )
            }
        }
    }

    // The APK's `TouchCheckActivity` test screen. It needs only cmd 13, so it is offered
    // even when the headset never reported a touch map.
    SettingsGroup(key = "touch-diagnostics", title = "Diagnostics") {
        ArrowPreference(
            title = "Touch check",
            summary = "Check that every gesture is registering",
            onClick = onOpenTouchCheck,
        )
    }
}

/**
 * Label for a reported key id.
 *
 * Earbuds use the standard gesture ids 1..10. Over-ear models (the H3 among them) expose
 * real buttons instead; their panel eventIDs are packed as `(side << 8) | key`, so the low
 * byte is the button position on that side. [useButtonIds] forces button labels for models
 * known to be over-ear even if a firmware reuses the small ids.
 */
private fun touchKeyLabel(keyId: Int, useButtonIds: Boolean): String {
    if (!useButtonIds) {
        TouchGesture.entries.firstOrNull { it.wireId == keyId }?.let { return it.label }
    }
    val side = (keyId shr 8) and 0xFF
    val key = keyId and 0xFF
    // The H3 reports four sides (3, 5, 7 and 9) with gesture slots 1-5 and 0x81-0x85. Side 3
    // is the one this app has a name for; the others are shown by their raw side and key
    // rather than as a decimal key id, which hid which physical control they belong to.
    return when (side) {
        0 -> "Button $keyId"
        1 -> "Left button $key"
        2 -> "Right button $key"
        3 -> "Headphone button $key"
        else -> if (key >= 0x80) {
            "Button (side $side, key 0x%02X)".format(key)
        } else {
            "Button (side $side, key $key)"
        }
    }
}

// ---------------------------------------------------------------------------
// Wear detection
// ---------------------------------------------------------------------------

private val WEAR_ACTION_LABELS = listOf("Do nothing", "Pause / resume", "Stop playback")

fun LazyListScope.SettingsWearPage(
    wear: WearDetection?,
    onEnabled: (Boolean) -> Unit,
    onMusicAction: (Int) -> Unit,
    onAncAction: (Int) -> Unit,
    onToneEnable: (Boolean) -> Unit,
) {
    if (wear == null) {
        SettingsGroup(key = "wear-empty") { NotReportedRow() }
        return
    }

    SettingsGroup(key = "wear-main") {
        SwitchPreference(
            title = "Auto play / pause",
            summary = "Pause music when you take an earbud out",
            checked = wear.enabled,
            onCheckedChange = onEnabled,
        )
        OverlayDropdownPreference(
            items = WEAR_ACTION_LABELS,
            selectedIndex = wear.musicAction.coerceIn(0, WEAR_ACTION_LABELS.lastIndex),
            title = "Music action",
            summary = WEAR_ACTION_LABELS[wear.musicAction.coerceIn(0, WEAR_ACTION_LABELS.lastIndex)],
            onSelectedIndexChange = onMusicAction,
        )
        OverlayDropdownPreference(
            items = WEAR_ACTION_LABELS,
            selectedIndex = wear.ancAction.coerceIn(0, WEAR_ACTION_LABELS.lastIndex),
            title = "Noise control action",
            summary = WEAR_ACTION_LABELS[wear.ancAction.coerceIn(0, WEAR_ACTION_LABELS.lastIndex)],
            onSelectedIndexChange = onAncAction,
        )
        val toneEnable = wear.toneEnable
        if (toneEnable != null) {
            SwitchPreference(
                title = "Prompt tone",
                summary = "Play a tone when the earbud is removed",
                checked = toneEnable,
                onCheckedChange = onToneEnable,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// In-ear detection
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsInEarPage(
    enabled: Boolean?,
    sensitivity: Int?,
    onEnabled: (Boolean) -> Unit,
    onSensitivity: (Int) -> Unit,
) {
    if (enabled == null && sensitivity == null) {
        SettingsGroup(key = "inear-empty") { NotReportedRow() }
        return
    }

    SettingsGroup(key = "inear-main") {
        if (enabled != null) {
            SwitchPreference(
                title = "In-ear detection",
                summary = "Resume playback when you put the earbud back in",
                checked = enabled,
                onCheckedChange = onEnabled,
            )
        }
        if (sensitivity != null) {
            CommitSliderPreference(
                title = "Sensitivity",
                value = sensitivity.toFloat(),
                onCommit = { onSensitivity(it.toInt()) },
                valueRange = 0f..3f,
                valueText = { "${it.toInt()}" },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Game / sleep
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsGamePage(
    gameMode: Boolean?,
    gameConfig: GameConfig?,
    onGameMode: (Boolean) -> Unit,
    onGameConfig: (Boolean, Boolean) -> Unit,
) {
    if (gameMode == null && gameConfig == null) {
        SettingsGroup(key = "game-empty") { NotReportedRow() }
        return
    }
    SettingsGroup(key = "game-main") {
        val config = gameConfig
        if (config != null) {
            // APK panel type 112 (`GameModeConfigActivity`): a named master switch plus a
            // checkable row whose label is the server-defined `confTip` field. HyperQCY
            // does not fetch that panel JSON, so the second row stays honestly unnamed.
            SwitchPreference(
                title = "Game mode",
                summary = "Reduces delay for games and video",
                checked = config.enabled,
                onCheckedChange = { onGameConfig(it, config.tipEnabled) },
            )
            SwitchPreference(
                title = "Second option",
                summary = "Sent with game mode · the official app labels this from your headset's profile",
                checked = config.tipEnabled,
                onCheckedChange = { onGameConfig(config.enabled, it) },
            )
        } else if (gameMode != null) {
            SwitchPreference(
                title = "Low-latency audio",
                summary = "Game mode · reduces delay for games and video",
                checked = gameMode,
                onCheckedChange = onGameMode,
            )
        }
    }
}

fun LazyListScope.SettingsSleepPage(
    sleepMode: Boolean?,
    onSleepMode: (Boolean) -> Unit,
) {
    if (sleepMode == null) {
        SettingsGroup(key = "sleep-empty") { NotReportedRow() }
        return
    }
    SettingsGroup(key = "sleep-main") {
        SwitchPreference(
            title = "Sleep mode",
            summary = "Disable prompts and touch while you sleep",
            checked = sleepMode,
            onCheckedChange = onSleepMode,
        )
    }
}

// ---------------------------------------------------------------------------
// Sound quality
// ---------------------------------------------------------------------------

private val MUSIC_MODE_LABELS = listOf("Standard", "Bass boost", "Treble boost")

/** How many raw values to offer for a panel-defined selector. */
private const val DEVICE_MODE_VALUES = 5

/**
 * Values to offer for a panel-defined selector such as space-audio mode (cmd 91)
 * or play mode (cmd 55).
 *
 * The official app never hard-codes these lists: `ControlpanelJSONManager` type 3
 * builds them from the server panel JSON, and `DataBean.CMDID_SPACE_AUDIO_MODE` /
 * `CMDID_PLAY_MODE` are only ever addressed through those panel entries. The panel
 * is not part of the APK, so we show the raw device values rather than invent
 * names, and always include the value the headset actually reported so an
 * out-of-range profile is never silently clamped to a different one.
 */
private fun deviceModeValues(current: Int): List<Int> =
    ((0 until DEVICE_MODE_VALUES) + current.coerceIn(0, 0xFF)).distinct().sorted()

private fun deviceModeLabels(values: List<Int>): List<String> =
    values.map { value -> "Device value $value" }

fun LazyListScope.SettingsQualityPage(
    ldac: Boolean?,
    multipoint: Boolean?,
    windDetection: Boolean?,
    balance: Int?,
    promptVolume: Int?,
    promptVolumeMax: Int?,
    musicMode: Int?,
    spaceAudio: Boolean?,
    spaceAudioMode: Int?,
    focusMode: Int?,
    volumeLeft: Int?,
    volumeRight: Int?,
    volumeMax: Int?,
    onLdac: (Boolean) -> Unit,
    onMultipoint: (Boolean) -> Unit,
    onWind: (Boolean) -> Unit,
    onBalance: (Int) -> Unit,
    onPromptVolume: (Int) -> Unit,
    onMusicMode: (Int) -> Unit,
    onSpaceAudio: (Boolean) -> Unit,
    onSpaceAudioMode: (Int) -> Unit,
    onFocusMode: (Int) -> Unit,
    onVolume: (Int, Int) -> Unit,
) {
    val anyReported = listOf<Any?>(
        ldac, multipoint, windDetection, balance, promptVolume,
        musicMode, spaceAudio, focusMode, volumeLeft, volumeRight,
    ).any { it != null }
    if (!anyReported) {
        SettingsGroup(key = "quality-empty") { NotReportedRow() }
        return
    }

    if (ldac != null || multipoint != null || windDetection != null) {
        SettingsGroup(key = "quality-codec", title = "Codec & noise") {
            if (ldac != null) {
                SwitchPreference(
                    title = "LDAC",
                    summary = "High-resolution wireless audio",
                    checked = ldac,
                    onCheckedChange = onLdac,
                )
            }
            if (multipoint != null) {
                SwitchPreference(
                    title = "Multipoint",
                    summary = "Connect to two devices at once",
                    checked = multipoint,
                    onCheckedChange = onMultipoint,
                )
            }
            if (windDetection != null) {
                SwitchPreference(
                    title = "Wind noise reduction",
                    checked = windDetection,
                    onCheckedChange = onWind,
                )
            }
        }
    }

    if (musicMode != null || spaceAudio != null || focusMode != null) {
        SettingsGroup(key = "quality-effects", title = "Sound effects") {
            if (musicMode != null) {
                OverlayDropdownPreference(
                    items = MUSIC_MODE_LABELS,
                    selectedIndex = musicMode.coerceIn(0, MUSIC_MODE_LABELS.lastIndex),
                    title = "Music mode",
                    summary = MUSIC_MODE_LABELS[musicMode.coerceIn(0, MUSIC_MODE_LABELS.lastIndex)],
                    onSelectedIndexChange = onMusicMode,
                )
            }
            if (spaceAudio != null) {
                SwitchPreference(
                    title = "Space audio",
                    checked = spaceAudio,
                    onCheckedChange = onSpaceAudio,
                )
                if (spaceAudioMode != null) {
                    val values = deviceModeValues(spaceAudioMode)
                    OverlayDropdownPreference(
                        items = deviceModeLabels(values),
                        selectedIndex = values.indexOf(spaceAudioMode).coerceAtLeast(0),
                        title = "Space audio mode",
                        summary = "Device-defined — value $spaceAudioMode",
                        onSelectedIndexChange = { index ->
                            values.getOrNull(index)?.let(onSpaceAudioMode)
                        },
                    )
                }
            }
            if (focusMode != null) {
                SwitchPreference(
                    title = "Focus mode",
                    summary = "Silence interruptions while you work",
                    checked = focusMode != 0,
                    onCheckedChange = { onFocusMode(if (it) 1 else 0) },
                )
            }
        }
    }

    if (balance != null) {
        SettingsGroup(key = "quality-balance", title = "Balance") {
            CommitSliderPreference(
                title = "Left / right balance",
                value = balance.toFloat(),
                onCommit = { onBalance(it.toInt().coerceIn(0, 100)) },
                valueRange = 0f..100f,
                valueText = { balanceLabel(it.toInt().coerceIn(0, 100)) },
            )
        }
    }

    if (promptVolume != null) {
        SettingsGroup(key = "quality-prompt", title = "Prompt volume") {
            CommitSliderPreference(
                title = "Voice prompt volume",
                value = promptVolume.toFloat(),
                onCommit = { onPromptVolume(it.toInt()) },
                valueRange = 0f..(promptVolumeMax ?: 15).toFloat(),
                valueText = { "${it.toInt()}" },
            )
        }
    }

    if (volumeLeft != null && volumeRight != null) {
        SettingsGroup(key = "quality-volume", title = "Volume") {
            val max = (volumeMax ?: 15).coerceAtLeast(1)
            CommitSliderPreference(
                title = "Left",
                value = volumeLeft.toFloat(),
                onCommit = { onVolume(it.toInt().coerceIn(0, max), volumeRight) },
                valueRange = 0f..max.toFloat(),
                valueText = { "${it.toInt()}" },
            )
            CommitSliderPreference(
                title = "Right",
                value = volumeRight.toFloat(),
                onCommit = { onVolume(volumeLeft, it.toInt().coerceIn(0, max)) },
                valueRange = 0f..max.toFloat(),
                valueText = { "${it.toInt()}" },
            )
        }
    }
}

/**
 * Balance caption using the vendor's percentage scale: 50 is centre, and the percentage is
 * how far the attenuated channel is turned down (`EQInfoFragment` halves it).
 */
private fun balanceLabel(value: Int): String = when {
    value < 50 -> "Left " + (50 - value) * 2 + "%"
    value > 50 -> "Right " + (value - 50) * 2 + "%"
    else -> "Center"
}

// ---------------------------------------------------------------------------
// Power
// ---------------------------------------------------------------------------

private val AUTO_POWER_OFF_LABELS = listOf(
    "Never", "5 minutes", "10 minutes", "15 minutes", "30 minutes", "60 minutes",
)

/** Wire minutes for each dropdown entry; 0xFFFF is the "never" sentinel. */
private val AUTO_POWER_OFF_MINUTES = listOf(0xFFFF, 5, 10, 15, 30, 60)

fun LazyListScope.SettingsPowerPage(
    autoPowerOffMinutes: Int?,
    onAutoPowerOff: (Int) -> Unit,
) {
    if (autoPowerOffMinutes == null) {
        SettingsGroup(key = "power-empty") { NotReportedRow() }
        return
    }
    SettingsGroup(key = "power-main", title = "Auto power off") {
        val selectedIndex = remember(autoPowerOffMinutes) {
            val never = autoPowerOffMinutes >= 0xFFFF || autoPowerOffMinutes <= 0
            if (never) {
                0
            } else {
                AUTO_POWER_OFF_MINUTES.indexOf(autoPowerOffMinutes).coerceAtLeast(0)
            }
        }
        OverlayDropdownPreference(
            items = AUTO_POWER_OFF_LABELS,
            selectedIndex = selectedIndex,
            title = "Turn off when idle",
            summary = AUTO_POWER_OFF_LABELS[selectedIndex],
            onSelectedIndexChange = { index ->
                onAutoPowerOff(AUTO_POWER_OFF_MINUTES[index.coerceIn(AUTO_POWER_OFF_MINUTES.indices)])
            },
        )
    }
}

// ---------------------------------------------------------------------------
// LED / case
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsLedPage(
    ledSwitch: Boolean?,
    ledEffectIndex: Int?,
    onLedSwitch: (Boolean) -> Unit,
    onLedEffect: (Int) -> Unit,
    onFlashlight: (Boolean) -> Unit,
) {
    if (ledSwitch == null && ledEffectIndex == null) {
        SettingsGroup(key = "led-empty") { NotReportedRow() }
        return
    }

    SettingsGroup(key = "led-main", title = "Earbud LED") {
        if (ledSwitch != null) {
            SwitchPreference(
                title = "LED indicator",
                checked = ledSwitch,
                onCheckedChange = onLedSwitch,
            )
        }
        if (ledEffectIndex != null) {
            val effects = remember { (1..8).map { "Effect $it" } }
            OverlayDropdownPreference(
                items = effects,
                selectedIndex = ledEffectIndex.coerceIn(0, 7),
                title = "Light effect",
                summary = effects[ledEffectIndex.coerceIn(0, 7)],
                onSelectedIndexChange = onLedEffect,
            )
        }
    }

    SettingsGroup(key = "led-case", title = "Case") {
        ArrowPreference(
            title = "Find my earbuds",
            summary = "Flash the earbud LEDs",
            onClick = { onFlashlight(true) },
        )
    }
}

// ---------------------------------------------------------------------------
// More settings
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsMorePage(
    pairName: String?,
    firmwareLeft: String?,
    firmwareRight: String?,
    onPairName: (String) -> Unit,
    onSyncClock: () -> Unit,
    onResetDefault: () -> Unit,
    onClearPairing: () -> Unit,
    onFactoryReset: () -> Unit,
) {
    SettingsGroup(key = "more-identity", title = "Identity") {
        PairNameEditorRow(currentName = pairName, onCommit = onPairName)
        ArrowPreference(
            title = "Sync clock",
            summary = "Send the current time to the headset",
            onClick = onSyncClock,
        )
        ArrowPreference(
            title = "Firmware",
            summary = listOfNotNull(firmwareLeft, firmwareRight)
                .joinToString(" · ")
                .ifBlank { "Not reported" },
            onClick = null,
            enabled = false,
        )
    }

    SettingsGroup(key = "more-reset", title = "Reset") {
        ConfirmPreferenceRow(
            title = "Reset settings",
            summary = "Restore the headset's default settings",
            confirmTitle = "Reset settings?",
            confirmBody = "Every setting on the headset goes back to its default. Audio keeps playing.",
            confirmLabel = "Reset settings",
            onConfirm = onResetDefault,
        )
        ConfirmPreferenceRow(
            title = "Clear pairing",
            summary = "Forget the devices this headset remembers",
            confirmTitle = "Clear pairing?",
            confirmBody = "The headset forgets every paired phone and computer. You will need to pair again.",
            confirmLabel = "Clear pairing",
            onConfirm = onClearPairing,
        )
        ConfirmPreferenceRow(
            title = "Factory reset",
            summary = "Erase everything and restart the headset",
            confirmTitle = "Factory reset?",
            confirmBody = "All settings and pairings are erased. The headset restarts as if it were new.",
            confirmLabel = "Factory reset",
            onConfirm = onFactoryReset,
        )
    }
}

// ---------------------------------------------------------------------------
// About
// ---------------------------------------------------------------------------

/**
 * Facts about the connected headset: identity, firmware and protocol.
 *
 * These are the headset's own values, so they live on their own page instead of sharing
 * "About" with the app's version and licence information.
 */
fun LazyListScope.SettingsDeviceInfoPage(
    deviceName: String,
    address: String,
    firmwareLeft: String?,
    firmwareRight: String?,
    transport: String?,
) {
    SettingsGroup(key = "deviceinfo-main", title = "Headset") {
        ArrowPreference(title = "Name", summary = deviceName, onClick = null, enabled = false)
        ArrowPreference(title = "Address", summary = address, onClick = null, enabled = false)
        ArrowPreference(
            title = "Left firmware",
            summary = firmwareLeft ?: "Not reported",
            onClick = null,
            enabled = false,
        )
        if (firmwareRight != null) {
            ArrowPreference(
                title = "Right firmware",
                summary = firmwareRight,
                onClick = null,
                enabled = false,
            )
        }
        if (transport != null) {
            ArrowPreference(
                title = "Protocol",
                summary = transport,
                onClick = null,
                enabled = false,
            )
        }
    }
}

/**
 * About HyperQCY itself: version, licence, the system module and the credits.
 *
 * Headset-specific facts stay on [SettingsDeviceInfoPage], so this page reads the same for
 * every device.
 */
fun LazyListScope.SettingsAboutPage(
    deviceName: String,
    hyperIslandStatus: String,
    interfaceStyle: InterfaceStyle,
    onInterfaceStyleChange: (InterfaceStyle) -> Unit,
    uiLanguage: UiLanguage,
    onUiLanguageChange: (UiLanguage) -> Unit,
) {
    SettingsGroup(key = "about-appearance", title = "Appearance") {
        // The component family is a whole-app choice, so it lives where the user can
        // always reach it — the About page, not a device-dependent settings tree.
        OverlayDropdownPreference(
            items = InterfaceStyleChoices.map { it.second },
            selectedIndex = InterfaceStyleChoices.indexOfFirst { it.first == interfaceStyle }.coerceAtLeast(0),
            title = "Interface style",
            summary = interfaceStyle.label,
            onSelectedIndexChange = { index ->
                InterfaceStyleChoices.getOrNull(index)?.first?.let(onInterfaceStyleChange)
            },
        )
        OverlayDropdownPreference(
            items = LanguageChoices.map { it.second },
            selectedIndex = LanguageChoices.indexOfFirst { it.first == uiLanguage }.coerceAtLeast(0),
            title = "Language",
            summary = uiLanguage.label,
            onSelectedIndexChange = { index ->
                LanguageChoices.getOrNull(index)?.first?.let(onUiLanguageChange)
            },
        )
    }

    SettingsGroup(key = "about-app", title = "HyperQCY") {
        ArrowPreference(
            title = "App version",
            summary = BuildConfig.VERSION_NAME,
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "Licence",
            summary = "GPL-3.0-or-later · unofficial, community-built",
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "Dynamic island",
            summary = hyperIslandStatus,
            onClick = null,
            enabled = false,
        )
        RestartServicesPreference()
    }

    SettingsGroup(key = "about-module", title = "System module") {
        ConnectAnimationPreference(deviceName)
        PresentationPreference()
        MoreSettingsTargetPreference()
        ModuleStatusPreference()
        IslandTestPreference()
    }

    SettingsGroup(key = "about-credits", title = "Credits") {
        ArrowPreference(
            title = "Miuix",
            summary = "HyperOS-style components by yukonga · Apache-2.0",
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "ZeroUI",
            summary = "Miuix and Material 3 component kit · Apache-2.0",
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "HyperEars",
            summary = "System-bridge foundation · GPL-3.0",
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "OpenQCY Desktop",
            summary = "Protocol research · MIT",
            onClick = null,
            enabled = false,
        )
        ArrowPreference(
            title = "AutoEq",
            summary = "Correction curve data by jaakkopasanen · MIT",
            onClick = null,
            enabled = false,
        )
    }

    SettingsGroup(key = "about-links", title = "Community") {
        LinkPreference(
            title = "Maintainer mysellysenpai",
            summary = "t.me/mysellysenpai",
            url = "https://t.me/mysellysenpai",
        )
        LinkPreference(
            title = "Help chat",
            summary = "t.me/mysellyschat",
            url = "https://t.me/mysellyschat",
        )
    }

    SettingsGroup(key = "about-legal", title = "Disclaimer") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = "HyperQCY is an unofficial companion for QCY earbuds and is not " +
                    "affiliated with QCY or Xiaomi. Use at your own risk.",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Firmware updates, stores, accounts and shopping are deliberately " +
                    "out of scope.",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/** Interface-style choices, in the order the dropdown shows them. */
private val InterfaceStyleChoices = listOf(
    InterfaceStyle.Miuix to "Miuix",
    InterfaceStyle.Material to "Material 3",
)

/** Language choices, in the order the dropdown shows them. */
private val LanguageChoices = listOf(
    UiLanguage.System to "System",
    UiLanguage.English to "English",
    UiLanguage.Turkish to "Türkçe",
)

/** The visible label of a style/language choice. */
private val InterfaceStyle.label: String
    get() = InterfaceStyleChoices.firstOrNull { it.first == this }?.second ?: name

private val UiLanguage.label: String
    get() = LanguageChoices.firstOrNull { it.first == this }?.second ?: name

/** Opens [url] in the browser or the matching app (Telegram links resolve to the app). */
@Composable
private fun LinkPreference(title: String, summary: String, url: String) {
    val uriHandler = LocalUriHandler.current
    ArrowPreference(
        title = title,
        summary = summary,
        onClick = { runCatching { uriHandler.openUri(url) } },
    )
}

// ---------------------------------------------------------------------------
// Advanced
// ---------------------------------------------------------------------------

fun LazyListScope.SettingsAdvancedPage(
    envAdaptation: Int?,
    hearHealth: HearHealth?,
    playMode: Int?,
    aiAnc: AiAncState?,
    aiPick: SingleValuePicker?,
    compactness: Compactness?,
    onEnvAdaptation: (Int) -> Unit,
    onPlayMode: (Int) -> Unit,
    onAiAncEnabled: (Boolean) -> Unit,
    onOpenAiAnc: () -> Unit,
    onAiPick: (enabled: Boolean, index: Int) -> Unit,
    onCompactnessEnable: (Boolean) -> Unit,
) {
    if (envAdaptation != null) {
        SettingsGroup(key = "advanced-env", title = "Environment") {
            SwitchPreference(
                title = "Environmental adaptation",
                summary = "Adjust noise control to the room",
                checked = envAdaptation != 0,
                onCheckedChange = { onEnvAdaptation(if (it) 1 else 0) },
            )
        }
    }

    if (hearHealth != null) {
        SettingsGroup(key = "advanced-health", title = "Hearing health") {
            ArrowPreference(
                title = "Hearing health reading",
                summary = hearHealth.value.toString(),
                onClick = null,
                enabled = false,
            )
        }
    }

    if (playMode != null) {
        SettingsGroup(key = "advanced-play", title = "Playback") {
            val values = deviceModeValues(playMode)
            OverlayDropdownPreference(
                items = deviceModeLabels(values),
                selectedIndex = values.indexOf(playMode).coerceAtLeast(0),
                title = "Play mode",
                summary = "Device-defined — value $playMode",
                onSelectedIndexChange = { index ->
                    values.getOrNull(index)?.let(onPlayMode)
                },
            )
        }
    }

    if (aiAnc != null) {
        SettingsGroup(key = "advanced-aianc", title = "AI noise cancellation") {
            val enabled = aiAnc.status != AiAncState.STATUS_DISABLED
            SwitchPreference(
                title = "AI noise cancellation",
                summary = if (enabled) {
                    "Adapts cancellation to the noise around you"
                } else {
                    "Off — fixed noise-control settings apply"
                },
                checked = enabled,
                onCheckedChange = onAiAncEnabled,
            )
            ArrowPreference(
                title = "Noise cancellation settings",
                summary = aiAncActivityLabel(aiAnc),
                onClick = onOpenAiAnc,
            )
        }
    }

    if (aiPick != null) {
        SettingsGroup(key = "advanced-aipick", title = "AI mode") {
            // Panel type 117 (`AIPickingActivity`): one switch plus one selected index.
            // The panel supplies both the command id and the option names, so the list
            // is not reproducible here — the switch is live and the choice is read-only.
            SwitchPreference(
                title = "AI mode",
                summary = if (aiPick.enabled) {
                    "Selected option ${aiPick.index + 1}"
                } else {
                    "Off"
                },
                checked = aiPick.enabled,
                onCheckedChange = { onAiPick(it, aiPick.index) },
            )
            ArrowPreference(
                title = "Selected option",
                summary = "${aiPick.index + 1}",
                onClick = null,
                enabled = false,
            )
        }
    }

    if (compactness != null) {
        SettingsGroup(key = "advanced-compactness", title = "Earbuds fitting check") {
            val reported = compactness
            var running by remember { mutableStateOf(false) }
            // A STATUS_RESULT report means the measurement finished; drop back to idle.
            LaunchedEffect(reported.status) {
                if (reported.status == Compactness.STATUS_RESULT) {
                    running = false
                }
            }
            if (reported.status == Compactness.STATUS_RESULT) {
                ArrowPreference(
                    title = "Left eartip",
                    summary = compactnessResultLabel(reported.leftResult),
                    onClick = null,
                    enabled = false,
                )
                ArrowPreference(
                    title = "Right eartip",
                    summary = compactnessResultLabel(reported.rightResult),
                    onClick = null,
                    enabled = false,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        val next = !running
                        running = next
                        onCompactnessEnable(next)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        // APK `v2_compactness_start` / `v2_compactness_testing`.
                        text = if (running) "Checking" else "Start checking",
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
            Text(
                // APK `v2_compactness_info` and the `v2_compactness_tip1..3` marquee.
                text = "Tap Start checking before wearing both earbuds. " +
                    "Please keep the device still, test in a quiet environment, and don't talk.",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/**
 * Eartip seal score, matching the APK's `txt_compactness_result0..3` exactly:
 * 3 → "Good Fit", 2 and 1 → "Poor Fit", anything else → "Test Failed".
 * (The Chinese resources split 1 and 2; the English ones collapse both to "Poor Fit".)
 */
private fun compactnessResultLabel(result: Int): String = when (result) {
    3 -> "Good Fit"
    2, 1 -> "Poor Fit"
    else -> "Test Failed"
}