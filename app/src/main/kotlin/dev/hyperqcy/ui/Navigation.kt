package dev.hyperqcy.ui

/**
 * Settings destinations. miuix-nav is not published, so navigation is a plain
 * stack of these with a slide transition — the same behaviour the MIUI Settings
 * sub-pages use.
 *
 * Declaration order is the slide direction: pushing a later page slides in from
 * the right, popping back slides out to the right.
 */
enum class SettingsDestination(val title: String) {
    DEVICE("QCY headset"),
    NOISE("Noise cancellation"),
    SOUND("Sound"),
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

/** Back stack of settings pages; the last entry is what is on screen. */
data class SettingsNav(
    val stack: List<SettingsDestination> = emptyList(),
) {
    val current: SettingsDestination?
        get() = stack.lastOrNull()

    fun push(destination: SettingsDestination): SettingsNav =
        copy(stack = stack + destination)

    fun pop(): SettingsNav =
        copy(stack = stack.dropLast(1))

    fun resetTo(destination: SettingsDestination): SettingsNav =
        copy(stack = listOf(destination))
}