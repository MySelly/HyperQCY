package dev.hyperqcy.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import dev.hyperqcy.MainViewModel
import dev.hyperqcy.automation.automationSummary as automationHomeSummary
import dev.hyperqcy.bluetooth.BleScanner
import dev.hyperqcy.bluetooth.ConnectionState
import dev.hyperqcy.bluetooth.Transport
import dev.hyperqcy.protocol.AiAncState
import dev.hyperqcy.protocol.Alarm
import dev.hyperqcy.protocol.AncScene
import dev.hyperqcy.protocol.AncSetting
import dev.hyperqcy.protocol.BatteryStatus
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.Compactness
import dev.hyperqcy.protocol.EqPreset
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.FirmwareVersion
import dev.hyperqcy.protocol.GameConfig
import dev.hyperqcy.protocol.HeadActionCatalog
import dev.hyperqcy.protocol.HearHealth
import dev.hyperqcy.protocol.LedEffect
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.PairedPhone
import dev.hyperqcy.protocol.TouchAction
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.protocol.WearDetection
import dev.hyperqcy.ui.pages.SettingsAboutPage
import dev.hyperqcy.ui.pages.DemoModeScreen
import dev.hyperqcy.ui.pages.SettingsAppearancePage
import dev.hyperqcy.ui.pages.SettingsAiAncPage
import dev.hyperqcy.ui.pages.SettingsAdvancedPage
import dev.hyperqcy.ui.pages.SettingsAlarmsPage
import dev.hyperqcy.ui.pages.SettingsAutoEqPage
import dev.hyperqcy.ui.pages.SettingsAutomationPage
import dev.hyperqcy.ui.pages.SettingsDeviceInfoPage
import dev.hyperqcy.ui.pages.SettingsFirmwareProbePage
import dev.hyperqcy.ui.pages.SettingsGamePage
import dev.hyperqcy.ui.pages.SettingsHeadActionsPage
import dev.hyperqcy.ui.pages.SettingsInEarPage
import dev.hyperqcy.ui.pages.SettingsLedPage
import dev.hyperqcy.ui.pages.SettingsMorePage
import dev.hyperqcy.ui.pages.SettingsNoisePage
import dev.hyperqcy.ui.pages.SettingsPairedPhonesPage
import dev.hyperqcy.ui.pages.SettingsPowerPage
import dev.hyperqcy.ui.pages.SettingsQualityPage
import dev.hyperqcy.ui.pages.SettingsSleepPage
import dev.hyperqcy.ui.pages.SettingsSoundPage
import dev.hyperqcy.ui.pages.SettingsTouchPage
import dev.hyperqcy.ui.pages.SettingsTouchCheckPage
import dev.hyperqcy.ui.pages.SettingsUsbProbePage
import dev.hyperqcy.ui.pages.SettingsWearPage
import dev.hyperqcy.ui.pages.deviceHomeContent
import com.zeroui.kit.motion.LocalReducedMotion
import com.zeroui.kit.navigation.PageTransition
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.IconButton
import dev.hyperqcy.designsystem.Text
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.symbol.Refresh

/**
 * MIUI/HyperOS Settings host.
 *
 * When nothing is paired this is the Bluetooth device picker; once a headset is
 * connected it becomes the settings tree, with a back stack of sub-pages that
 * slide in from the right the way first-party Settings does.
 */
