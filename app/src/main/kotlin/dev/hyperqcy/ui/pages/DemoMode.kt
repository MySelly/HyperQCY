package dev.hyperqcy.ui.pages

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.LazyListState
import dev.hyperqcy.automation.DeviceAutomation
import dev.hyperqcy.designsystem.AppearanceSettings
import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.diagnostics.ProbeRun
import dev.hyperqcy.protocol.AiAncState
import dev.hyperqcy.protocol.Alarm
import dev.hyperqcy.protocol.AncSetting
import dev.hyperqcy.protocol.BatteryStatus
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.Compactness
import dev.hyperqcy.protocol.EqPanelPresets
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.FirmwareVersion
import dev.hyperqcy.protocol.GameConfig
import dev.hyperqcy.protocol.HearHealth
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.PairedPhone
import dev.hyperqcy.protocol.PromptLanguage
import dev.hyperqcy.protocol.QcyCommandId
import dev.hyperqcy.protocol.SingleValuePicker
import dev.hyperqcy.protocol.TouchAction
import dev.hyperqcy.protocol.TouchGesture
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.protocol.WearDetection
import dev.hyperqcy.protocol.autoeq.QcyAutoEqProfiles
import dev.hyperqcy.protocol.onPanelLayout
import dev.hyperqcy.protocol.withCurve
import dev.hyperqcy.ui.SettingsDestination
import dev.hyperqcy.ui.SettingsNav
import dev.hyperqcy.ui.SettingsPageScaffold

/**
 * Demo mode: the whole settings tree populated with sample QCY H3S data and no Bluetooth
 * at all. Every control edits local state so the UI can be checked without a headset.
 *
 * Appearance and language changes are forwarded to the real app state, so theme edits made
 * here apply to the app just like on the Appearance page reached from a connected device.
 */
