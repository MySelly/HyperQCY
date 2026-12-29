package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.Note
import dev.hyperqcy.designsystem.OverlayDialog
import dev.hyperqcy.designsystem.OverlayDropdownPreference
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.TextField
import dev.hyperqcy.monitor.noiseModeLabel
import dev.hyperqcy.protocol.AncScene
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.scenes.Scene
import dev.hyperqcy.scenes.SceneStore
import dev.hyperqcy.scenes.cleanSceneName
import dev.hyperqcy.ui.SettingsGroup

private const val LEAVE_ALONE = "Leave as it is"

private val LeavingSpatialSound = SwitchConflict(
    warning = "Leaving Spatial Sound restarts the headset.",
    confirmLabel = "Restart",
)

internal fun Scene.summary(): String = listOfNotNull(
    noiseMode?.let { if (it == NoiseMode.OFF) "Noise control off" else noiseModeLabel(it) },
    ancScene?.takeIf { noiseMode == NoiseMode.ANC }?.label,
    curve,
    gameMode?.let { if (it) "Game mode on" else "Game mode off" },
    touchControls?.let { if (it) "Touch on" else "Touch off" },
).joinToString(" · ").ifEmpty { "Changes nothing yet" }

/** What applying [scene] does besides changing settings, or null when there is nothing to warn of. */
internal fun sceneConflict(
    scene: Scene,
    deviceName: String?,
    gameMode: Boolean?,
    spatialSound: Boolean,
): SwitchConflict? {
    val switchesGame = scene.gameMode != null && gameMode != null && scene.gameMode != gameMode
    return gameModeConflict(deviceName).takeIf { switchesGame } ?: LeavingSpatialSound.takeIf {
        spatialSound && scene.curve != null
    }
}

/** The user's scenes; each opens its own page. */
internal fun LazyListScope.SettingsScenesPage(
    scenes: List<Scene>,
    onOpen: (Scene) -> Unit,
    onAdd: (String) -> Unit,
) {
    SettingsGroup(key = "scenes", title = "My scenes") {
        var naming by remember { mutableStateOf(false) }
        for (scene in scenes) {
            ArrowPreference(
                title = scene.name,
                summary = scene.summary(),
                icon = HqIcons.Spark,
                onClick = { onOpen(scene) },
            )
        }
        val full = scenes.size >= SceneStore.MAX_SCENES
        ArrowPreference(
            title = "Add a scene",
            summary = if (full) "Delete one first; there is room for ${SceneStore.MAX_SCENES}" else null,
            icon = HqIcons.Plus,
            enabled = !full,
            onClick = { naming = true },
        )
        if (naming) {
            SceneNameDialog(
                title = "Add a scene",
                name = "",
                taken = scenes.map { it.name },
                onDone = {
                    naming = false
                    onAdd(it)
                },
                onDismiss = { naming = false },
            )
        }
    }
    SettingsGroup(key = "scenes-about") {
        Note("A scene changes several settings at one tap. The scenes are on the headset's home page.")
    }
}

/** What one scene changes. */
internal fun LazyListScope.SettingsScenePage(
    scene: Scene,
    names: List<String>,
    curves: List<String>,
    ancScenes: List<AncScene>,
    onChange: (Scene) -> Unit,
    onDelete: () -> Unit,
) {
    SettingsGroup(key = "scene-settings", title = "This scene sets") {
        val modes = listOf(null, NoiseMode.ANC, NoiseMode.TRANSPARENCY, NoiseMode.OFF)
        OverlayDropdownPreference(
            items = modes.map { mode -> mode?.let(::noiseModeLabel) ?: LEAVE_ALONE },
            selectedIndex = modes.indexOf(scene.noiseMode).coerceAtLeast(0),
            title = "Noise control",
            icon = HqIcons.NoiseCancel,
            onSelectedIndexChange = { onChange(scene.copy(noiseMode = modes[it])) },
        )
        if (scene.noiseMode == NoiseMode.ANC && ancScenes.isNotEmpty()) {
            val choices = (listOf(null) + ancScenes + scene.ancScene).distinct()
            OverlayDropdownPreference(
                items = choices.map { it?.label ?: LEAVE_ALONE },
                selectedIndex = choices.indexOf(scene.ancScene),
                title = "Noise cancelling scene",
                summary = if (scene.ancScene == null || scene.ancScene in ancScenes) {
                    null
                } else {
                    "This headset does not have it"
                },
                icon = HqIcons.Tune,
                onSelectedIndexChange = { onChange(scene.copy(ancScene = choices[it])) },
            )
        }
        CurveDropdown(
            title = "Equaliser",
            icon = HqIcons.Equalizer,
            none = LEAVE_ALONE,
            curve = scene.curve,
            curves = curves,
            onCurve = { onChange(scene.copy(curve = it)) },
        )
        OnOffDropdown("Game mode", HqIcons.Game, scene.gameMode) { onChange(scene.copy(gameMode = it)) }
        OnOffDropdown("Touch controls", HqIcons.Touch, scene.touchControls) { onChange(scene.copy(touchControls = it)) }
        Note("What the connected headset does not have is passed over.")
    }
    SettingsGroup(key = "scene-self", title = "This scene") {
        var renaming by remember { mutableStateOf(false) }
        ArrowPreference(title = "Name", value = scene.name, icon = HqIcons.Tune, onClick = { renaming = true })
        if (renaming) {
            SceneNameDialog(
                title = "Name",
                name = scene.name,
                taken = names.filterNot { it.equals(scene.name, ignoreCase = true) },
                onDone = {
                    renaming = false
                    onChange(scene.copy(name = it))
                },
                onDismiss = { renaming = false },
            )
        }
        ConfirmPreferenceRow(
            title = "Delete this scene",
            summary = "The headset stays as it is now",
            confirmTitle = "Delete ${scene.name}?",
            confirmBody = "The headset stays as it is now",
            icon = HqIcons.Trash,
            confirmLabel = "Delete",
            onConfirm = onDelete,
        )
    }
}

@Composable
private fun OnOffDropdown(
    title: String,
    icon: ImageVector,
    value: Boolean?,
    onChange: (Boolean?) -> Unit,
) {
    val choices = listOf(null, true, false)
    OverlayDropdownPreference(
        items = listOf(LEAVE_ALONE, "On", "Off"),
        selectedIndex = choices.indexOf(value),
        title = title,
        icon = icon,
        onSelectedIndexChange = { onChange(choices[it]) },
    )
}

@Composable
private fun SceneNameDialog(
    title: String,
    name: String,
    taken: List<String>,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(name) }
    val clean = cleanSceneName(text)
    val exists = taken.any { it.equals(clean, ignoreCase = true) }
    OverlayDialog(show = true, title = title, onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(value = text, onValueChange = { text = it }, label = "Name", singleLine = true)
            if (exists) Text(text = "There is a scene of this name already")
            DialogActions(
                confirmLabel = "Save",
                confirmEnabled = clean.isNotEmpty() && !exists,
                onConfirm = { onDone(clean) },
                onDismiss = onDismiss,
            )
        }
    }
}