@Composable
fun HyperQCYApp(viewModel: MainViewModel = viewModel()) {
    val connection by viewModel.connectionState.collectAsStateWithLifecycle()
    val connectedDevice by viewModel.connectedDevice.collectAsStateWithLifecycle()
    val reportedName by viewModel.reportedName.collectAsStateWithLifecycle()
    val transport by viewModel.transport.collectAsStateWithLifecycle()
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val reconnecting by viewModel.reconnecting.collectAsStateWithLifecycle()
    val connecting by viewModel.connecting.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
    val uiLanguage by viewModel.uiLanguage.collectAsStateWithLifecycle()

    // Headsets answer battery polls instead of pushing every change, so the level is re-read
    // whenever the app returns to the foreground, not just once when the link opened.
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshBattery()
        // Swiping the app away closes the GATT link; re-open it when the app comes back
        // unless the user disconnected on purpose.
        viewModel.ensureConnection()
        onPauseOrDispose { }
    }

    val battery by viewModel.battery.collectAsStateWithLifecycle()
    val noiseMode by viewModel.noiseMode.collectAsStateWithLifecycle()
    val ancSetting by viewModel.ancSetting.collectAsStateWithLifecycle()
    val equalizer by viewModel.equalizer.collectAsStateWithLifecycle()
    val equalizerLeft by viewModel.equalizerLeft.collectAsStateWithLifecycle()
    val equalizerRight by viewModel.equalizerRight.collectAsStateWithLifecycle()
    val classicEq by viewModel.classicEq.collectAsStateWithLifecycle()
    val touchSettings by viewModel.touchSettings.collectAsStateWithLifecycle()
    val touchTestEvent by viewModel.touchTestEvent.collectAsStateWithLifecycle()
    // Bumped on every cmd-13 report so a repeated touch re-triggers the screen.
    var touchReportPulse by remember { mutableStateOf(0) }
    LaunchedEffect(viewModel) {
        viewModel.touchTestReports.collect { touchReportPulse++ }
    }
    val gameMode by viewModel.gameMode.collectAsStateWithLifecycle()
    val gameConfig by viewModel.gameConfig.collectAsStateWithLifecycle()
    val inEarDetection by viewModel.inEarDetection.collectAsStateWithLifecycle()
    val wearDetection by viewModel.wearDetection.collectAsStateWithLifecycle()
    val sleepMode by viewModel.sleepMode.collectAsStateWithLifecycle()
    val touchControls by viewModel.touchControls.collectAsStateWithLifecycle()
    val promptLanguage by viewModel.promptLanguage.collectAsStateWithLifecycle()
    val monitor by viewModel.monitor.collectAsStateWithLifecycle()
    val ldac by viewModel.ldac.collectAsStateWithLifecycle()
    val multipoint by viewModel.multipoint.collectAsStateWithLifecycle()
    val windDetection by viewModel.windDetection.collectAsStateWithLifecycle()
    val promptVolume by viewModel.promptVolume.collectAsStateWithLifecycle()
    val autoPowerOff by viewModel.autoPowerOff.collectAsStateWithLifecycle()
    val disconnectPowerOff by viewModel.disconnectPowerOff.collectAsStateWithLifecycle()
    val balance by viewModel.balance.collectAsStateWithLifecycle()
    val pairName by viewModel.pairName.collectAsStateWithLifecycle()
    val volume by viewModel.volume.collectAsStateWithLifecycle()
    val ledEffect by viewModel.ledEffect.collectAsStateWithLifecycle()
    val ledSwitch by viewModel.ledSwitch.collectAsStateWithLifecycle()
    val spaceAudio by viewModel.spaceAudio.collectAsStateWithLifecycle()
    val spaceAudioMode by viewModel.spaceAudioMode.collectAsStateWithLifecycle()
    val musicMode by viewModel.musicMode.collectAsStateWithLifecycle()
    val envAdaptation by viewModel.envAdaptation.collectAsStateWithLifecycle()
    val focusMode by viewModel.focusMode.collectAsStateWithLifecycle()
    val hearHealth by viewModel.hearHealth.collectAsStateWithLifecycle()
    val inEarSensitivity by viewModel.inEarSensitivity.collectAsStateWithLifecycle()
    val playMode by viewModel.playMode.collectAsStateWithLifecycle()
    val headActionEnabled by viewModel.headActionEnabled.collectAsStateWithLifecycle()
    val headActions by viewModel.headActions.collectAsStateWithLifecycle()
    val compactness by viewModel.compactness.collectAsStateWithLifecycle()
    val aiAnc by viewModel.aiAnc.collectAsStateWithLifecycle()
    val aiAncDefaults by viewModel.aiAncDefaults.collectAsStateWithLifecycle()
    val aiAncConfigs by viewModel.aiAncConfigs.collectAsStateWithLifecycle()
    val aiPick by viewModel.aiPick.collectAsStateWithLifecycle()
    val firmwareVersion by viewModel.firmwareVersion.collectAsStateWithLifecycle()
    val alarms by viewModel.alarms.collectAsStateWithLifecycle()
    val pairedPhones by viewModel.pairedPhones.collectAsStateWithLifecycle()
    val phoneActionStatus by viewModel.phoneActionStatus.collectAsStateWithLifecycle()
    val automationConfig by viewModel.automationState.collectAsStateWithLifecycle()
    val probeRun by viewModel.probeState.collectAsStateWithLifecycle()
    val probeDiff by viewModel.probeDiff.collectAsStateWithLifecycle()
    val savedProbeReports by viewModel.savedProbeReports.collectAsStateWithLifecycle()
    val autoEqStatus by viewModel.autoEqStatus.collectAsStateWithLifecycle()
    val savedAutoEqProfile by viewModel.savedAutoEqProfile.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val permissions = rememberBlePermissions()
    val notifications = rememberNotificationPermission()
    // Which per-ear curve the sound page is editing (only used when cmds 70/71 report).
    var eqEarLeft by remember { mutableStateOf(true) }
    // Firmware probe: whether the next run sweeps every id, not just the documented ones.
    var probeThorough by remember { mutableStateOf(false) }
    val connected = connection as? ConnectionState.Connected
    val activeDevice = connectedDevice
        ?: devices.firstOrNull { it.address == connected?.address }
    // The scan name is often missing ("QCY headset"); once connected the headset names
    // itself, and that name is what the model-specific tables are keyed by.
    val deviceName = reportedName ?: activeDevice?.displayName ?: "QCY headset"

    if (connected == null) {
        var showAppearance by remember { mutableStateOf(false) }
        var showDemo by remember { mutableStateOf(false) }
        var showUsbProbe by remember { mutableStateOf(false) }
        BackHandler(enabled = (showAppearance || showUsbProbe) && !showDemo) {
            showAppearance = false
            showUsbProbe = false
        }
        when {
            showDemo -> DemoModeScreen(
                appearance = appearance,
                onAppearanceChange = viewModel::setAppearance,
                uiLanguage = uiLanguage,
                onUiLanguageChange = viewModel::setUiLanguage,
                onExit = { showDemo = false },
            )
            showAppearance -> SettingsPageScaffold(
                title = SettingsDestination.APPEARANCE.title,
                onBack = { showAppearance = false },
            ) {
                SettingsAppearancePage(settings = appearance, onChange = viewModel::setAppearance)
            }
            showUsbProbe -> SettingsPageScaffold(
                title = SettingsDestination.USB_PROBE.title,
                onBack = { showUsbProbe = false },
            ) {
                SettingsUsbProbePage()
            }
            else -> ScanScreen(
                devices = devices,
                scanning = scanning,
                reconnecting = reconnecting,
                connecting = connecting,
                busy = busy,
                error = error,
                permissionsGranted = permissions.granted,
                onRequestPermissions = permissions.request,
                onToggleScan = viewModel::toggleScan,
                onConnect = viewModel::connect,
                onCancelConnect = viewModel::cancelConnect,
                onDismissError = viewModel::clearError,
                onOpenAppearance = { showAppearance = true },
                onOpenDemo = { showDemo = true },
                onOpenUsbProbe = { showUsbProbe = true },
            )
        }
        return
    }

    var nav by remember { mutableStateOf(SettingsNav()) }

    // A drop or reconnect always lands back on the device home page.
    LaunchedEffect(connected.address) {
        nav = SettingsNav().resetTo(SettingsDestination.DEVICE)
    }

    val current = nav.current ?: SettingsDestination.DEVICE
    val isRoot = current == SettingsDestination.DEVICE
    // The page follows the system back gesture while the finger is still down, then pops
    // when the gesture commits. At the device home page the platform default (leave the
    // app) is what we want.
    val backOffset = remember { Animatable(0f) }
    PredictiveBackHandler(enabled = !isRoot) { progress ->
        try {
            progress.collect { event -> backOffset.snapTo(event.progress.coerceIn(0f, 1f)) }
            withContext(NonCancellable) {
                nav = nav.pop()
                backOffset.animateTo(0f, tween(180))
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                backOffset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
            }
            throw cancelled
        }
    }
    val useButtonIds = remember(deviceName) {
        BleScanner.baseKeyOf(deviceName) in setOf("h3", "h3anc", "h3s")
    }
    // JieLi models answer slower and some never report a feature at all; their pages stay
    // reachable anyway, because the vendor app writes those features without a read.
    val isJieLi = transport == Transport.JIELI

    val reducedMotion = LocalReducedMotion.current
    // Recompose only when the drag starts or ends; the progress itself stays in the
    // graphicsLayer lambdas so the page does not recompose on every gesture frame.
    val dragging by remember { derivedStateOf { backOffset.value > 0f } }
    // Scroll positions survive leaving a page and coming back to it.
    val pageListStates = remember { mutableMapOf<SettingsDestination, LazyListState>() }
    val renderDestination: @Composable (SettingsDestination) -> Unit = { destination ->
        val pageIsRoot = destination == SettingsDestination.DEVICE
        val listState = pageListStates.getOrPut(destination) { LazyListState() }
        SettingsPageScaffold(
            title = destination.title,
            onBack = if (pageIsRoot) viewModel::disconnect else ({ nav = nav.pop() }),
            subtitle = if (destination == SettingsDestination.DEVICE) deviceName else "",
            actions = {
                // Kept out of the subtitle slot: the bar changes height when a subtitle
                // appears and vanishes, which pushed the page content around.
                AnimatedVisibility(
                    visible = busy,
                    enter = fadeIn(tween(150)) + expandHorizontally(tween(180)),
                    exit = fadeOut(tween(200)) + shrinkHorizontally(tween(200)),
                ) {
                    Text(
                        text = "Applying…",
                        style = ZeroTheme.typography.caption,
                        color = ZeroTheme.colors.contentMuted,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
                if (pageIsRoot) {
                    IconButton(onClick = viewModel::refresh, enabled = !busy) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                            contentDescription = "Refresh",
                        )
                    }
                }
            },
            listState = listState,
        ) {
            if (error != null) {
                val errorMessage = error
                item(key = "error") {
                    ArrowPreference(
                        title = errorMessage.orEmpty(),
                        summary = "Tap to dismiss",
                        onClick = viewModel::clearError,
                    )
                }
            }

            when (destination) {
                SettingsDestination.DEVICE -> deviceHomeContent(
                    deviceName = deviceName,
                    address = connected.address,
                    battery = battery,
                    firmware = firmwareVersion,
                    transportLabel = transportLabel(transport),
                    noiseSummary = noiseSummary(noiseMode, ancSetting, deviceName)
                        ?: if (isJieLi) "Tap to configure noise cancellation" else null,
                    soundSummary = soundSummary(equalizer, equalizerLeft, equalizerRight)
                        ?: classicEqSummary(classicEq)
                        ?: if (isJieLi) "Graphic equaliser · 10 bands" else null,
                    touchSummary = touchSummary(touchSettings)
                        ?: if (useButtonIds || isJieLi) "Not reported — tap to re-read" else null,
                    headActionsSummary = headActionsSummary(headActionEnabled, headActions),
                    wearSummary = wearSummary(wearDetection),
                    inEarSummary = inEarSummary(inEarDetection, inEarSensitivity),
                    gameSummary = gameSummary(gameMode, gameConfig),
                    sleepSummary = sleepSummary(sleepMode),
                    qualitySummary = qualitySummary(ldac, multipoint, windDetection),
                    pairedPhonesSummary = pairedPhonesSummary(pairedPhones),
                    powerSummary = powerSummary(autoPowerOff?.minutes),
                    ledSummary = ledSummary(ledSwitch, ledEffect?.effectIndex),
                    alarmsSummary = alarmsSummary(alarms),
                    advancedSummary = advancedSummary(
                        envAdaptation = envAdaptation,
                        hearHealth = hearHealth,
                        playMode = playMode,
                        aiAnc = aiAnc,
                        compactness = compactness,
                    ),
                    automationSummary = automationHomeSummary(automationConfig),
                    onOpen = { nav = nav.push(it) },
                    onDisconnect = viewModel::disconnect,
                    onForget = viewModel::forgetDevice,
                )

                SettingsDestination.NOISE -> SettingsNoisePage(
                    noiseMode = noiseMode,
                    anc = ancSetting,
                    monitor = monitor,
                    onMode = viewModel::setNoiseMode,
                    onScene = viewModel::setAncScene,
                    onLevel = viewModel::setAncLevel,
                    onMonitor = viewModel::setMonitor,
                    available = isJieLi,
                    deviceName = deviceName,
                )

                SettingsDestination.SOUND -> SettingsSoundPage(
                    eq = equalizer,
                    eqLeft = equalizerLeft,
                    eqRight = equalizerRight,
                    earLeftSelected = eqEarLeft,
                    onSelectEar = { eqEarLeft = it },
                    onPreset = viewModel::setEqPreset,
                    onBand = viewModel::setEqBand,
                    onMasterGain = viewModel::setEqMasterGain,
                    onReset = viewModel::resetEqualizer,
                    classicEq = classicEq,
                    available = isJieLi,
                    onClassicPreset = viewModel::setClassicEqPreset,
                    onClassicBand = { index, gain, base -> viewModel.setClassicEqBand(index, gain, base) },
                    onClassicReset = viewModel::resetClassicEq,
                    onImportEq = viewModel::importSharedEq,
                    onOpenAutoEq = { nav = nav.push(SettingsDestination.AUTOEQ) },
                    deviceName = deviceName,
                    onPanelEq = { viewModel.usePanelEqLayout(it, deviceName) },
                    oldEqSliders = appearance.oldEqSliders,
                    onOldEqSliders = { viewModel.setAppearance(appearance.copy(oldEqSliders = it)) },
                )

                SettingsDestination.AUTOEQ -> SettingsAutoEqPage(
                    deviceName = deviceName,
                    profiles = viewModel.autoEqProfiles,
                    status = autoEqStatus,
                    savedProfileName = savedAutoEqProfile,
                    onApply = viewModel::applyAutoEq,
                    onClearSaved = viewModel::clearSavedAutoEq,
                )

                SettingsDestination.TOUCH -> {
                    item(key = "touch-reload") {
                        LaunchedEffect(Unit) { viewModel.reloadTouchSettings() }
                    }
                    SettingsTouchPage(
                        settings = touchSettings,
                        useButtonIds = useButtonIds,
                        deviceName = deviceName,
                        onAction = viewModel::setTouchAction,
                        onOpenTouchCheck = { nav = nav.push(SettingsDestination.TOUCH_CHECK) },
                        onReload = viewModel::reloadTouchSettings,
                        available = isJieLi,
                        touchEnabled = touchControls,
                        onTouchEnabled = viewModel::setTouchControls,
                    )
                }

                SettingsDestination.TOUCH_CHECK -> SettingsTouchCheckPage(
                    event = touchTestEvent,
                    pulse = touchReportPulse,
                    onTestMode = viewModel::setTouchTest,
                )

                SettingsDestination.HEAD_ACTIONS -> SettingsHeadActionsPage(
                    enabled = headActionEnabled,
                    actions = headActions,
                    catalog = HeadActionCatalog.EMPTY,
                    onEnabled = viewModel::setHeadActionEnabled,
                    onAssign = viewModel::setHeadAction,
                )

                SettingsDestination.WEAR -> SettingsWearPage(
                    wear = wearDetection,
                    onEnabled = { enabled ->
                        wearDetection?.let {
                            viewModel.setWearDetection(it.copy(enabled = enabled))
                        }
                    },
                    onMusicAction = { action ->
                        wearDetection?.let {
                            viewModel.setWearDetection(it.copy(musicAction = action))
                        }
                    },
                    onAncAction = { action ->
                        wearDetection?.let {
                            viewModel.setWearDetection(it.copy(ancAction = action))
                        }
                    },
                    onToneEnable = { enabled ->
                        wearDetection?.let {
                            viewModel.setWearDetection(it.copy(toneEnable = enabled))
                        }
                    },
                )

                SettingsDestination.IN_EAR -> SettingsInEarPage(
                    enabled = inEarDetection,
                    sensitivity = inEarSensitivity,
                    onEnabled = viewModel::setInEarDetection,
                    onSensitivity = viewModel::setInEarSensitivity,
                )

                SettingsDestination.GAME -> SettingsGamePage(
                    gameMode = gameMode,
                    gameConfig = gameConfig,
                    onGameMode = viewModel::setGameMode,
                    onGameConfig = viewModel::setGameConfig,
                    deviceName = deviceName,
                )

                SettingsDestination.SLEEP -> SettingsSleepPage(
                    sleepMode = sleepMode,
                    onSleepMode = viewModel::setSleepMode,
                )

                SettingsDestination.QUALITY -> SettingsQualityPage(
                    ldac = ldac,
                    multipoint = multipoint,
                    windDetection = windDetection,
                    balance = balance?.value,
                    promptVolume = promptVolume?.current,
                    promptVolumeMax = promptVolume?.max,
                    promptLanguage = promptLanguage,
                    musicMode = musicMode,
                    spaceAudio = spaceAudio,
                    spaceAudioMode = spaceAudioMode,
                    focusMode = focusMode,
                    volumeLeft = volume?.left,
                    volumeRight = volume?.right,
                    volumeMax = volume?.max,
                    deviceName = deviceName,
                    onLdac = viewModel::setLdac,
                    onMultipoint = viewModel::setMultipoint,
                    onWind = viewModel::setWindDetection,
                    onBalance = viewModel::setBalance,
                    onPromptVolume = viewModel::setPromptVolume,
                    onPromptLanguage = viewModel::setPromptLanguage,
                    onMusicMode = viewModel::setMusicMode,
                    onSpaceAudio = viewModel::setSpaceAudio,
                    onSpaceAudioMode = viewModel::setSpaceAudioMode,
                    onFocusMode = viewModel::setFocusMode,
                    onVolume = viewModel::setVolume,
                )

                SettingsDestination.POWER -> SettingsPowerPage(
                    autoPowerOffMinutes = autoPowerOff?.minutes,
                    onAutoPowerOff = viewModel::setAutoPowerOff,
                    disconnectPowerOffMinutes = disconnectPowerOff?.minutes,
                    onDisconnectPowerOff = viewModel::setDisconnectPowerOff,
                )

                SettingsDestination.LED -> SettingsLedPage(
                    ledSwitch = ledSwitch,
                    ledEffectIndex = ledEffect?.effectIndex,
                    onLedSwitch = viewModel::setLedSwitch,
                    onLedEffect = { index ->
                        val currentEffect = ledEffect
                        if (currentEffect != null) {
                            viewModel.setLedEffect(currentEffect.copy(effectIndex = index))
                        } else {
                            viewModel.setLedEffect(
                                LedEffect(speed = 0, brightness = 0xFF, effectIndex = index),
                            )
                        }
                    },
                    onFlashlight = viewModel::flashlight,
                )

                SettingsDestination.PAIRED -> SettingsPairedPhonesPage(
                    phones = pairedPhones,
                    actionStatus = phoneActionStatus,
                    onConnect = viewModel::connectPairedPhone,
                    onDisconnect = viewModel::disconnectPairedPhone,
                    onDelete = viewModel::deletePairedPhone,
                    onDismissStatus = viewModel::clearPhoneActionStatus,
                )

                SettingsDestination.ALARMS -> SettingsAlarmsPage(
                    alarms = alarms,
                    onAdd = viewModel::addAlarm,
                    onEdit = viewModel::editAlarm,
                    onToggle = viewModel::setAlarmEnabled,
                    onDelete = viewModel::deleteAlarm,
                )

                SettingsDestination.AUTOMATION -> SettingsAutomationPage(
                    config = automationConfig,
                    deviceName = deviceName,
                    notificationsAllowed = notifications.granted,
                    onRequestNotifications = notifications.request,
                    onOpenNotificationSettings = notifications.openSettings,
                    onConfig = viewModel::updateAutomation,
                    onSaveProfile = viewModel::saveAutomationProfile,
                    onClearProfile = viewModel::clearAutomationProfile,
                )

                SettingsDestination.MORE -> {
                    SettingsMorePage(
                        pairName = pairName?.name,
                        firmwareLeft = firmwareVersion?.leftString,
                        firmwareRight = firmwareVersion?.rightString,
                        onPairName = viewModel::setPairName,
                        onResetDefault = viewModel::resetDefault,
                        onClearPairing = viewModel::clearPairing,
                        onFactoryReset = viewModel::factoryReset,
                    )
                }

                SettingsDestination.ADVANCED -> SettingsAdvancedPage(
                    envAdaptation = envAdaptation,
                    hearHealth = hearHealth,
                    playMode = playMode,
                    aiAnc = aiAnc,
                    aiPick = aiPick,
                    compactness = compactness,
                    onEnvAdaptation = viewModel::setEnvAdaptation,
                    onPlayMode = viewModel::setPlayMode,
                    onAiAncEnabled = viewModel::setAiAncEnabled,
                    onOpenAiAnc = { nav = nav.push(SettingsDestination.AIANC) },
                    onAiPick = viewModel::setAiPick,
                    onCompactnessEnable = viewModel::setCompactnessEnabled,
                )

                SettingsDestination.AIANC -> SettingsAiAncPage(
                    state = aiAnc,
                    defaults = aiAncDefaults,
                    configs = aiAncConfigs,
                    onEnabled = viewModel::setAiAncEnabled,
                    onApplyEntry = viewModel::setAiAncConfig,
                    onReset = viewModel::resetAiAncConfigs,
                    onEnterPreview = viewModel::enterAiAncPreview,
                    onPreview = viewModel::previewAiAnc,
                    onExitPreview = viewModel::exitAiAncPreview,
                    onRefresh = viewModel::refreshAiAnc,
                )

                SettingsDestination.DEVICE_INFO -> SettingsDeviceInfoPage(
                    deviceName = deviceName,
                    address = connected.address,
                    firmwareLeft = firmwareVersion?.leftString,
                    firmwareRight = firmwareVersion?.rightString,
                    transport = transportLabel(transport),
                )

                SettingsDestination.ABOUT -> SettingsAboutPage(
                    uiLanguage = uiLanguage,
                    onUiLanguageChange = viewModel::setUiLanguage,
                    onAppearance = { nav = nav.push(SettingsDestination.APPEARANCE) },
                )

                SettingsDestination.APPEARANCE -> SettingsAppearancePage(
                    settings = appearance,
                    onChange = viewModel::setAppearance,
                )

                SettingsDestination.FIRMWARE -> SettingsFirmwareProbePage(
                    run = probeRun,
                    thorough = probeThorough,
                    diff = probeDiff,
                    savedReports = savedProbeReports,
                    onThoroughChange = { probeThorough = it },
                    onStart = viewModel::startFirmwareProbe,
                    onStop = viewModel::stopFirmwareProbe,
                    onCompare = viewModel::compareProbeReports,
                    onRefreshReports = viewModel::refreshSavedProbeReports,
                )

                SettingsDestination.USB_PROBE -> SettingsUsbProbePage()
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        // Under the page being dragged back, draw the page it returns to.
        if (dragging && nav.stack.size >= 2) {
            val previous = nav.stack[nav.stack.size - 2]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val progress = backOffset.value
                        val scale = 0.92f + 0.08f * progress
                        scaleX = scale
                        scaleY = scale
                    },
            ) {
                renderDestination(previous)
            }
        }
        AnimatedContent(
            targetState = current,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val progress = backOffset.value
                    translationX = progress * size.width * 0.32f
                    val scale = 1f - progress * 0.06f
                    scaleX = scale
                    scaleY = scale
                    alpha = 1f - progress * 0.25f
                },
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(120)) togetherWith fadeOut(tween(90))
                } else {
                    val forward = targetState.ordinal >= initialState.ordinal
                    val offset = if (forward) 1 else -1
                    val slide = slideInHorizontally { it * offset } togetherWith
                        slideOutHorizontally { it * -offset }
                    if (appearance.pageTransition == PageTransition.SlideFade) {
                        slideInHorizontally { it * offset } + fadeIn(tween(220)) togetherWith
                            slideOutHorizontally { it * -offset } + fadeOut(tween(160))
                    } else {
                        slide
                    }
                }
            },
            label = "settings-page",
        ) { destination ->
            renderDestination(destination)
        }
    }
}

