package dev.hyperqcy.hyperos.runtime

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import dev.hyperqcy.hyperos.hook.ModuleLog
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Starts the classic audio connection for a headset from inside the Bluetooth process.
 *
 * Android only exposes `BluetoothDevice.connect()` to apps on API 37. On API 35/36 the profile
 * connection has to be started by the Bluetooth process itself, so this runs here and reaches the
 * hidden `A2dpService.connect(BluetoothDevice)` reflectively.
 */
internal object ClassicMedia {
    private const val COMPONENT = "ClassicMedia"

    @Volatile
    private var adapterService: Any? = null

    /** True once the hooked `AdapterService` instance is known. */
    val ready: Boolean
        get() = adapterService != null

    /** Remembers the live `AdapterService`, which owns the profile service instances. */
    fun attach(instance: Any?) {
        if (instance == null) return
        adapterService = instance
        ModuleLog.debug(COMPONENT, "attached adapter=${instance.javaClass.name}")
    }

    fun detach() {
        adapterService = null
    }

    /**
     * Connects the classic audio profile to [address].
     *
     * @return true when the connection was already up or the profile accepted the request.
     */
    @SuppressLint("MissingPermission")
    fun connect(context: Context, address: String): Boolean {
        val device = runCatching {
            context.getSystemService(BluetoothManager::class.java)
                ?.adapter
                ?.getRemoteDevice(address)
        }.getOrNull() ?: run {
            ModuleLog.warn(COMPONENT, "unknown media address")
            return false
        }
        val a2dp = a2dpService()
        if (a2dp == null) {
            ModuleLog.warn(COMPONENT, "A2dpService unavailable; using device connect")
            return deviceConnect(device)
        }
        val state = runCatching {
            findMethod(a2dp.javaClass, "getConnectionState", BluetoothDevice::class.java)
                ?.invoke(a2dp, device) as? Int
        }.getOrNull()
        if (state == BluetoothProfile.STATE_CONNECTED) {
            ModuleLog.debug(COMPONENT, "audio already connected")
            return true
        }
        val connected = runCatching {
            findMethod(a2dp.javaClass, "connect", BluetoothDevice::class.java)
                ?.invoke(a2dp, device) as? Boolean
        }.getOrNull()
        if (connected == true) {
            ModuleLog.debug(COMPONENT, "A2dpService accepted connect state=$state")
            return true
        }
        ModuleLog.debug(COMPONENT, "A2dpService refused connect state=$state")
        return connected ?: deviceConnect(device)
    }

    private fun a2dpService(): Any? {
        val service = adapterService ?: return null
        findMethod(service.javaClass, "getA2dpService")?.let { getter ->
            runCatching { getter.invoke(service) }.getOrNull()?.let { return it }
        }
        findField(service.javaClass, "mA2dpService")
            ?.let { field -> runCatching { field.get(service) }.getOrNull() }
            ?.let { return it }
        return null
    }

    /** Last resort: the hidden `BluetoothDevice.connect()` that API 37 made public. */
    @SuppressLint("MissingPermission")
    private fun deviceConnect(device: BluetoothDevice): Boolean {
        val status = runCatching {
            BluetoothDevice::class.java.getMethod("connect").invoke(device) as? Int
        }.getOrNull()
        ModuleLog.debug(COMPONENT, "device connect status=$status")
        return status == 0
    }

    private fun findMethod(clazz: Class<*>, name: String, vararg params: Class<*>): Method? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            runCatching { current.getDeclaredMethod(name, *params) }
                .onSuccess { method -> method.isAccessible = true; return method }
            current = current.superclass
        }
        return null
    }

    private fun findField(clazz: Class<*>, name: String): Field? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            runCatching { current.getDeclaredField(name) }
                .onSuccess { field -> field.isAccessible = true; return field }
            current = current.superclass
        }
        return null
    }
}
