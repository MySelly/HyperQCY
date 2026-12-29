package dev.hyperqcy

import android.content.SharedPreferences
import com.zeroui.kit.navigation.PageTransition
import com.zeroui.kit.theme.DarkMode
import com.zeroui.kit.theme.DialogPosition
import com.zeroui.kit.theme.GlassMode
import com.zeroui.kit.theme.ListDensity
import com.zeroui.kit.theme.MotionMode
import com.zeroui.kit.theme.PaletteStyle
import com.zeroui.kit.theme.TopBarStyle
import dev.hyperqcy.designsystem.AppearanceSettings
import dev.hyperqcy.designsystem.InterfaceStyle

/**
 * Reads and writes [AppearanceSettings] in the app's preference file.
 *
 * The interface style and language keys keep their historical names, so an install that
 * predates the appearance page keeps its choices.
 */
object AppearanceStore {
    const val PREFERENCES = "hyperqcy_appearance"
    const val KEY_INTERFACE_STYLE = "interface_style"
    const val KEY_UI_LANGUAGE = "ui_language"

    private const val KEY_DARK_MODE = "dark_mode"
    private const val KEY_DYNAMIC_COLOR = "dynamic_color"
    private const val KEY_KEY_COLOR = "key_color"
    private const val KEY_PALETTE = "palette"
    private const val KEY_PURE_BLACK = "pure_black"
    private const val KEY_GLASS_MODE = "glass_mode"
    private const val KEY_GLASS_INTENSITY = "glass_intensity"
    private const val KEY_UI_SCALE = "ui_scale"
    private const val KEY_MOTION = "motion"
    private const val KEY_LIST_DENSITY = "list_density"
    private const val KEY_TOP_BAR = "top_bar"
    private const val KEY_TOP_BAR_BLUR = "top_bar_blur"
    private const val KEY_SMOOTH_CORNERS = "smooth_corners"
    private const val KEY_ELASTIC_SCROLL = "elastic_scroll"
    private const val KEY_OLD_EQ_SLIDERS = "old_eq_sliders"
    private const val KEY_HAPTICS = "haptics"
    private const val KEY_DIALOG_POSITION = "dialog_position"
    private const val KEY_PAGE_TRANSITION = "page_transition"
    private const val KEY_REFRESH_RATE = "refresh_rate"