private fun transportLabel(transport: Transport?): String? = when (transport) {
    Transport.A001 -> "QCY A001"
    Transport.JIELI -> "JieLi RCSP"
    null -> null
}

private fun noiseSummary(mode: NoiseMode?, anc: AncSetting?, deviceName: String?): String? {
    if (mode == null) return null
    val label = when (mode) {
        NoiseMode.OFF -> "Off"
        NoiseMode.ANC -> "Noise cancellation"
        NoiseMode.TRANSPARENCY -> "Transparency"
    }
    val scene = if (mode == NoiseMode.ANC && anc != null) {
        AncScene.fromSubScene(deviceName, anc.subScene)?.name
            ?.lowercase()
            ?.replaceFirstChar { it.titlecase() }
    } else {
        null
    }
    val level = if (mode == NoiseMode.ANC && anc != null) "Level ${anc.level}" else null
    return listOfNotNull(label, scene, level).joinToString(" · ")
}

private fun soundSummary(eq: EqSettings?, eqLeft: EqSettings?, eqRight: EqSettings?): String? {
    val active = eq ?: eqLeft ?: eqRight ?: return null
    val preset = EqPreset.fromIndex(active.index).name
    val bands = if (active.bands.isEmpty()) null else "${active.bands.size} bands"
    val ear = if (eqLeft != null && eqRight != null) "Per-ear" else null
    return listOfNotNull(preset, bands, ear).joinToString(" · ").ifBlank { null }
}

