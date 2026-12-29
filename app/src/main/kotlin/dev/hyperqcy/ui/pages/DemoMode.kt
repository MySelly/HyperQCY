package dev.hyperqcy.ui.pages

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.zeroui.kit.motion.LocalReducedMotion
import dev.hyperqcy.apps.AppProfile
import dev.hyperqcy.apps.LaunchableApp
import dev.hyperqcy.autoEqLimitDbFor
import dev.hyperqcy.automation.DeviceAutomation
import dev.hyperqcy.automation.SituationSettings
import dev.hyperqcy.automation.automationSummary
import dev.hyperqcy.battery.BatteryInsight
import dev.hyperqcy.battery.BatterySample
import dev.hyperqcy.battery.MonthlyRuntime
import dev.hyperqcy.designsystem.AppearanceSettings
import dev.hyperqcy.designsystem.i18n.UiLanguage
import dev.hyperqcy.diagnostics.ProbeRun
import dev.hyperqcy.diagnostics.ProbeScope
import dev.hyperqcy.eq.NamedCurve
import dev.hyperqcy.eq.SoundSettings
import dev.hyperqcy.eq.isSpatialSound
import dev.hyperqcy.hearing.HearingState
import dev.hyperqcy.protocol.AiAncState
import dev.hyperqcy.protocol.Alarm
import dev.hyperqcy.protocol.AncScene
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
import dev.hyperqcy.protocol.SharedEq
import dev.hyperqcy.protocol.SingleValuePicker
import dev.hyperqcy.protocol.TouchAction
import dev.hyperqcy.protocol.TouchGesture
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.protocol.WearDetection
import dev.hyperqcy.protocol.autoeq.QcyAutoEqProfiles
import dev.hyperqcy.protocol.onPanelLayout
import dev.hyperqcy.protocol.withBand
import dev.hyperqcy.protocol.withCurve
import dev.hyperqcy.protocol.withNewBand
import dev.hyperqcy.protocol.withoutBand
import dev.hyperqcy.scenes.Scene
import dev.hyperqcy.scenes.SceneStore
import dev.hyperqcy.designsystem.TabFrame
import dev.hyperqcy.ui.AppTabs
import dev.hyperqcy.ui.TabDestinations
import dev.hyperqcy.ui.isTab
import dev.hyperqcy.ui.pageTransition
import dev.hyperqcy.ui.SettingsDestination
import dev.hyperqcy.ui.SettingsNav
import dev.hyperqcy.ui.SettingsPageScaffold
import dev.hyperqcy.ui.rememberPageScrolls
import dev.hyperqcy.ui.wash
import java.time.YearMonth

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
    start: SettingsDestination = SettingsDestination.DEVICE,
) {
    val state = remember { DemoState() }
    val pageScrolls = rememberPageScrolls()
    var nav by remember { mutableStateOf(SettingsNav().resetTo(start)) }
    val current = nav.current ?: SettingsDestination.DEVICE

    val reducedMotion = LocalReducedMotion.current

    BackHandler {
        if (nav.previous == null) onExit() else nav = nav.pop()
    }

    TabFrame(
        tabs = AppTabs,
        selectedIndex = TabDestinations.indexOf(current),
        onSelect = { nav = nav.push(TabDestinations[it]) },
    ) {
        AnimatedContent(
            targetState = current,
            transitionSpec = { pageTransition(reducedMotion, appearance.pageTransition) },
            label = "demo-page",
        ) { destination ->
            // Read from the page being drawn, not from the current one: while a page slides out it must
            // keep its own title.
            val pageIsRoot = destination == SettingsDestination.DEVICE
            val home = state.home()
            val homeActions = HomeActions(
                onOpen = { nav = nav.push(it) },
                onNoiseMode = state::selectNoiseMode,
                onAncScene = state::selectScene,
                onAncLevel = { state.anc = state.anc?.copy(level = it) },
                onMonitor = { state.monitor = it },
                onGameMode = { state.gameMode = it },
                onGameConfig = state::setGame,
                onSleepMode = { state.sleepMode = it },
                onLdac = { state.ldac = it },
                onMultipoint = { state.multipoint = it },
                onWind = { state.windDetection = it },
                onSpaceAudio = { state.spaceAudio = it },
                onScene = state::applyScene,
                onDisconnect = onExit,
                onForget = onExit,
            )
            SettingsPageScaffold(
                title = if (pageIsRoot) DEMO_NAME else destination.title,
                onBack = when {
                    pageIsRoot -> onExit
                    destination.isTab -> null
                    else -> ({ nav = nav.pop() })
                },
                subtitle = if (pageIsRoot) "Demo · sample data" else "",
                wash = destination.wash(state.noiseMode),
                aboveTabBar = destination.isTab,
                scroll = pageScrolls.getValue(destination),
            ) {
                when (destination) {
                    SettingsDestination.DEVICE -> deviceHomeContent(home, homeActions)
                    SettingsDestination.CONTROLS -> controlsContent(home, homeActions)
                    SettingsDestination.SETTINGS -> settingsContent(home, homeActions)

                    SettingsDestination.SOUND -> SettingsSoundPage(
                        eq = state.eq,
                        eqLeft = null,
                        eqRight = null,
                        earLeftSelected = true,
                        onSelectEar = {},
                        onPreset = { target, index ->
                            val curve = EqPanelPresets.curveFor(DEMO_NAME, index)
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
                        onImportEq = { shared ->
                            state.eq = state.eq.copy(
                                masterGainCentiDb = shared.masterGainCentiDb,
                                bands = shared.parametricBands(),
                            )
                        },
                        curves = state.curves,
                        onSaveCurve = { name, shared ->
                            state.curves = state.curves.filterNot { it.name == name } + NamedCurve(name, shared)
                        },
                        onDeleteCurve = { name ->
                            state.curves = state.curves.filterNot { it.name == name }
                        },
                        onOpenAutoEq = { nav = nav.push(SettingsDestination.AUTOEQ) },
                        deviceName = DEMO_NAME,
                        onPanelEq = { target ->
                            EqPanelPresets.layoutFor(DEMO_NAME)?.let {
                                state.eq = target.onPanelLayout(it)
                            }
                        },
                        oldEqSliders = appearance.oldEqSliders,
                        onOldEqSliders = { onAppearanceChange(appearance.copy(oldEqSliders = it)) },
                        settings = state.sound,
                        onTone = { state.sound = state.sound.copy(tone = it) },
                        onQuietListening = { state.sound = state.sound.copy(quietListening = it) },
                        quality = home.qualitySummary(),
                        onOpen = { nav = nav.push(it) },
                    )

                    SettingsDestination.AUTOEQ -> SettingsAutoEqPage(
                        deviceName = DEMO_NAME,
                        profiles = QcyAutoEqProfiles.profiles,
                        status = null,
                        savedProfileName = null,
                        onApply = {},
                        onClearSaved = {},
                    )

                    SettingsDestination.TOUCH -> SettingsTouchPage(
                        settings = state.touch,
                        useButtonIds = false,
                        deviceName = DEMO_NAME,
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
                        onGameConfig = state::setGame,
                        deviceName = DEMO_NAME,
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
                        deviceName = DEMO_NAME,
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
                        deviceName = DEMO_NAME,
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

                    SettingsDestination.BATTERY -> SettingsBatteryPage(
                        samples = state.batterySamples,
                        insight = DemoBatteryInsight,
                        nowMinute = state.nowMinute,
                        onClear = { state.batterySamples = emptyList() },
                    )

                    SettingsDestination.PHONE -> SettingsPhonePage(
                        state = state.phone,
                        actions = PhoneActions(
                            onKeepConnected = { state.phone = state.phone.copy(keepConnected = it) },
                            onLinked = { state.phone = state.phone.copy(linked = it) },
                            onRememberPlace = { state.phone = state.phone.copy(rememberPlace = it) },
                            onPlaceInBackground = { state.phone = state.phone.copy(placeInBackground = true) },
                        ),
                    )

                    SettingsDestination.APP_PROFILES -> SettingsAppProfilesPage(
                        profiles = state.appProfiles,
                        active = null,
                        usageAccess = true,
                        onRequestUsageAccess = {},
                        onAdd = { nav = nav.push(SettingsDestination.APP_PICKER) },
                        onOpen = {
                            state.editedApp = it.packageName
                            nav = nav.push(SettingsDestination.APP_PROFILE)
                        },
                    )

                    SettingsDestination.APP_PICKER -> SettingsAppPickerPage(
                        apps = DemoApps.filter { app ->
                            state.appProfiles.none { it.packageName == app.packageName }
                        },
                        query = state.appQuery,
                        onQuery = { state.appQuery = it },
                        onPick = { app ->
                            state.appProfiles += AppProfile(app.packageName, app.label)
                            state.editedApp = app.packageName
                            nav = nav.pop().push(SettingsDestination.APP_PROFILE)
                        },
                    )

                    SettingsDestination.APP_PROFILE -> {
                        val profile = state.appProfiles.firstOrNull { it.packageName == state.editedApp }
                        if (profile != null) {
                            SettingsAppProfilePage(
                                profile = profile,
                                curves = state.curves.map { it.name },
                                onChange = { changed ->
                                    state.appProfiles = state.appProfiles.map {
                                        if (it.packageName == changed.packageName) changed else it
                                    }
                                },
                                onDelete = {
                                    nav = nav.pop()
                                    state.appProfiles -= profile
                                },
                            )
                        }
                    }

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
                        deviceName = DEMO_NAME,
                        address = DEMO_ADDRESS,
                        firmwareLeft = DEMO_FIRMWARE.leftString,
                        firmwareRight = DEMO_FIRMWARE.rightString,
                        transport = "JieLi RCSP",
                    )

                    SettingsDestination.EQ_BANDS -> SettingsEqBandsPage(
                        eq = state.eq,
                        earLeftSelected = null,
                        onSelectEar = {},
                        limitDb = autoEqLimitDbFor(DEMO_NAME),
                        deviceName = DEMO_NAME,
                        onBand = { target, index, band -> state.eq = target.withBand(index, band, autoEqLimitDbFor(DEMO_NAME) * 100) },
                        onAdd = { state.eq = it.withNewBand() },
                        onRemove = { target, index -> state.eq = target.withoutBand(index) },
                        onMasterGain = { target, gain -> state.eq = target.copy(masterGainCentiDb = gain) },
                    )

                    SettingsDestination.EQ_COMPARE -> SettingsEqComparePage(
                        curves = state.curves,
                        spatialSound = state.eq.isSpatialSound(DEMO_NAME),
                        onPlay = { _, _, _, _ -> },
                        onStop = {},
                        onKeep = { nav = nav.pop() },
                    )

                    SettingsDestination.HEARING -> SettingsHearingPage(
                        state = state.hearing,
                        curves = state.curves,
                        onStart = { state.hearing = HearingState(running = true) },
                        onHeard = {
                            val test = state.hearing.test.heard()
                            state.hearing = HearingState(
                                running = !test.finished,
                                test = test,
                                result = if (test.finished) test.toCurve(DEMO_NAME) else null,
                            )
                        },
                        onStop = { state.hearing = HearingState() },
                        onSave = { name, curve ->
                            state.curves = state.curves.filterNot { it.name == name } + NamedCurve(name, curve)
                        },
                        onApply = { nav = nav.pop() },
                    )

                    SettingsDestination.EQ_MODES -> SettingsEqModesPage(
                        settings = state.sound,
                        curves = state.curves.map { it.name },
                        onCurve = { mode, name ->
                            val others = state.sound.modeCurves - mode
                            state.sound = state.sound.copy(
                                modeCurves = if (name == null) others else others + (mode to name),
                            )
                        },
                    )

                    SettingsDestination.SCENES -> SettingsScenesPage(
                        scenes = state.scenes,
                        onOpen = {
                            state.editedScene = it.name
                            nav = nav.push(SettingsDestination.SCENE)
                        },
                        onAdd = { name ->
                            state.scenes += Scene(name)
                            state.editedScene = name
                            nav = nav.push(SettingsDestination.SCENE)
                        },
                    )

                    SettingsDestination.SCENE -> {
                        val scene = state.scenes.firstOrNull { it.name == state.editedScene }
                        if (scene != null) {
                            SettingsScenePage(
                                scene = scene,
                                names = state.scenes.map { it.name },
                                curves = state.curves.map { it.name },
                                ancScenes = AncScene.scenesFor(DEMO_NAME),
                                onChange = { changed ->
                                    state.scenes = state.scenes.map { if (it == scene) changed else it }
                                    state.editedScene = changed.name
                                },
                                onDelete = {
                                    nav = nav.pop()
                                    state.scenes -= scene
                                },
                            )
                        }
                    }

                    SettingsDestination.SITUATIONS -> SettingsSituationsPage(
                        settings = state.situations,
                        hasStepSensor = true,
                        onChange = { state.situations = it },
                        onFollowMotion = { state.situations = state.situations.copy(followMotion = it) },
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
                        scope = ProbeScope.KNOWN,
                        diff = null,
                        savedReports = emptyList(),
                        onScope = {},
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
}

private const val DEMO_NAME = "QCY H3S"

private const val DEMO_ADDRESS = "A4:C1:38:12:34:56"

private val DEMO_FIRMWARE = FirmwareVersion(left = Triple(1, 0, 3))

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
    var gameMode by mutableStateOf<Boolean?>(false)
    var gameConfig by mutableStateOf<GameConfig?>(GameConfig(false, true))
    var sleepMode by mutableStateOf<Boolean?>(false)
    var touchControls by mutableStateOf<Boolean?>(true)
    var ldac by mutableStateOf<Boolean?>(true)
    var multipoint by mutableStateOf<Boolean?>(false)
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
    var pairName by mutableStateOf<String?>(DEMO_NAME)
    var automation by mutableStateOf(DeviceAutomation(scheduleEnabled = true, lowBatteryAlerts = true))

    var curves by mutableStateOf(
        listOf(NamedCurve("Evening", SharedEq.fromEqSettings(demoEq(presetIndex = 2)))),
    )
    var phone by mutableStateOf(PhoneState(linked = true))
    var appProfiles by mutableStateOf(
        listOf(AppProfile("demo.music", "Music", noiseMode = NoiseMode.ANC, curve = "Evening")),
    )
    var editedApp by mutableStateOf<String?>(null)
    var appQuery by mutableStateOf("")
    var sound by mutableStateOf(SoundSettings())
    var scenes by mutableStateOf(SceneStore.examples())
    var editedScene by mutableStateOf<String?>(null)
    var situations by mutableStateOf(SituationSettings())
    var hearing by mutableStateOf(HearingState())
    val nowMinute = System.currentTimeMillis() / 60_000
    var batterySamples by mutableStateOf(demoBatteryDay(nowMinute))

    fun selectNoiseMode(mode: NoiseMode) {
        noiseMode = mode
        anc = anc?.copy(mode = mode)
    }

    /** The scene code differs by model, so it is looked up the same way a real write does. */
    fun selectScene(scene: AncScene) {
        val maxLevel = AncScene.maxLevelFor(DEMO_NAME, scene)
        noiseMode = NoiseMode.ANC
        anc = AncSetting(
            mode = NoiseMode.ANC,
            subScene = AncScene.subSceneFor(DEMO_NAME, scene),
            level = scene.noiseValue.coerceIn(0, maxLevel),
        )
    }

    fun applyScene(scene: Scene) {
        scene.noiseMode?.let(::selectNoiseMode)
        scene.ancScene?.let(::selectScene)
        scene.touchControls?.let { touchControls = it }
        scene.gameMode?.let {
            gameMode = it
            gameConfig = gameConfig?.copy(enabled = it)
        }
    }

    fun setGame(enabled: Boolean, tip: Boolean) {
        gameConfig = gameConfig?.copy(enabled = enabled, tipEnabled = tip)
    }

    /** What a headset with these answers would put on the home screen. */
    fun home(): HomeState = HomeState(
        deviceName = DEMO_NAME,
        address = DEMO_ADDRESS,
        battery = BatteryStatus.aggregate(78),
        firmware = DEMO_FIRMWARE.label,
        transportLabel = "JieLi RCSP",
        noiseMode = noiseMode,
        anc = anc,
        monitor = monitor,
        equalizer = eq,
        touch = touch,
        headActionsEnabled = headActionEnabled,
        headActions = headActions,
        wear = wear,
        inEarEnabled = inEarEnabled,
        inEarSensitivity = inEarSensitivity,
        gameMode = gameMode,
        gameConfig = gameConfig,
        sleepMode = sleepMode,
        ldac = ldac,
        multipoint = multipoint,
        windDetection = windDetection,
        spaceAudio = spaceAudio,
        pairedPhones = phones,
        autoPowerOffMinutes = autoPowerOff,
        ledSwitch = ledSwitch,
        ledEffectIndex = ledEffect,
        alarms = alarms,
        envAdaptation = envAdaptation,
        hearHealth = hearHealth,
        playMode = playMode,
        aiAnc = aiAnc,
        compactness = compactness,
        automationSummary = automationSummary(automation),
        scenes = scenes,
        touchControls = touchControls,
        situations = situations,
        assumesNoiseAndSound = true,
        assumesTouch = true,
    )
}

private val DemoApps = listOf("Browser", "Calls", "Game", "Music", "Podcasts", "Video").map {
    LaunchableApp("demo.${it.lowercase()}", it)
}

private val DemoBatteryInsight = YearMonth.now().let { month ->
    BatteryInsight(
        remainingMinutes = 1_490,
        fullChargeMinutes = 1_910,
        months = listOf(
            MonthlyRuntime(month.minusMonths(3), 2_080),
            MonthlyRuntime(month.minusMonths(2), 2_050),
            MonthlyRuntime(month.minusMonths(1), 1_960),
            MonthlyRuntime(month, 1_910),
        ),
    )
}

/** Two listening sessions of the last day, with the headset away in between. */
private fun demoBatteryDay(now: Long): List<BatterySample> {
    fun session(from: Long, minutes: Long, level: Int, drain: Int) = (0..minutes step 15).map { minute ->
        BatterySample(
            minute = from + minute,
            left = level - (drain * minute / minutes).toInt(),
            right = level - (drain * minute / minutes).toInt(),
            case = 0,
            leftCharging = false,
            rightCharging = false,
            connected = minute < minutes || from + minute == now,
        )
    }
    return session(now - 1_260, minutes = 240, level = 100, drain = 12) +
        session(now - 195, minutes = 195, level = 88, drain = 10)
}

/** The H3S "Pop" panel preset written into an editable curve. */
private fun demoEq(presetIndex: Int): EqSettings {
    val base = EqSettings(QcyCommandId.EQ_PARAMS, presetIndex, 0, emptyList())
    val curve = EqPanelPresets.curveFor(DEMO_NAME, presetIndex) ?: return base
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