@Composable
fun DemoModeScreen(
    appearance: AppearanceSettings,
    onAppearanceChange: (AppearanceSettings) -> Unit,
    uiLanguage: UiLanguage,
    onUiLanguageChange: (UiLanguage) -> Unit,
    onExit: () -> Unit,
) {
    val state = remember { DemoState() }
    val pageListStates = remember { mutableMapOf<SettingsDestination, LazyListState>() }
    var nav by remember { mutableStateOf(SettingsNav().resetTo(SettingsDestination.DEVICE)) }
    val current = nav.current ?: SettingsDestination.DEVICE
    val isRoot = current == SettingsDestination.DEVICE

    BackHandler {
        if (isRoot) onExit() else nav = nav.pop()
    }

    AnimatedContent(
        targetState = current,
        transitionSpec = {
            val forward = targetState.ordinal >= initialState.ordinal
            val offset = if (forward) 1 else -1
            slideInHorizontally { it * offset } togetherWith
                slideOutHorizontally { it * -offset }
        },
        label = "demo-page",
    ) { destination ->
        SettingsPageScaffold(
            title = destination.title,
            onBack = if (isRoot) onExit else ({ nav = nav.pop() }),
            subtitle = if (isRoot) "Demo · sample data" else "",
            listState = pageListStates.getOrPut(destination) { LazyListState() },
        ) {
            when (destination) {
                SettingsDestination.DEVICE -> deviceHomeContent(
                    deviceName = "QCY H3S",
                    address = DEMO_ADDRESS,
                    battery = BatteryStatus(78, 64, 85, false, true, false),
                    firmware = DEMO_FIRMWARE,
                    transportLabel = "JieLi RCSP",
                    noiseSummary = "Noise cancellation · Indoor",
                    soundSummary = "Pop · 10 bands",
                    touchSummary = "6 gestures",
                    headActionsSummary = "3 gestures",
                    wearSummary = "On",
                    inEarSummary = "On · Normal",
                    gameSummary = "On",
                    sleepSummary = "On",
                    qualitySummary = "LDAC · Multipoint",
                    pairedPhonesSummary = "2 phones",
                    powerSummary = "30 min",
                    ledSummary = "On · Effect 2",
                    alarmsSummary = "1 alarm",
                    advancedSummary = "AI ANC · Play mode",
                    automationSummary = "Phone features",
                    onOpen = { nav = nav.push(it) },
                    onDisconnect = onExit,
                    onForget = onExit,
                )

                SettingsDestination.NOISE -> SettingsNoisePage(
                    noiseMode = state.noiseMode,
                    anc = state.anc,
                    monitor = state.monitor,
                    onMode = { mode ->
                        state.noiseMode = mode
                        state.anc = state.anc?.copy(mode = mode)
                    },
                    onScene = { scene ->
                        state.anc = state.anc?.copy(
                            mode = NoiseMode.ANC,
                            subScene = scene.subScene,
                            level = scene.noiseValue,
                        )
                        state.noiseMode = NoiseMode.ANC
                    },
                    onLevel = { state.anc = state.anc?.copy(level = it) },
                    onMonitor = { state.monitor = it },
                    available = true,
                    deviceName = "QCY H3S",
                )

                SettingsDestination.SOUND -> SettingsSoundPage(
                    eq = state.eq,
                    eqLeft = null,
                    eqRight = null,
                    earLeftSelected = true,
                    onSelectEar = {},
                    onPreset = { target, index ->
                        val curve = EqPanelPresets.curveFor("QCY H3S", index)
                        state.eq = if (curve != null) target.withCurve(index, curve) else target.withPreset(index)
                    },
                    onBand = { target, index, gain -> state.eq = target.withBandGain(index, gain) },
                    onMasterGain = { target, gain -> state.eq = target.copy(masterGainCentiDb = gain) },
                    onReset = { target ->
                        state.eq = target.copy(
                            masterGainCentiDb = 0,
                            bands = target.bands.map { it.copy(gainCentiDb = 0) },
                        )
                    },
                    classicEq = ClassicEqualizer.flat(),
                    available = true,
                    onClassicPreset = {},
                    onClassicBand = { _, _, _ -> },
                    onClassicReset = {},
                    onOpenAutoEq = { nav = nav.push(SettingsDestination.AUTOEQ) },
                    deviceName = "QCY H3S",
                    onPanelEq = { target ->
                        EqPanelPresets.layoutFor("QCY H3S")?.let {
                            state.eq = target.onPanelLayout(it)
                        }
                    },
                    oldEqSliders = appearance.oldEqSliders,
                    onOldEqSliders = { onAppearanceChange(appearance.copy(oldEqSliders = it)) },
                )

                SettingsDestination.AUTOEQ -> SettingsAutoEqPage(
                    deviceName = "QCY H3S",
                    profiles = QcyAutoEqProfiles.profiles,
                    status = null,
                    savedProfileName = null,
                    onApply = {},
                    onClearSaved = {},
                )

                SettingsDestination.TOUCH -> SettingsTouchPage(
                    settings = state.touch,
                    useButtonIds = false,
                    deviceName = "QCY H3S",
                    onAction = { gestureId, action ->
                        state.touch = state.touch.withAction(gestureId, action)
                    },
                    onOpenTouchCheck = { nav = nav.push(SettingsDestination.TOUCH_CHECK) },
                    onReload = {},
                    available = true,
                    touchEnabled = state.touchControls,
                    onTouchEnabled = { state.touchControls = it },
                )

                SettingsDestination.TOUCH_CHECK -> SettingsTouchCheckPage(
                    event = null,
                    pulse = 0,
                    onTestMode = {},
                )

                SettingsDestination.HEAD_ACTIONS -> SettingsHeadActionsPage(
                    enabled = state.headActionEnabled,
                    actions = state.headActions,
                    onEnabled = { state.headActionEnabled = it },
                    onAssign = { eventId, funCmd ->
                        state.headActions = state.headActions.copy(
                            actions = state.headActions.actions + (eventId to funCmd),
                        )
                    },
                )

                SettingsDestination.WEAR -> SettingsWearPage(
                    wear = state.wear,
                    onEnabled = { state.wear = state.wear?.copy(enabled = it) },
                    onMusicAction = { state.wear = state.wear?.copy(musicAction = it) },
                    onAncAction = { state.wear = state.wear?.copy(ancAction = it) },
                    onToneEnable = { state.wear = state.wear?.copy(toneEnable = it) },
                )

                SettingsDestination.IN_EAR -> SettingsInEarPage(
                    enabled = state.inEarEnabled,
                    sensitivity = state.inEarSensitivity,
                    onEnabled = { state.inEarEnabled = it },
                    onSensitivity = { state.inEarSensitivity = it },
                )

                SettingsDestination.GAME -> SettingsGamePage(
                    gameMode = state.gameMode,
                    gameConfig = state.gameConfig,
                    onGameMode = { state.gameMode = it },
                    onGameConfig = { enabled, tip ->
                        state.gameConfig = state.gameConfig?.copy(enabled = enabled, tipEnabled = tip)
                    },
                    deviceName = "QCY H3S",
                )

                SettingsDestination.SLEEP -> SettingsSleepPage(
                    sleepMode = state.sleepMode,
                    onSleepMode = { state.sleepMode = it },
                )

                SettingsDestination.QUALITY -> SettingsQualityPage(
                    ldac = state.ldac,
                    multipoint = state.multipoint,
                    windDetection = state.windDetection,
                    balance = state.balance,
                    promptVolume = state.promptVolume,
                    promptVolumeMax = 8,
                    promptLanguage = state.promptLanguage,
                    musicMode = state.musicMode,
                    spaceAudio = state.spaceAudio,
                    spaceAudioMode = state.spaceAudioMode,
                    focusMode = state.focusMode,
                    volumeLeft = state.volumeLeft,
                    volumeRight = state.volumeRight,
                    volumeMax = 15,
                    deviceName = "QCY H3S",
                    onLdac = { state.ldac = it },
                    onMultipoint = { state.multipoint = it },
                    onWind = { state.windDetection = it },
                    onBalance = { state.balance = it },
                    onPromptVolume = { state.promptVolume = it },
                    onPromptLanguage = { state.promptLanguage = it },
                    onMusicMode = { state.musicMode = it },
                    onSpaceAudio = { state.spaceAudio = it },
                    onSpaceAudioMode = { state.spaceAudioMode = it },
                    onFocusMode = { state.focusMode = it },
                    onVolume = { left, right ->
                        state.volumeLeft = left
                        state.volumeRight = right
                    },
                )

                SettingsDestination.PAIRED -> SettingsPairedPhonesPage(
                    phones = state.phones,
                    actionStatus = null,
                    onConnect = { mac ->
                        state.phones = state.phones.map { phone ->
                            if (phone.mac == mac) phone.copy(status = 2) else phone
                        }
                    },
                    onDisconnect = { mac ->
                        state.phones = state.phones.map { phone ->
                            if (phone.mac == mac) phone.copy(status = 1) else phone
                        }
                    },
                    onDelete = { mac -> state.phones = state.phones.filterNot { it.mac == mac } },
                    onDismissStatus = {},
                )

                SettingsDestination.POWER -> SettingsPowerPage(
                    autoPowerOffMinutes = state.autoPowerOff,
                    onAutoPowerOff = { state.autoPowerOff = it },
                    disconnectPowerOffMinutes = state.disconnectPowerOff,
                    onDisconnectPowerOff = { state.disconnectPowerOff = it },
                )

                SettingsDestination.LED -> SettingsLedPage(
                    ledSwitch = state.ledSwitch,
                    ledEffectIndex = state.ledEffect,
                    onLedSwitch = { state.ledSwitch = it },
                    onLedEffect = { state.ledEffect = it },
                    onFlashlight = {},
                )

                SettingsDestination.ALARMS -> SettingsAlarmsPage(
                    alarms = state.alarms,
                    onAdd = { hour, minute, cycle ->
                        val id = (state.alarms.maxOfOrNull { it.id } ?: 0) + 1
                        state.alarms = state.alarms + Alarm(id, true, hour, minute, cycle)
                    },
                    onEdit = { edited ->
                        state.alarms = state.alarms.map { if (it.id == edited.id) edited else it }
                    },
                    onToggle = { id, enabled ->
                        state.alarms = state.alarms.map {
                            if (it.id == id) it.copy(enabled = enabled) else it
                        }
                    },
                    onDelete = { id -> state.alarms = state.alarms.filterNot { it.id == id } },
                )

                SettingsDestination.AUTOMATION -> SettingsAutomationPage(
                    config = state.automation,
                    deviceName = "QCY H3S",
                    notificationsAllowed = true,
                    onRequestNotifications = {},
                    onOpenNotificationSettings = {},
                    onConfig = { state.automation = it },
                    onSaveProfile = {
                        state.automation = state.automation.copy(
                            profileSummary = "ANC · strength 2 · preset Pop",
                        )
                    },
                    onClearProfile = {
                        state.automation = state.automation.copy(profileSummary = null)
                    },
                )

                SettingsDestination.ADVANCED -> SettingsAdvancedPage(
                    envAdaptation = state.envAdaptation,
                    hearHealth = state.hearHealth,
                    playMode = state.playMode,
                    aiAnc = state.aiAnc,
                    aiPick = state.aiPick,
                    compactness = state.compactness,
                    onEnvAdaptation = { state.envAdaptation = it },
                    onPlayMode = { state.playMode = it },
                    onAiAncEnabled = { enabled ->
                        state.aiAnc = state.aiAnc?.copy(status = if (enabled) 1 else 0)
                    },
                    onOpenAiAnc = { nav = nav.push(SettingsDestination.AIANC) },
                    onAiPick = { enabled, index ->
                        state.aiPick = SingleValuePicker(enabled, index)
                    },
                    onCompactnessEnable = {},
                )

                SettingsDestination.AIANC -> SettingsAiAncPage(
                    state = state.aiAnc,
                    defaults = DemoAiAncStates,
                    configs = DemoAiAncStates,
                    onEnabled = { enabled ->
                        state.aiAnc = state.aiAnc?.copy(status = if (enabled) 1 else 0)
                    },
                    onApplyEntry = { state.aiAnc = it },
                    onReset = {},
                    onEnterPreview = {},
                    onPreview = { mode, subScene, noiseValue ->
                        state.aiAnc = state.aiAnc?.copy(
                            mode = mode,
                            subScene = subScene,
                            noiseValue = noiseValue,
                        )
                    },
                    onExitPreview = {},
                    onRefresh = {},
                )

                SettingsDestination.DEVICE_INFO -> SettingsDeviceInfoPage(
                    deviceName = "QCY H3S",
                    address = DEMO_ADDRESS,
                    firmwareLeft = DEMO_FIRMWARE.leftString,
                    firmwareRight = DEMO_FIRMWARE.rightString,
                    transport = "JieLi RCSP",
                )

                SettingsDestination.MORE -> SettingsMorePage(
                    pairName = state.pairName,
                    firmwareLeft = DEMO_FIRMWARE.leftString,
                    firmwareRight = DEMO_FIRMWARE.rightString,
                    onPairName = { state.pairName = it },
                    onResetDefault = {},
                    onClearPairing = {},
                    onFactoryReset = {},
                )

                SettingsDestination.ABOUT -> SettingsAboutPage(
                    uiLanguage = uiLanguage,
                    onUiLanguageChange = onUiLanguageChange,
                    onAppearance = { nav = nav.push(SettingsDestination.APPEARANCE) },
                )

                SettingsDestination.APPEARANCE -> SettingsAppearancePage(
                    settings = appearance,
                    onChange = onAppearanceChange,
                )

                SettingsDestination.FIRMWARE -> SettingsFirmwareProbePage(
                    run = ProbeRun(),
                    thorough = false,
                    diff = null,
                    savedReports = emptyList(),
                    onThoroughChange = {},
                    onStart = {},
                    onStop = {},
                    onCompare = { _, _ -> },
                    onRefreshReports = {},
                )

                SettingsDestination.USB_PROBE -> SettingsUsbProbePage()
            }
        }
    }
}