    /** Current settings; unknown or missing values fall back to the shipped defaults. */
    fun read(prefs: SharedPreferences): AppearanceSettings {
        val defaults = AppearanceSettings()
        return AppearanceSettings(
            interfaceStyle = prefs.enum(KEY_INTERFACE_STYLE, defaults.interfaceStyle),
            darkMode = prefs.enum(KEY_DARK_MODE, defaults.darkMode),
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, defaults.dynamicColor),
            keyColor = prefs.getInt(KEY_KEY_COLOR, defaults.keyColor),
            palette = prefs.enum(KEY_PALETTE, defaults.palette),
            pureBlack = prefs.getBoolean(KEY_PURE_BLACK, defaults.pureBlack),
            glassMode = prefs.enum(KEY_GLASS_MODE, defaults.glassMode),
            glassIntensity = prefs.getInt(KEY_GLASS_INTENSITY, defaults.glassIntensity)
                .coerceIn(0, 100),
            uiScale = prefs.getInt(KEY_UI_SCALE, defaults.uiScale).coerceIn(50, 150),
            motion = prefs.enum(KEY_MOTION, defaults.motion),
            listDensity = prefs.enum(KEY_LIST_DENSITY, defaults.listDensity),
            topBar = prefs.enum(KEY_TOP_BAR, defaults.topBar),
            topBarBlur = prefs.getBoolean(KEY_TOP_BAR_BLUR, defaults.topBarBlur),
            smoothCorners = prefs.getBoolean(KEY_SMOOTH_CORNERS, defaults.smoothCorners),
            elasticScroll = prefs.getBoolean(KEY_ELASTIC_SCROLL, defaults.elasticScroll),
            oldEqSliders = prefs.getBoolean(KEY_OLD_EQ_SLIDERS, defaults.oldEqSliders),
            haptics = prefs.getBoolean(KEY_HAPTICS, defaults.haptics),
            dialogPosition = prefs.enum(KEY_DIALOG_POSITION, defaults.dialogPosition),
            pageTransition = prefs.enum(KEY_PAGE_TRANSITION, defaults.pageTransition),
            refreshRate = prefs.getInt(KEY_REFRESH_RATE, defaults.refreshRate),
        )
    }

    /** Stores [settings], leaving the language key untouched. */
    fun write(prefs: SharedPreferences, settings: AppearanceSettings) {
        prefs.edit()
            .putString(KEY_INTERFACE_STYLE, settings.interfaceStyle.name)
            .putString(KEY_DARK_MODE, settings.darkMode.name)
            .putBoolean(KEY_DYNAMIC_COLOR, settings.dynamicColor)
            .putInt(KEY_KEY_COLOR, settings.keyColor)
            .putString(KEY_PALETTE, settings.palette.name)
            .putBoolean(KEY_PURE_BLACK, settings.pureBlack)
            .putString(KEY_GLASS_MODE, settings.glassMode.name)
            .putInt(KEY_GLASS_INTENSITY, settings.glassIntensity)
            .putInt(KEY_UI_SCALE, settings.uiScale)
            .putString(KEY_MOTION, settings.motion.name)
            .putString(KEY_LIST_DENSITY, settings.listDensity.name)
            .putString(KEY_TOP_BAR, settings.topBar.name)
            .putBoolean(KEY_TOP_BAR_BLUR, settings.topBarBlur)
            .putBoolean(KEY_SMOOTH_CORNERS, settings.smoothCorners)
            .putBoolean(KEY_ELASTIC_SCROLL, settings.elasticScroll)
            .putBoolean(KEY_OLD_EQ_SLIDERS, settings.oldEqSliders)
            .putBoolean(KEY_HAPTICS, settings.haptics)
            .putString(KEY_DIALOG_POSITION, settings.dialogPosition.name)
            .putString(KEY_PAGE_TRANSITION, settings.pageTransition.name)
            .putInt(KEY_REFRESH_RATE, settings.refreshRate)
            .apply()
    }

    /** A value of the type stored under [key], or null for a key this version does not use. */
    fun typeOf(key: String): Any? = when (key) {
        KEY_KEY_COLOR, KEY_GLASS_INTENSITY, KEY_UI_SCALE, KEY_REFRESH_RATE -> 0
        KEY_DYNAMIC_COLOR, KEY_PURE_BLACK, KEY_TOP_BAR_BLUR, KEY_SMOOTH_CORNERS,
        KEY_ELASTIC_SCROLL, KEY_OLD_EQ_SLIDERS, KEY_HAPTICS,
        -> false
        KEY_INTERFACE_STYLE, KEY_UI_LANGUAGE, KEY_DARK_MODE, KEY_PALETTE, KEY_GLASS_MODE,
        KEY_MOTION, KEY_LIST_DENSITY, KEY_TOP_BAR, KEY_DIALOG_POSITION, KEY_PAGE_TRANSITION,
        -> ""
        else -> null
    }

    private inline fun <reified T : Enum<T>> SharedPreferences.enum(key: String, default: T): T =
        getString(key, null)?.let { stored -> enumValues<T>().firstOrNull { it.name == stored } }
            ?: default
}

/**
 * Shareable text form of the appearance settings, in the same spirit as CZero's code.
 *
 * The payload travels through chat apps, so it is URL-safe Base64 with no padding or line
 * breaks. The digit after the prefix is the format version; a later format simply stops being
 * recognized by older builds. Device-specific choices (refresh rate) are deliberately left out.
 */
object AppearanceCode {
    private const val PREFIX = "HQC1-"
    private val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
    private val decoder = java.util.Base64.getUrlDecoder()
    private val Pattern = Regex("""HQC1-[A-Za-z0-9_-]+""")

    /** True when [text] contains a code. */
    fun looksLike(text: String): Boolean = Pattern.containsMatchIn(text)

    /** Encodes the customisable part of [settings]. */
    fun export(settings: AppearanceSettings): String {
        val fields = listOf(
            "style=${settings.interfaceStyle.name}",
            "theme=${settings.darkMode.name}",
            "dynamic=${settings.dynamicColor}",
            "color=${settings.keyColor}",
            "palette=${settings.palette.name}",
            "black=${settings.pureBlack}",
            "glass=${settings.glassMode.name}",
            "glassIntensity=${settings.glassIntensity}",
            "scale=${settings.uiScale}",
            "motion=${settings.motion.name}",
            "density=${settings.listDensity.name}",
            "topBar=${settings.topBar.name}",
            "topBarBlur=${settings.topBarBlur}",
            "corners=${settings.smoothCorners}",
            "elastic=${settings.elasticScroll}",
            "oldEq=${settings.oldEqSliders}",
            "haptics=${settings.haptics}",
            "dialog=${settings.dialogPosition.name}",
            "transition=${settings.pageTransition.name}",
        )
        return PREFIX + encoder.encodeToString(fields.joinToString(";").toByteArray())
    }

