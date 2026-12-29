package dev.hyperqcy.scenes

import android.content.Context
import android.content.SharedPreferences
import dev.hyperqcy.protocol.AncScene
import dev.hyperqcy.protocol.NoiseMode
import java.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Several headset settings that change together at one tap. A null setting is left alone. */
data class Scene(
    val name: String,
    val noiseMode: NoiseMode? = null,
    /** Which noise cancelling, while [noiseMode] is ANC. */
    val ancScene: AncScene? = null,
    /** Name of a curve in [dev.hyperqcy.eq.EqLibrary]. */
    val curve: String? = null,
    val gameMode: Boolean? = null,
    val touchControls: Boolean? = null,
) {
    val changesNothing: Boolean
        get() = noiseMode == null && curve == null && gameMode == null && touchControls == null

    /** Whether the headset is in this scene already, as far as it says. */
    fun matches(noise: NoiseMode?, game: Boolean?, touch: Boolean?): Boolean =
        (noiseMode != null || gameMode != null || touchControls != null) &&
            (noiseMode == null || noiseMode == noise) &&
            (gameMode == null || gameMode == game) &&
            (touchControls == null || touchControls == touch)
}

/** The user's scenes, for every headset. */
class SceneStore(
    private val prefs: SharedPreferences,
    /** Names the scenes a new user finds, in their language. */
    private val translate: (String) -> String,
) {
    constructor(context: Context, translate: (String) -> String) :
        this(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE), translate)

    private val _scenes = MutableStateFlow(load())
    val scenes: StateFlow<List<Scene>> = _scenes.asStateFlow()

    /** Saves [scene] in place of [replacing], or at the end when that is null or gone. */
    fun save(scene: Scene, replacing: String? = null) {
        val clean = scene.copy(name = cleanSceneName(scene.name))
        if (clean.name.isEmpty()) return
        val others = _scenes.value.filterNot { it.name.equals(clean.name, true) && !it.name.equals(replacing, true) }
        val index = others.indexOfFirst { it.name.equals(replacing, ignoreCase = true) }
        write(if (index >= 0) others.toMutableList().also { it[index] = clean } else (others + clean).take(MAX_SCENES))
    }

    fun delete(name: String) = write(_scenes.value.filterNot { it.name.equals(name, ignoreCase = true) })

    fun reload() {
        _scenes.value = load()
    }

    // An empty list is a choice too; only a missing one gets the examples.
    private fun load(): List<Scene> =
        prefs.getString(KEY_SCENES, null)?.let(SceneCodec::decode) ?: examples().map { it.copy(name = translate(it.name)) }

    private fun write(scenes: List<Scene>) {
        prefs.edit().putString(KEY_SCENES, SceneCodec.encode(scenes)).apply()
        _scenes.value = scenes
    }

    companion object {
        const val PREFERENCES = "scenes"
        const val KEY_SCENES = "scenes"
        const val MAX_SCENES = 12

        fun examples() = listOf(
            Scene("Sleep", noiseMode = NoiseMode.OFF, gameMode = false, touchControls = false),
            Scene("Commute", noiseMode = NoiseMode.ANC, ancScene = AncScene.COMMUTING, gameMode = false, touchControls = true),
            Scene("Gaming", noiseMode = NoiseMode.ANC, gameMode = true),
            Scene("Meeting", noiseMode = NoiseMode.TRANSPARENCY, gameMode = false, touchControls = false),
        )
    }
}

internal const val MAX_SCENE_NAME = 24

internal fun cleanSceneName(name: String): String =
    name.replace(Regex("\\s+"), " ").trim().take(MAX_SCENE_NAME).trim()

/** One scene per line, its fields separated by spaces; free text is Base64. */
internal object SceneCodec {
    private const val NONE = "-"

    fun encode(scenes: List<Scene>): String = scenes.joinToString("\n") { scene ->
        listOf(
            base64(scene.name),
            scene.noiseMode?.name ?: NONE,
            scene.ancScene?.name ?: NONE,
            scene.curve?.let(::base64) ?: NONE,
            scene.gameMode?.toString() ?: NONE,
            scene.touchControls?.toString() ?: NONE,
        ).joinToString(" ")
    }

    /** Leaves out lines that do not parse, so one bad entry does not lose the others. */
    fun decode(text: String): List<Scene> = text.lineSequence().mapNotNull { line ->
        val fields = line.split(' ')
        if (fields.size != 6) return@mapNotNull null
        Scene(
            name = text(fields[0])?.let(::cleanSceneName)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null,
            noiseMode = NoiseMode.entries.firstOrNull { it.name == fields[1] },
            ancScene = AncScene.entries.firstOrNull { it.name == fields[2] },
            curve = fields[3].takeIf { it != NONE }?.let(::text),
            gameMode = fields[4].toBooleanStrictOrNull(),
            touchControls = fields[5].toBooleanStrictOrNull(),
        )
    }.distinctBy { it.name.lowercase() }.toList()

    private fun base64(text: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray())

    private fun text(base64: String): String? =
        runCatching { String(Base64.getUrlDecoder().decode(base64)) }.getOrNull()?.takeIf { it.isNotBlank() }
}
