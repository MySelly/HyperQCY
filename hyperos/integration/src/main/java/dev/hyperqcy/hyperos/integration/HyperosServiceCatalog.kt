package dev.hyperqcy.hyperos.integration

/**
 * System processes the bridge runs inside, and which the user can ask to restart.
 *
 * Restarting them is the first troubleshooting step when the native connection island or
 * the Smart Hub card stays empty after installing or updating the module: the hooks are
 * installed at process start, and Xiaomi's own state can outlive a module change until the
 * process is recreated. Only processes whose hooks are actually installed can acknowledge
 * a restart request, so an unanswered request means the module is not active.
 */
data class HyperosServiceSpec(
    val packageName: String,
    val displayName: String,
)

object HyperosServiceCatalog {
    val bluetooth = HyperosServiceSpec(
        packageName = "com.android.bluetooth",
        displayName = "Bluetooth",
    )

    val xiaomiBluetooth = HyperosServiceSpec(
        packageName = "com.xiaomi.bluetooth",
        displayName = "Xiaomi Bluetooth",
    )

    val miLink = HyperosServiceSpec(
        packageName = "com.milink.service",
        displayName = "MiLink",
    )

    /** Every spec, in the order they are addressed. */
    val all: List<HyperosServiceSpec> = listOf(bluetooth, xiaomiBluetooth, miLink)

    val packageNames: List<String> = all.map(HyperosServiceSpec::packageName)

    fun find(packageName: String?): HyperosServiceSpec? =
        all.firstOrNull { it.packageName == packageName }

    /** Human name for a package, falling back to the package itself. */
    fun displayName(packageName: String): String =
        find(packageName)?.displayName ?: packageName
}
