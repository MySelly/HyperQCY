package dev.hyperqcy.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.zeroui.kit.navigation.PageTransition
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.TabItem

/**
 * Settings destinations. miuix-nav is not published, so navigation is a plain
 * stack of these with a slide transition — the same behaviour the MIUI Settings
 * sub-pages use.
 *
 * Declaration order is the slide direction: pushing a later page slides in from
 * the right, popping back slides out to the right. The tabs come first; moving between them fades.
 */
enum class SettingsDestination(val title: String) {
    DEVICE("QCY headset"),
    SOUND("Sound"),
    CONTROLS("Controls"),
    SETTINGS("Settings"),
    EQ_BANDS("Edit bands"),
    EQ_COMPARE("Compare curves"),
    HEARING("Hearing test"),
    EQ_MODES("Curve for each mode"),
    AUTOEQ("AutoEQ"),
    TOUCH("Touch controls"),
    TOUCH_CHECK("Touch check"),
    HEAD_ACTIONS("Head controls"),
    WEAR("Wear detection"),
    IN_EAR("In-ear detection"),
    GAME("Game mode"),
    SLEEP("Sleep mode"),
    QUALITY("Sound quality"),
    PAIRED("Paired phones"),
    POWER("Power"),
    LED("LED & case"),
    ALARMS("Alarms"),
    SCENES("Scenes"),
    SCENE("Edit scene"),
    AUTOMATION("Phone features"),
    SITUATIONS("Calls and walks"),
    BATTERY("Battery history"),
    PHONE("On this phone"),
    APP_PROFILES("App profiles"),
    APP_PICKER("Choose an app"),
    APP_PROFILE("App profile"),
    MORE("More settings"),
    ADVANCED("Advanced"),
    AIANC("AI noise cancellation"),
    DEVICE_INFO("Device info"),
    ABOUT("About"),
    APPEARANCE("Appearance"),
    FIRMWARE("Firmware probe"),
    USB_PROBE("USB probe"),
}

/** The top level of a connected headset, in the order of the bar at the bottom. */
val TabDestinations = listOf(
    SettingsDestination.DEVICE,
    SettingsDestination.SOUND,
    SettingsDestination.CONTROLS,
    SettingsDestination.SETTINGS,
)

val SettingsDestination.isTab: Boolean
    get() = this in TabDestinations

/** The bar's entries; the headset's own tab is called after the headset only in its title. */
internal val AppTabs = listOf(
    TabItem("Headset", HqIcons.Headset),
    TabItem(SettingsDestination.SOUND.title, HqIcons.Equalizer),
    TabItem(SettingsDestination.CONTROLS.title, HqIcons.Touch),
    TabItem(SettingsDestination.SETTINGS.title, HqIcons.Tune),
)

/** Back stack of settings pages; the last entry is what is on screen, the first one a tab. */
data class SettingsNav(
    val stack: List<SettingsDestination> = emptyList(),
) {
    val current: SettingsDestination?
        get() = stack.lastOrNull()

    /** What going back shows, or null on the first tab, where going back leaves the headset. */
    val previous: SettingsDestination?
        get() = when {
            stack.size >= 2 -> stack[stack.size - 2]
            current == SettingsDestination.DEVICE || current == null -> null
            else -> SettingsDestination.DEVICE
        }

    /** Opens a page on top of this one; a tab is switched to instead. */
    fun push(destination: SettingsDestination): SettingsNav =
        if (destination.isTab) resetTo(destination) else copy(stack = stack + destination)

    fun pop(): SettingsNav =
        if (stack.size >= 2) copy(stack = stack.dropLast(1)) else resetTo(SettingsDestination.DEVICE)

    fun resetTo(destination: SettingsDestination): SettingsNav =
        copy(stack = listOf(destination))
}

/** Tabs stand side by side and cross-fade; a page on top of a tab slides over it. */
internal fun AnimatedContentTransitionScope<SettingsDestination>.pageTransition(
    reducedMotion: Boolean,
    style: PageTransition,
): ContentTransform {
    if (reducedMotion) return fadeIn(tween(120)) togetherWith fadeOut(tween(90))
    if (initialState.isTab && targetState.isTab) {
        return fadeIn(tween(210, delayMillis = 60)) + scaleIn(tween(270), initialScale = 0.97f) togetherWith
            fadeOut(tween(90))
    }
    val offset = if (targetState.ordinal >= initialState.ordinal) 1 else -1
    val enter = slideInHorizontally { it * offset }
    val exit = slideOutHorizontally { it * -offset }
    return if (style == PageTransition.SlideFade) {
        enter + fadeIn(tween(220)) togetherWith exit + fadeOut(tween(160))
    } else {
        enter togetherWith exit
    }
}
