package dev.hyperqcy.ui.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.BatteryCell
import dev.hyperqcy.designsystem.Card
import dev.hyperqcy.designsystem.ChoiceChips
import dev.hyperqcy.designsystem.DeviceHero
import dev.hyperqcy.designsystem.HqCardInset
import dev.hyperqcy.designsystem.HqIcon
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.ModeOption
import dev.hyperqcy.designsystem.ModeSelector
import dev.hyperqcy.designsystem.QuickTile
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.ambienceTint
import dev.hyperqcy.eq.isSpatialSound
import dev.hyperqcy.protocol.BatteryStatus
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.scenes.Scene
import dev.hyperqcy.ui.SettingsDestination
import dev.hyperqcy.ui.SettingsGroup

/**
 * The connected headset at a glance, most used first: battery, listening mode, the on/off
 * switches people reach for, the sound, and then a row for every remaining page.
 *
 * Everything is gated on its value in [state]: see [HomeState].
 */
internal fun LazyListScope.deviceHomeContent(state: HomeState, actions: HomeActions) {
    item(key = "home-hero") {
        DeviceHero(
            shape = headsetShapeOf(state.deviceName, state.battery),
            ambience = ambienceOf(state.noiseMode),
            cells = batteryCells(state.battery),
            modifier = Modifier.padding(bottom = 22.dp),
        )
    }

    if (state.noiseMode != null || state.anc != null || state.assumesNoiseAndSound) {
        item(key = "home-noise") { NoiseCard(state, actions) }
    }

    item(key = "home-tiles") { QuickTiles(state, actions) }

    if (state.scenes.isNotEmpty()) {
        SettingsGroup(key = "home-scenes", title = "Scenes") { SceneChips(state, actions) }
    }

    if (state.soundSummary() != null || state.assumesNoiseAndSound) {
        item(key = "home-sound") { SoundCard(state, actions) }
    }

    val controls = listOfNotNull(
        (touchSummary(state.touch) ?: if (state.assumesTouch) "Not reported" else null)
            ?.let { HomeRow(SettingsDestination.TOUCH, HqIcons.Touch, it) },
        headActionsSummary(state.headActionsEnabled, state.headActions)
            ?.let { HomeRow(SettingsDestination.HEAD_ACTIONS, HqIcons.Nod, it) },
        state.wear?.let { HomeRow(SettingsDestination.WEAR, HqIcons.Wear, if (it.enabled) "On" else "Off") },
        inEarSummary(state.inEarEnabled, state.inEarSensitivity)
            ?.let { HomeRow(SettingsDestination.IN_EAR, HqIcons.Headset, it) },
    )
    homeGroup("controls", "Controls", controls, actions.onOpen)

    val headset = listOfNotNull(
        state.qualitySummary()?.let { HomeRow(SettingsDestination.QUALITY, HqIcons.Quality, it) },
        (state.gameConfig?.enabled ?: state.gameMode)
            ?.let { HomeRow(SettingsDestination.GAME, HqIcons.Game, if (it) "On" else "Off") },
        state.sleepMode?.let { HomeRow(SettingsDestination.SLEEP, HqIcons.Moon, if (it) "On" else "Off") },
        pairedPhonesSummary(state.pairedPhones)
            ?.let { HomeRow(SettingsDestination.PAIRED, HqIcons.Devices, it) },
        powerSummary(state.autoPowerOffMinutes)
            ?.let { HomeRow(SettingsDestination.POWER, HqIcons.Power, it) },
        ledSummary(state.ledSwitch, state.ledEffectIndex)
            ?.let { HomeRow(SettingsDestination.LED, HqIcons.Light, it) },
        alarmsSummary(state.alarms)?.let { HomeRow(SettingsDestination.ALARMS, HqIcons.Alarm, it) },
        state.advancedSummary()?.let { HomeRow(SettingsDestination.ADVANCED, HqIcons.Spark, it) },
    )
    homeGroup("headset", "Headset", headset, actions.onOpen)

    SettingsGroup(key = "home-app", title = "This app") {
        ArrowPreference(
            title = "Automation & alerts",
            summary = state.automationSummary ?: "Sleep timer, noise schedule, alerts, profile",
            icon = HqIcons.Phone,
            onClick = { actions.onOpen(SettingsDestination.AUTOMATION) },
        )
        ArrowPreference(
            title = SettingsDestination.SCENES.title,
            summary = "Several settings at one tap",
            icon = HqIcons.Spark,
            onClick = { actions.onOpen(SettingsDestination.SCENES) },
        )
        ArrowPreference(
            title = SettingsDestination.SITUATIONS.title,
            summary = "Noise modes that follow calls and steps",
            value = state.situations.summary(),
            icon = HqIcons.Place,
            onClick = { actions.onOpen(SettingsDestination.SITUATIONS) },
        )
        ArrowPreference(
            title = "App profiles",
            summary = "Headset settings that follow the open app",
            icon = HqIcons.Apps,
            onClick = { actions.onOpen(SettingsDestination.APP_PROFILES) },
        )
        ArrowPreference(
            title = "On this phone",
            summary = "Connection, quick tile, widget, last place",
            icon = HqIcons.Widget,
            onClick = { actions.onOpen(SettingsDestination.PHONE) },
        )
        ArrowPreference(
            title = "Battery history",
            summary = "Time left and how a charge holds up",
            icon = HqIcons.Battery,
            onClick = { actions.onOpen(SettingsDestination.BATTERY) },
        )
        ArrowPreference(
            title = "Appearance",
            icon = HqIcons.Palette,
            onClick = { actions.onOpen(SettingsDestination.APPEARANCE) },
        )
        ArrowPreference(
            title = "About",
            icon = HqIcons.Info,
            onClick = { actions.onOpen(SettingsDestination.ABOUT) },
        )
    }

    SettingsGroup(key = "home-device", title = "Device") {
        ArrowPreference(
            title = "Device info",
            summary = listOfNotNull(state.firmware, state.transportLabel).joinToString(" · ")
                .ifBlank { "Address and firmware" },
            icon = HqIcons.Chip,
            onClick = { actions.onOpen(SettingsDestination.DEVICE_INFO) },
        )
        ArrowPreference(
            title = "More settings",
            summary = "Name, clock, reset",
            icon = HqIcons.Tune,
            onClick = { actions.onOpen(SettingsDestination.MORE) },
        )
        ArrowPreference(
            title = "Firmware probe",
            summary = "Ask the headset which commands it answers",
            icon = HqIcons.Lab,
            onClick = { actions.onOpen(SettingsDestination.FIRMWARE) },
        )
        ArrowPreference(
            title = "USB probe",
            summary = "Inspect USB interfaces of a cabled headset",
            icon = HqIcons.Usb,
            onClick = { actions.onOpen(SettingsDestination.USB_PROBE) },
        )
    }

    item(key = "home-footer") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ActionButton(text = "Disconnect", onClick = actions.onDisconnect, modifier = Modifier.weight(1f))
            ActionButton(
                text = "Forget device",
                onClick = actions.onForget,
                modifier = Modifier.weight(1f),
                style = ActionStyle.Danger,
            )
        }
    }
}

