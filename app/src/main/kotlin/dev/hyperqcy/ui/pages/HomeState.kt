package dev.hyperqcy.ui.pages

import dev.hyperqcy.automation.SituationSettings
import dev.hyperqcy.designsystem.Ambience
import dev.hyperqcy.designsystem.HeadsetShape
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
import dev.hyperqcy.protocol.HearHealth
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.PairedPhone
import dev.hyperqcy.protocol.TouchAction
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.protocol.WearDetection
import dev.hyperqcy.scenes.Scene
import dev.hyperqcy.ui.SettingsDestination

/**
 * Everything the home screen shows, as the headset reported it.
 *
 * A null value means the headset has not reported that feature, and the home screen leaves it out
 * instead of showing a control that may do nothing. The live app and the demo fill in the same
 * class, so what the demo shows is what a real headset with the same answers would show.
 */
internal data class HomeState(
    val deviceName: String,
    val address: String,
    val battery: BatteryStatus? = null,
    val firmware: String? = null,
    val transportLabel: String? = null,
    val noiseMode: NoiseMode? = null,
    val anc: AncSetting? = null,
    val equalizer: EqSettings? = null,
    val equalizerLeft: EqSettings? = null,
    val equalizerRight: EqSettings? = null,
    val classicEq: ClassicEqualizer? = null,
    val touch: TouchSettings? = null,
    val headActionsEnabled: Boolean? = null,
    val headActions: TouchSettings? = null,
    val wear: WearDetection? = null,
    val inEarEnabled: Boolean? = null,
    val inEarSensitivity: Int? = null,
    val gameMode: Boolean? = null,
    val gameConfig: GameConfig? = null,
    val sleepMode: Boolean? = null,
    val ldac: Boolean? = null,
    val multipoint: Boolean? = null,
    val windDetection: Boolean? = null,
    val spaceAudio: Boolean? = null,
    val pairedPhones: List<PairedPhone>? = null,
    val autoPowerOffMinutes: Int? = null,
    val ledSwitch: Boolean? = null,
    val ledEffectIndex: Int? = null,
    val alarms: List<Alarm>? = null,
    val envAdaptation: Int? = null,
    val hearHealth: HearHealth? = null,
    val playMode: Int? = null,
    val aiAnc: AiAncState? = null,
    val compactness: Compactness? = null,
    val automationSummary: String? = null,
    val scenes: List<Scene> = emptyList(),
    /** Read only to tell whether a scene is what is set now. */
    val touchControls: Boolean? = null,
    val situations: SituationSettings = SituationSettings(),
    /**
     * The transport is known to carry noise control and a graphic equaliser, so their pages stay
     * reachable before the first report arrives.
     */
    val assumesNoiseAndSound: Boolean = false,
    /** Same, for touch controls: the page has a button that asks the headset again. */
    val assumesTouch: Boolean = false,
)

/** What the home screen can ask for. */
internal class HomeActions(
    val onOpen: (SettingsDestination) -> Unit,
    val onNoiseMode: (NoiseMode) -> Unit,
    val onGameMode: (Boolean) -> Unit,
    val onGameConfig: (enabled: Boolean, tip: Boolean) -> Unit,
    val onSleepMode: (Boolean) -> Unit,
    val onLdac: (Boolean) -> Unit,
    val onMultipoint: (Boolean) -> Unit,
    val onWind: (Boolean) -> Unit,
    val onSpaceAudio: (Boolean) -> Unit,
    val onScene: (Scene) -> Unit,
    val onDisconnect: () -> Unit,
    val onForget: () -> Unit,
)

/** One version when both sides run the same one, otherwise left and right. */
internal val FirmwareVersion.label: String
    get() = listOfNotNull(leftString, rightString).distinct().joinToString(" · ")

/** The colour of the room: what the current listening mode does to the outside world. */
internal fun ambienceOf(mode: NoiseMode?): Ambience = when (mode) {
    NoiseMode.ANC -> Ambience.Quiet
    NoiseMode.TRANSPARENCY -> Ambience.Open
    NoiseMode.OFF, null -> Ambience.Neutral
}

/**
 * Which outline to draw. An aggregate battery comes only from headband models; before the battery
 * arrives the model name decides ("QCY H3", "H3S" and so on are the headband line).
 */
internal fun headsetShapeOf(deviceName: String?, battery: BatteryStatus?): HeadsetShape {
    if (battery != null) {
        if (battery.isAggregate) return HeadsetShape.Headphones
        if (battery.hasCase) return HeadsetShape.Earbuds
    }
    val headband = deviceName != null && HEADBAND_NAME.containsMatchIn(deviceName)
    return if (headband) HeadsetShape.Headphones else HeadsetShape.Earbuds
}

private val HEADBAND_NAME = Regex("""(^|[\s_-])H\d""", RegexOption.IGNORE_CASE)