private const val DEMO_ADDRESS = "A4:C1:38:12:34:56"

private val DEMO_FIRMWARE = FirmwareVersion(left = Triple(1, 0, 3), right = Triple(1, 0, 3))

private val DemoAiAncStates = listOf(
    AiAncState(status = 1, noiseScene = 1, mode = 1, subScene = 0, noiseValue = 4),
    AiAncState(status = 0, noiseScene = 2, mode = 0, subScene = 0, noiseValue = 2),
)

/** Mutable sample state; every page writes here instead of to a headset. */
@Stable
private class DemoState {
    var noiseMode by mutableStateOf<NoiseMode?>(NoiseMode.ANC)
    var anc by mutableStateOf<AncSetting?>(AncSetting(NoiseMode.ANC, subScene = 1, level = 2))
    var monitor by mutableStateOf<Boolean?>(true)
    var eq by mutableStateOf(demoEq(2))
    var touch by mutableStateOf(demoTouch())
    var headActionEnabled by mutableStateOf<Boolean?>(true)
    var headActions by mutableStateOf(
        TouchSettings(
            mapOf(
                1 to TouchAction.PLAY_PAUSE.wireId,
                2 to TouchAction.NEXT.wireId,
                3 to TouchAction.PREVIOUS.wireId,
            ),
        ),
    )
    var wear by mutableStateOf<WearDetection?>(WearDetection(true, 1, 1, true))
    var inEarEnabled by mutableStateOf<Boolean?>(true)
    var inEarSensitivity by mutableStateOf<Int?>(1)
    var gameMode by mutableStateOf<Boolean?>(true)
    var gameConfig by mutableStateOf<GameConfig?>(GameConfig(true, true))
    var sleepMode by mutableStateOf<Boolean?>(true)
    var touchControls by mutableStateOf<Boolean?>(true)
    var ldac by mutableStateOf<Boolean?>(true)
    var multipoint by mutableStateOf<Boolean?>(true)
    var windDetection by mutableStateOf<Boolean?>(false)
    var balance by mutableStateOf<Int?>(50)
    var promptVolume by mutableStateOf<Int?>(4)
    var promptLanguage by mutableStateOf<PromptLanguage?>(PromptLanguage.ENGLISH)
    var musicMode by mutableStateOf<Int?>(1)
    var spaceAudio by mutableStateOf<Boolean?>(false)
    var spaceAudioMode by mutableStateOf<Int?>(0)
    var focusMode by mutableStateOf<Int?>(0)
    var volumeLeft by mutableStateOf<Int?>(8)
    var volumeRight by mutableStateOf<Int?>(8)
    var autoPowerOff by mutableStateOf<Int?>(30)
    var disconnectPowerOff by mutableStateOf<Int?>(10)
    var ledSwitch by mutableStateOf<Boolean?>(true)
    var ledEffect by mutableStateOf<Int?>(1)
    var phones by mutableStateOf(
        listOf(
            PairedPhone(status = 2, mac = "A4:C1:38:AA:BB:01", name = "Pixel 9"),
            PairedPhone(status = 1, mac = "A4:C1:38:AA:BB:02", name = "ThinkPad"),
        ),
    )
    var alarms by mutableStateOf(listOf(Alarm(id = 1, enabled = true, hour = 7, minute = 30)))
    var envAdaptation by mutableStateOf<Int?>(1)
    var hearHealth by mutableStateOf<HearHealth?>(HearHealth(4200))
    var playMode by mutableStateOf<Int?>(1)
    var aiAnc by mutableStateOf<AiAncState?>(DemoAiAncStates.first())
    var aiPick by mutableStateOf<SingleValuePicker?>(SingleValuePicker(enabled = true, index = 1))
    var compactness by mutableStateOf<Compactness?>(Compactness())
    var pairName by mutableStateOf<String?>("QCY H3S")
    var automation by mutableStateOf(DeviceAutomation(scheduleEnabled = true, lowBatteryAlerts = true))
}

/** The H3S "Pop" panel preset written into an editable curve. */
private fun demoEq(presetIndex: Int): EqSettings {
    val base = EqSettings(QcyCommandId.EQ_PARAMS, presetIndex, 0, emptyList())
    val curve = EqPanelPresets.curveFor("QCY H3S", presetIndex) ?: return base
    return base.withCurve(presetIndex, curve)
}

private fun demoTouch(): TouchSettings = TouchSettings(
    mapOf(
        TouchGesture.LEFT_SINGLE.wireId to TouchAction.PLAY_PAUSE.wireId,
        TouchGesture.RIGHT_SINGLE.wireId to TouchAction.PLAY_PAUSE.wireId,
        TouchGesture.LEFT_DOUBLE.wireId to TouchAction.PREVIOUS.wireId,
        TouchGesture.RIGHT_DOUBLE.wireId to TouchAction.NEXT.wireId,
        TouchGesture.LEFT_LONG.wireId to TouchAction.VOICE_ASSISTANT.wireId,
        TouchGesture.RIGHT_LONG.wireId to TouchAction.VOICE_ASSISTANT.wireId,
    ),
)