/** Summary for the SDK graphic equaliser used by models without a parametric EQ. */
private fun classicEqSummary(eq: ClassicEqualizer?): String? {
    if (eq == null) return null
    val curve = ClassicEqualizer.presetLabel(eq.mode)
    return "$curve · ${ClassicEqualizer.BAND_COUNT} bands"
}

private fun touchSummary(settings: TouchSettings?): String? {
    val map = settings?.actions ?: return null
    if (map.isEmpty()) return null
    val configured = map.values.count { wire ->
        TouchAction.fromWire(wire)?.let { it != TouchAction.NONE } == true
    }
    return if (configured == 0) "No gestures mapped" else "$configured gestures mapped"
}

private fun wearSummary(wear: WearDetection?): String? {
    if (wear == null) return null
    return if (wear.enabled) "Auto play / pause on" else "Auto play / pause off"
}

private fun inEarSummary(enabled: Boolean?, sensitivity: Int?): String? {
    if (enabled == null && sensitivity == null) return null
    val state = when (enabled) {
        true -> "On"
        false -> "Off"
        null -> null
    }
    return listOfNotNull(state, sensitivity?.let { "Sensitivity $it" })
        .joinToString(" · ").ifBlank { null }
}

private fun gameSummary(gameMode: Boolean?, gameConfig: GameConfig?): String? {
    if (gameConfig != null) {
        return if (gameConfig.enabled) {
            if (gameConfig.tipEnabled) "Low-latency on · Game EQ" else "Low-latency on"
        } else {
            "Low-latency off"
        }
    }
    return when (gameMode) {
        true -> "Low-latency on"
        false -> "Low-latency off"
        null -> null
    }
}