internal fun sceneSummary(mode: NoiseMode?, anc: AncSetting?, deviceName: String?): String? {
    if (mode != NoiseMode.ANC || anc == null) return null
    val scene = AncScene.fromSubScene(deviceName, anc.subScene)
    val hasLevels = scene == null || AncScene.maxLevelFor(deviceName, scene) > 0
    return listOfNotNull(scene?.label, if (hasLevels) "Level ${anc.level}" else null)
        .joinToString(" · ")
        .ifBlank { null }
}

internal fun HomeState.activeEqualizer(): EqSettings? = equalizer ?: equalizerLeft ?: equalizerRight

internal fun HomeState.soundSummary(): String? {
    val active = activeEqualizer()
    if (active != null) {
        val preset = EqPreset.fromIndex(deviceName, active.index).name
        val ear = if (equalizerLeft != null && equalizerRight != null) "Per-ear" else null
        return listOfNotNull(preset, ear).joinToString(" · ").ifBlank { null }
    }
    return classicEq?.let { ClassicEqualizer.presetLabel(it.mode) }
}

internal fun touchSummary(settings: TouchSettings?): String? {
    val map = settings?.actions ?: return null
    if (map.isEmpty()) return null
    val configured = map.values.count { wire ->
        TouchAction.fromWire(wire)?.let { it != TouchAction.NONE } == true
    }
    return if (configured == 0) "No gestures mapped" else gestureCount(configured)
}

/** Null until the headset answers cmd 80 or 81; a reported off switch is still reported. */
internal fun headActionsSummary(enabled: Boolean?, actions: TouchSettings?): String? {
    if (enabled == null && actions == null) return null
    if (enabled == false) return "Off"
    val count = actions?.actions?.size ?: 0
    return if (count == 0) "On" else gestureCount(count)
}

private fun gestureCount(count: Int): String = if (count == 1) "1 gesture" else "$count gestures"

internal fun inEarSummary(enabled: Boolean?, sensitivity: Int?): String? {
    if (enabled == null && sensitivity == null) return null
    if (enabled == false) return "Off"
    return listOfNotNull(
        if (enabled == true) "On" else null,
        sensitivity?.let { "Sensitivity $it" },
    ).joinToString(" · ").ifBlank { null }
}

internal fun HomeState.qualitySummary(): String? = listOfNotNull(
    ldac?.let { if (it) "LDAC on" else "LDAC off" },
    multipoint?.let { if (it) "Multipoint" else "Single device" },
).joinToString(" · ").ifBlank { if (windDetection != null || spaceAudio != null) "Reported" else null }

internal fun powerSummary(autoOffMinutes: Int?): String? = when {
    autoOffMinutes == null -> null
    autoOffMinutes >= 0xFFFF || autoOffMinutes <= 0 -> "Never"
    autoOffMinutes % 60 == 0 -> if (autoOffMinutes == 60) "1 hour" else "${autoOffMinutes / 60} hours"
    else -> "$autoOffMinutes min"
}

internal fun ledSummary(ledSwitch: Boolean?, effectIndex: Int?): String? {
    if (ledSwitch == null && effectIndex == null) return null
    if (ledSwitch == false) return "Off"
    return listOfNotNull(
        if (ledSwitch == true) "On" else null,
        effectIndex?.let { "Effect ${it + 1}" },
    ).joinToString(" · ").ifBlank { null }
}

/** Null until the headset answers cmd 63; an empty list is a reported "no alarms". */
internal fun alarmsSummary(alarms: List<Alarm>?): String? = when (alarms?.size) {
    null -> null
    0 -> "No alarms"
    1 -> "1 alarm"
    else -> "${alarms.size} alarms"
}

/** Null until the headset answers cmd 77; an empty list is a reported "no phones". */
internal fun pairedPhonesSummary(phones: List<PairedPhone>?): String? {
    if (phones == null) return null
    if (phones.isEmpty()) return "No paired phones"
    val linked = phones.count { it.isConnected }
    val history = phones.size - linked
    return listOfNotNull(
        if (linked > 0) "$linked connected" else null,
        if (history > 0) "$history in history" else null,
    ).joinToString(" · ")
}

internal fun HomeState.advancedSummary(): String? {
    if (envAdaptation == null && hearHealth == null && playMode == null && aiAnc == null && compactness == null) {
        return null
    }
    return listOfNotNull(
        if (aiAnc != null) "AI ANC" else null,
        if (envAdaptation != null && envAdaptation != 0) "Env adaptation" else null,
        if (compactness != null) "Eartip fit" else null,
        if (playMode != null) "Play mode" else null,
        if (hearHealth != null) "Hearing health" else null,
    ).take(2).joinToString(" · ").ifBlank { "Reported" }
}
