package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.ChoiceChips
import dev.hyperqcy.designsystem.HqCardInset
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.SwitchPreference
import dev.hyperqcy.protocol.PromptLanguage
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

private val MUSIC_MODE_LABELS = listOf("Standard", "Bass boost", "Treble boost")

/**
 * Music-mode values the H3S panel lists (cmd 46): 1 Music, 3 Game, 4 Film.
 *
 * The older A001 values 0/1/2 mean Standard/Bass/Treble; replaying them here made the H3S
 * announce "music mode" for a Bass-boost tap and then read back as Treble boost.
 */
private val H3S_MUSIC_MODES = listOf(1 to "Music", 3 to "Game", 4 to "Film")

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
internal fun deviceModeValues(current: Int): List<Int> =
    ((0 until DEVICE_MODE_VALUES) + current.coerceIn(0, 0xFF)).distinct().sorted()

internal fun deviceModeLabels(values: List<Int>): List<String> =
    values.map { value -> "Device value $value" }

/** How the sound reaches the ears: codec, effects, balance, prompts and volume. */
fun LazyListScope.SettingsQualityPage(
    ldac: Boolean?,
    multipoint: Boolean?,
    windDetection: Boolean?,
    balance: Int?,
    promptVolume: Int?,
    promptVolumeMax: Int?,
    promptLanguage: PromptLanguage? = null,
    musicMode: Int?,
    spaceAudio: Boolean?,
    spaceAudioMode: Int?,
    focusMode: Int?,
    volumeLeft: Int?,
    volumeRight: Int?,
    volumeMax: Int?,
    deviceName: String? = null,
    onLdac: (Boolean) -> Unit,
    onMultipoint: (Boolean) -> Unit,
    onWind: (Boolean) -> Unit,
    onBalance: (Int) -> Unit,
    onPromptVolume: (Int) -> Unit,
    onPromptLanguage: (PromptLanguage) -> Unit = {},
    onMusicMode: (Int) -> Unit,
    onSpaceAudio: (Boolean) -> Unit,
    onSpaceAudioMode: (Int) -> Unit,
    onFocusMode: (Int) -> Unit,
    onVolume: (Int, Int) -> Unit,
) {
    val anyReported = listOf<Any?>(
        ldac, multipoint, windDetection, balance, promptVolume, promptLanguage,
        musicMode, spaceAudio, focusMode, volumeLeft, volumeRight,
    ).any { it != null }
    if (!anyReported) {
        PageItem(key = "quality-empty") { NotReportedRow() }
        return
    }

    if (musicMode != null) {
        SettingsGroup(key = "quality-music", title = "Music mode") {
            val choices = if (isH3S(deviceName)) {
                H3S_MUSIC_MODES
            } else {
                MUSIC_MODE_LABELS.mapIndexed { index, label -> index to label }
            }
            ChoiceChips(
                options = choices.map { it.second },
                selectedIndex = choices.indexOfFirst { it.first == musicMode },
                onSelect = { index -> choices.getOrNull(index)?.let { onMusicMode(it.first) } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HqCardInset, vertical = 14.dp),
            )
        }
    }

    if (ldac != null || multipoint != null || windDetection != null) {
        SettingsGroup(key = "quality-codec", title = "Codec & noise") {
            if (ldac != null) {
                WarningSwitchPreference(
                    title = "LDAC",
                    summary = "High-resolution wireless audio",
                    icon = HqIcons.Quality,
                    checked = ldac,
                    onCheckedChange = onLdac,
                    conflict = ldacConflict(multipoint),
                )
            }
            if (multipoint != null) {
                WarningSwitchPreference(
                    title = "Multipoint",
                    summary = "Connect to two devices at once",
                    icon = HqIcons.Devices,
                    checked = multipoint,
                    onCheckedChange = onMultipoint,
                    conflict = MultipointConflict,
                )
            }
            if (windDetection != null) {
                SwitchPreference(
                    title = "Wind noise reduction",
                    icon = HqIcons.Wind,
                    checked = windDetection,
                    onCheckedChange = onWind,
                )
            }
            if (ldac != null && multipoint != null) {
                Note("LDAC and Multipoint cannot be on at the same time; turning one on turns the other off.")
            }
        }
    }

    if (spaceAudio != null || focusMode != null) {
        SettingsGroup(key = "quality-effects", title = "Sound effects") {
            if (spaceAudio != null) {
                WarningSwitchPreference(
                    title = "Space audio",
                    icon = HqIcons.Spatial,
                    checked = spaceAudio,
                    onCheckedChange = onSpaceAudio,
                    conflict = SpaceAudioConflict,
                )
                if (spaceAudioMode != null) {
                    val values = deviceModeValues(spaceAudioMode)
                    OverlayDropdownPreference(
                        items = deviceModeLabels(values),
                        selectedIndex = values.indexOf(spaceAudioMode),
                        title = "Space audio mode",
                        summary = "The headset numbers these; it does not name them",
                        onSelectedIndexChange = { index -> values.getOrNull(index)?.let(onSpaceAudioMode) },
                    )
                }
            }
            if (focusMode != null) {
                SwitchPreference(
                    title = "Focus mode",
                    summary = "Silence interruptions while you work",
                    icon = HqIcons.Moon,
                    checked = focusMode != 0,
                    onCheckedChange = { onFocusMode(if (it) 1 else 0) },
                )
            }
            if (spaceAudio != null && ldac != null) {
                Note("Space audio and LDAC cannot be on at the same time.")
            }
        }
    }

    if (balance != null || (volumeLeft != null && volumeRight != null)) {
        SettingsGroup(key = "quality-volume", title = "Volume and balance") {
            if (balance != null) {
                CommitSliderPreference(
                    title = "Left / right balance",
                    value = balance.toFloat(),
                    onCommit = { onBalance(it.toInt().coerceIn(0, 100)) },
                    valueRange = 0f..100f,
                    valueText = { balanceLabel(it.toInt().coerceIn(0, 100)) },
                )
            }
            if (volumeLeft != null && volumeRight != null) {
                val max = (volumeMax ?: 15).coerceAtLeast(1)
                CommitSliderPreference(
                    title = "Left volume",
                    value = volumeLeft.toFloat(),
                    onCommit = { onVolume(it.toInt().coerceIn(0, max), volumeRight) },
                    valueRange = 0f..max.toFloat(),
                    valueText = { "${it.toInt()}" },
                )
                CommitSliderPreference(
                    title = "Right volume",
                    value = volumeRight.toFloat(),
                    onCommit = { onVolume(volumeLeft, it.toInt().coerceIn(0, max)) },
                    valueRange = 0f..max.toFloat(),
                    valueText = { "${it.toInt()}" },
                )
            }
        }
    }

    if (promptVolume != null || promptLanguage != null) {
        SettingsGroup(key = "quality-prompt", title = "Voice prompt") {
            if (promptVolume != null) {
                CommitSliderPreference(
                    title = "Voice prompt volume",
                    value = promptVolume.toFloat(),
                    onCommit = { onPromptVolume(it.toInt()) },
                    valueRange = 0f..(promptVolumeMax ?: 15).toFloat(),
                    valueText = { "${it.toInt()}" },
                )
            }
            if (promptLanguage != null) {
                val choices = PromptLanguage.entries
                OverlayDropdownPreference(
                    items = choices.map { it.label },
                    selectedIndex = choices.indexOf(promptLanguage),
                    title = "Prompt language",
                    icon = HqIcons.Globe,
                    onSelectedIndexChange = { index -> choices.getOrNull(index)?.let(onPromptLanguage) },
                )
            }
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