private class HomeRow(val destination: SettingsDestination, val icon: ImageVector, val value: String)

private fun LazyListScope.homeGroup(
    key: String,
    title: String,
    rows: List<HomeRow>,
    onOpen: (SettingsDestination) -> Unit,
) {
    if (rows.isEmpty()) return
    SettingsGroup(key = "home-$key", title = title) {
        for (row in rows) {
            ArrowPreference(
                title = row.destination.title,
                value = row.value,
                icon = row.icon,
                onClick = { onOpen(row.destination) },
            )
        }
    }
}

/** The listening modes in the order the headset cycles through them. */
internal val NoiseModeOptions = listOf(
    NoiseMode.ANC to ModeOption("ANC", HqIcons.NoiseCancel),
    NoiseMode.OFF to ModeOption("Off", HqIcons.Off),
    NoiseMode.TRANSPARENCY to ModeOption("Transparency", HqIcons.Transparency),
)

@Composable
internal fun NoiseModeSelector(mode: NoiseMode?, onMode: (NoiseMode) -> Unit, modifier: Modifier = Modifier) {
    ModeSelector(
        options = NoiseModeOptions.map { it.second },
        selectedIndex = NoiseModeOptions.indexOfFirst { it.first == mode },
        onSelect = { onMode(NoiseModeOptions[it].first) },
        modifier = modifier,
        tint = ambienceTint(ambienceOf(mode)),
    )
}