    /**
     * Applies the first code in [text] onto [current]; null when [text] holds no valid code.
     *
     * Unknown fields are ignored, so a code from a newer build applies what this build
     * understands instead of failing whole.
     */
    fun apply(current: AppearanceSettings, text: String): AppearanceSettings? {
        val match = Pattern.find(text)?.value ?: return null
        val body = runCatching {
            String(decoder.decode(match.removePrefix(PREFIX)))
        }.getOrNull() ?: return null
        val values = body.split(';').mapNotNull { field ->
            val separator = field.indexOf('=')
            if (separator <= 0) null else field.substring(0, separator) to field.substring(separator + 1)
        }.toMap()
        if (values.isEmpty()) return null

        var next = current
        var changed = false

        values["style"]?.let { stored ->
            InterfaceStyle.entries.firstOrNull { it.name == stored }?.let {
                next = next.copy(interfaceStyle = it)
                changed = true
            }
        }
        values["theme"]?.let { stored ->
            DarkMode.entries.firstOrNull { it.name == stored }?.let {
                next = next.copy(darkMode = it)
                changed = true
            }
        }
        values["dynamic"]?.toBooleanStrictOrNull()?.let {
            next = next.copy(dynamicColor = it)
            changed = true
        }
        values["color"]?.toIntOrNull()?.let {
            next = next.copy(keyColor = it)
            changed = true
        }
        values["palette"]?.let { stored ->
            PaletteStyle.entries.firstOrNull { it.name == stored }?.let {
                next = next.copy(palette = it)
                changed = true
            }
        }
        values["black"]?.toBooleanStrictOrNull()?.let {
            next = next.copy(pureBlack = it)
            changed = true
        }
        values["glass"]?.let { stored ->
            GlassMode.entries.firstOrNull { it.name == stored }?.let {
                next = next.copy(glassMode = it)
                changed = true
            }
        }
        values["glassIntensity"]?.toIntOrNull()?.let {
            next = next.copy(glassIntensity = it.coerceIn(0, 100))
            changed = true
        }
        values["scale"]?.toIntOrNull()?.let {
            next = next.copy(uiScale = it.coerceIn(50, 150))
            changed = true
        }
        values["motion"]?.let { stored ->
            MotionMode.entries.firstOrNull { it.name == stored }?.let {
                next = next.copy(motion = it)
                changed = true
            }
        }
        values["density"]?.let { stored ->
            ListDensity.entries.firstOrNull { it.name == stored }?.let {
                next = next.copy(listDensity = it)
                changed = true
            }
        }
        values["topBar"]?.let { stored ->
            TopBarStyle.entries.firstOrNull { it.name == stored }?.let {
                next = next.copy(topBar = it)
                changed = true
            }
        }
        values["topBarBlur"]?.toBooleanStrictOrNull()?.let {
            next = next.copy(topBarBlur = it)
            changed = true
        }
        values["corners"]?.toBooleanStrictOrNull()?.let {
            next = next.copy(smoothCorners = it)
            changed = true
        }
        values["oldEq"]?.toBooleanStrictOrNull()?.let {
            next = next.copy(oldEqSliders = it)
            changed = true
        }
        values["elastic"]?.toBooleanStrictOrNull()?.let {
            next = next.copy(elasticScroll = it)
            changed = true
        }
        values["haptics"]?.toBooleanStrictOrNull()?.let {
            next = next.copy(haptics = it)
            changed = true
        }
        values["dialog"]?.let { stored ->
            DialogPosition.entries.firstOrNull { it.name == stored }?.let {
                next = next.copy(dialogPosition = it)
                changed = true
            }
        }
        values["transition"]?.let { stored ->
            PageTransition.entries.firstOrNull { it.name == stored }?.let {
                next = next.copy(pageTransition = it)
                changed = true
            }
        }

        return next.takeIf { changed }
    }
}