private fun sleepSummary(sleepMode: Boolean?): String? = when (sleepMode) {
    true -> "On"
    false -> "Off"
    null -> null
}

private fun qualitySummary(ldac: Boolean?, multipoint: Boolean?, wind: Boolean?): String? {
    if (ldac == null && multipoint == null && wind == null) return null
    return listOfNotNull(
        if (ldac != null) (if (ldac) "LDAC on" else "LDAC off") else null,
        if (multipoint != null) (if (multipoint) "Multipoint" else "Single device") else null,
        if (wind == true) "Wind reduction" else null,
    ).joinToString(" · ").ifBlank { null }
}

private fun powerSummary(autoOffMinutes: Int?): String? {
    if (autoOffMinutes == null) return null
    return when {
        autoOffMinutes >= 0xFFFF || autoOffMinutes <= 0 -> "Auto power off never"
        autoOffMinutes < 60 -> "Power off after ${autoOffMinutes}m"
        else -> "Power off after ${autoOffMinutes / 60}h"
    }
}

private fun ledSummary(ledSwitch: Boolean?, effectIndex: Int?): String? {
    if (ledSwitch == null && effectIndex == null) return null
    return listOfNotNull(
        if (ledSwitch != null) (if (ledSwitch) "LED on" else "LED off") else null,
        effectIndex?.let { "Effect ${it + 1}" },
    ).joinToString(" · ").ifBlank { null }
}