@Composable
private fun NoiseCard(state: HomeState, actions: HomeActions) {
    Card(
        insideMargin = PaddingValues(top = 12.dp, bottom = 6.dp),
        modifier = Modifier.padding(bottom = 12.dp),
    ) {
        NoiseModeSelector(
            mode = state.noiseMode,
            onMode = actions.onNoiseMode,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Spacer(Modifier.height(4.dp))
        ArrowPreference(
            title = SettingsDestination.NOISE.title,
            value = sceneSummary(state.noiseMode, state.anc, state.deviceName),
            onClick = { actions.onOpen(SettingsDestination.NOISE) },
        )
    }
}

@Composable
private fun SoundCard(state: HomeState, actions: HomeActions) {
    val drawn = remember(state.deviceName, state.activeEqualizer(), state.classicEq) {
        state.activeEqualizer()?.let { drawnCurve(state.deviceName, it) }
            ?: state.classicEq?.let { drawnCurve(state.deviceName, it) }
    }
    val colors = ZeroTheme.colors
    Card(
        insideMargin = PaddingValues(0.dp),
        modifier = Modifier.padding(bottom = 12.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { actions.onOpen(SettingsDestination.SOUND) }
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(text = SettingsDestination.SOUND.title, color = colors.contentMuted, fontSize = 13.sp)
                    Text(
                        text = state.soundSummary() ?: "Equaliser",
                        color = colors.content,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                HqIcon(HqIcons.Chevron, tint = colors.contentMuted, size = 18.dp)
            }
            if (drawn != null) {
                Spacer(Modifier.height(10.dp))
                EqCurveChart(curve = drawn.curve, rangeDb = drawn.rangeDb, height = 72.dp, axis = false)
            }
        }
    }
}

/** One switch on the home grid. [conflict] explains what else turning it on (or off) will do. */
private class Tile(
    val title: String,
    val icon: ImageVector,
    val checked: Boolean,
    val conflict: SwitchConflict? = null,
    val onToggle: (Boolean) -> Unit,
)

@Composable
private fun QuickTiles(state: HomeState, actions: HomeActions) {
    val tiles = listOfNotNull(
        state.gameConfig?.let { config ->
            Tile("Game mode", HqIcons.Game, config.enabled, gameModeConflict(state.deviceName)) {
                actions.onGameConfig(it, config.tipEnabled)
            }
        } ?: state.gameMode?.let { Tile("Game mode", HqIcons.Game, it, onToggle = actions.onGameMode) },
        state.sleepMode?.let { Tile("Sleep mode", HqIcons.Moon, it, onToggle = actions.onSleepMode) },
        state.ldac?.let { Tile("LDAC", HqIcons.Quality, it, ldacConflict(state.multipoint), actions.onLdac) },
        state.multipoint?.let {
            Tile("Multipoint", HqIcons.Devices, it, MultipointConflict, actions.onMultipoint)
        },
        state.spaceAudio?.let {
            Tile("Space audio", HqIcons.Spatial, it, SpaceAudioConflict, actions.onSpaceAudio)
        },
        state.windDetection?.let { Tile("Wind reduction", HqIcons.Wind, it, onToggle = actions.onWind) },
    )
    if (tiles.isEmpty()) return

    var pending by remember { mutableStateOf<Pair<Tile, Boolean>?>(null) }
    Column(
        modifier = Modifier.padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (pair in tiles.chunked(2)) {
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (tile in pair) {
                    QuickTile(
                        title = tile.title,
                        state = if (tile.checked) "On" else "Off",
                        icon = tile.icon,
                        checked = tile.checked,
                        onToggle = { on ->
                            if (tile.conflict?.appliesTo(on) == true) pending = tile to on else tile.onToggle(on)
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
    val asked = pending
    ConflictDialog(
        show = asked != null,
        title = asked?.first?.title.orEmpty(),
        conflict = asked?.first?.conflict,
        onConfirm = {
            pending = null
            asked?.let { (tile, on) -> tile.onToggle(on) }
        },
        onDismiss = { pending = null },
    )
}

/** Empty until the headset reports its battery. */
private fun batteryCells(battery: BatteryStatus?): List<BatteryCell> = when {
    battery == null -> emptyList()
    battery.isAggregate -> listOf(BatteryCell("Battery", battery.leftPercent, battery.leftCharging))
    else -> buildList {
        add(BatteryCell("Left", battery.leftPercent, battery.leftCharging))
        add(BatteryCell("Right", battery.rightPercent, battery.rightCharging))
        // Devices without a charging case (or whose case does not report) send 0, which is not a
        // real level; leaving the cell out beats showing a permanent 0 %.
        if (battery.hasCase) add(BatteryCell("Case", battery.casePercent, battery.caseCharging))
    }
}

/** The scenes in one row of chips; the one that is set now is marked. */
@Composable
private fun SceneChips(state: HomeState, actions: HomeActions) {
    val game = state.gameConfig?.enabled ?: state.gameMode
    var pending by remember { mutableStateOf<Scene?>(null) }
    fun conflictOf(scene: Scene) =
        sceneConflict(scene, state.deviceName, game, state.equalizer.isSpatialSound(state.deviceName))
    ChoiceChips(
        options = state.scenes.map { it.name },
        selectedIndex = state.scenes.indexOfFirst { it.matches(state.noiseMode, game, state.touchControls) },
        onSelect = {
            val scene = state.scenes[it]
            if (conflictOf(scene) == null) actions.onScene(scene) else pending = scene
        },
        modifier = Modifier.padding(horizontal = HqCardInset, vertical = 14.dp),
    )
    ConflictDialog(
        show = pending != null,
        title = pending?.name.orEmpty(),
        conflict = pending?.let(::conflictOf),
        onConfirm = {
            pending?.let(actions.onScene)
            pending = null
        },
        onDismiss = { pending = null },
    )
}
