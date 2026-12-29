package dev.hyperqcy.apps

import android.content.Context
import dev.hyperqcy.protocol.NoiseMode
import java.util.Base64

/** Headset settings that apply while one app is on screen. A null setting is left alone. */
data class AppProfile(
    val packageName: String,
    val label: String,
    val noiseMode: NoiseMode? = null,
    val gameMode: Boolean? = null,
    /** Name of a curve in [dev.hyperqcy.eq.EqLibrary]. */
    val curve: String? = null,
    /** Put the earlier settings back when the app is left. */
    val restore: Boolean = true,
) {
    val changesNothing: Boolean get() = noiseMode == null && gameMode == null && curve == null
}

class AppProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun load(): List<AppProfile> =
        AppProfileCodec.decode(prefs.getString(KEY_PROFILES, null).orEmpty())

    fun save(profiles: List<AppProfile>) {
        prefs.edit().putString(KEY_PROFILES, AppProfileCodec.encode(profiles)).apply()
    }

    companion object {
        const val PREFERENCES = "app_profiles"
        const val KEY_PROFILES = "profiles"
    }
}

/** One profile per line, its fields separated by spaces; free text is Base64. */
internal object AppProfileCodec {
    private const val NONE = "-"

    fun encode(profiles: List<AppProfile>): String = profiles.joinToString("\n") { profile ->
        listOf(
            profile.packageName,
            base64(profile.label),
            profile.noiseMode?.name ?: NONE,
            profile.gameMode?.toString() ?: NONE,
            profile.curve?.let(::base64) ?: NONE,
            profile.restore.toString(),
        ).joinToString(" ")
    }

    /** Leaves out lines that do not parse, so one bad entry does not lose the others. */
    fun decode(text: String): List<AppProfile> = text.lineSequence().mapNotNull { line ->
        val fields = line.split(' ')
        if (fields.size != 6 || fields[0].isBlank()) return@mapNotNull null
        AppProfile(
            packageName = fields[0],
            label = text(fields[1]) ?: fields[0],
            noiseMode = NoiseMode.entries.firstOrNull { it.name == fields[2] },
            gameMode = fields[3].toBooleanStrictOrNull(),
            curve = fields[4].takeIf { it != NONE }?.let(::text),
            restore = fields[5].toBooleanStrictOrNull() ?: true,
        )
    }.distinctBy { it.packageName }.toList()

    private fun base64(text: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray())

    private fun text(base64: String): String? =
        runCatching { String(Base64.getUrlDecoder().decode(base64)) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
}
