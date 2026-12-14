package dev.hyperqcy.hyperos.hook

import android.content.Context
import dev.hyperqcy.hyperos.bridge.ModuleContract
import dev.hyperqcy.hyperos.presentation.NativePresentationRuntime

/**
 * Native presentation host for ROMs whose Bluetooth app owns the headset island.
 *
 * Newer HyperOS builds split the headset popup into `com.xiaomi.bluetooth`; older ones keep the
 * same `MiuiBluetoothNotification`/AirPods-window code inside `com.android.bluetooth`. When the
 * Xiaomi app is not installed there is no other process to host the island, so the Bluetooth
 * process hosts it itself and reads the native ownership store directly. Every capability is
 * still resolved from that process's own APK, so a ROM without the code simply hosts nothing.
 */
internal object NativeHostFallback {
    @Volatile
    private var runtime: NativePresentationRuntime? = null

    val running: Boolean
        get() = runtime != null

    /** Short summary for the diagnostics ping. */
    fun summary(): String = runtime?.capabilitySummary() ?: "off"

    fun start(context: Context, owner: HookContext) {
        if (runtime != null) return
        if (xiaomiHostInstalled(context)) {
            ModuleLog.debug(TAG, "com.xiaomi.bluetooth present; it hosts the island")
            return
        }
        val app = context.applicationContext ?: context
        val started = runCatching {
            NativePresentationRuntime(app, uiProcess = false, localAdmission = true) { bridge, loader ->
                bridge.module = owner.module
                bridge.appClassLoader = loader
                bridge.packageName = owner.packageName
            }.also { it.pluginReady(app.classLoader) }
        }.onFailure {
            ModuleLog.warn(TAG, "local island host unavailable", it)
        }.getOrNull() ?: return
        runtime = started
        ModuleLog.debug(TAG, "hosting the native presentation in ${owner.packageName}")
    }

    private fun xiaomiHostInstalled(context: Context): Boolean =
        runCatching {
            context.packageManager.getPackageInfo(ModuleContract.NATIVE_HEADSET_PACKAGE, 0)
            true
        }.getOrDefault(false)

    private const val TAG = "NativeHostFallback"
}