/** Null until the headset answers cmd 63; empty list is a reported "no alarms". */
private fun alarmsSummary(alarms: List<Alarm>?): String? {
    if (alarms == null) return null
    return when (alarms.size) {
        0 -> "No alarms"
        1 -> "1 alarm"
        else -> "${alarms.size} alarms"
    }
}

/** Null until the headset answers cmd 77; empty list is a reported "no phones". */
private fun pairedPhonesSummary(phones: List<PairedPhone>?): String? {
    if (phones == null) return null
    if (phones.isEmpty()) return "No paired phones"
    val linked = phones.count { it.isConnected }
    val history = phones.size - linked
    return listOfNotNull(
        when (linked) {
            0 -> null
            1 -> "1 connected"
            else -> "$linked connected"
        },
        when (history) {
            0 -> null
            1 -> "1 in history"
            else -> "$history in history"
        },
    ).joinToString(" · ").ifBlank { "No paired phones" }
}

/** Null until the headset answers cmd 80 or 81; a reported off switch is still reported. */
private fun headActionsSummary(enabled: Boolean?, actions: TouchSettings?): String? {
    if (enabled == null && actions == null) return null
    if (enabled == false) return "Off"
    val count = actions?.actions?.size ?: 0
    return when {
        count == 0 -> "On"
        count == 1 -> "1 gesture"
        else -> "$count gestures"
    }
}

private fun advancedSummary(
    envAdaptation: Int?,
    hearHealth: HearHealth?,
    playMode: Int?,
    aiAnc: AiAncState?,
    compactness: Compactness?,
): String? {
    if (envAdaptation == null && hearHealth == null &&
        playMode == null && aiAnc == null && compactness == null
    ) {
        return null
    }
    return listOfNotNull(
        if (envAdaptation != null && envAdaptation != 0) "Env adaptation" else null,
        if (aiAnc != null) "AI ANC" else null,
        if (compactness != null) "Eartip fit" else null,
        if (playMode != null) "Play mode" else null,
        if (hearHealth != null) "Hearing health" else null,
    ).joinToString(" · ").ifBlank { "Reported" }
}