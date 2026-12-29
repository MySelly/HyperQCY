package dev.hyperqcy.integration

import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.IntentSender
import android.os.Build
import androidx.annotation.RequiresApi
import dev.hyperqcy.RememberedHeadset
import dev.hyperqcy.headset

/**
 * The link that has Android start the app when the headset connects to the phone.
 *
 * Android's companion devices are made for this: once the user has confirmed the headset, the
 * system itself binds [HeadsetPresenceService] when it shows up, whether the app runs or not.
 */
object CompanionLink {

    private fun manager(context: Context): CompanionDeviceManager? =
        context.getSystemService(CompanionDeviceManager::class.java)

    private fun associations(context: Context): List<AssociationInfo> =
        runCatching { manager(context)?.myAssociations }.getOrNull().orEmpty()

    /** True when [headset] is the one Android watches for. */
    fun isLinked(context: Context, headset: RememberedHeadset): Boolean =
        associations(context).any { it.matches(headset.address) }

    private fun AssociationInfo.matches(address: String): Boolean =
        deviceMacAddress?.toString().equals(address, ignoreCase = true)

    /** Asks Android to link [headset]; it shows its own dialog through [onDialog]. */
    fun link(
        context: Context,
        headset: RememberedHeadset,
        onDialog: (IntentSender) -> Unit,
        onDone: (linked: Boolean) -> Unit,
    ) {
        val app = context.applicationContext
        val request = AssociationRequest.Builder()
            .setSingleDevice(true)
            .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(headset.address).build())
            .build()
        val callback = object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) = onDialog(intentSender)

            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                // One headset at a time: the app only ever reconnects to the last one.
                associations(app).filter { it.id != associationInfo.id }.forEach { remove(app, it) }
                observe(app)
                onDone(true)
            }

            override fun onFailure(error: CharSequence?) = onDone(false)
        }
        runCatching {
            checkNotNull(manager(app)).associate(request, app.mainExecutor, callback)
        }.onFailure { onDone(false) }
    }

    fun unlink(context: Context) = associations(context).forEach { remove(context, it) }

    private fun remove(context: Context, link: AssociationInfo) {
        runCatching { manager(context)?.disassociate(link.id) }
    }

    /** Starts watching for every linked headset; harmless when that is already on. */
    fun observe(context: Context) {
        val manager = manager(context) ?: return
        associations(context).forEach { link ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                    manager.startObservingDevicePresence(
                        ObservingDevicePresenceRequest.Builder().setAssociationId(link.id).build(),
                    )
                } else {
                    link.deviceMacAddress?.let {
                        @Suppress("DEPRECATION")
                        manager.startObservingDevicePresence(it.toString().uppercase())
                    }
                }
            }
        }
    }
}

/** Bound by Android when a linked headset connects to the phone. */
class HeadsetPresenceService : CompanionDeviceService() {

    @Deprecated("Android 15 calls this one; later versions call onDevicePresenceEvent")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) = connect()

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        when (event.event) {
            DevicePresenceEvent.EVENT_BT_CONNECTED, DevicePresenceEvent.EVENT_BLE_APPEARED -> connect()
        }
    }

    private fun connect() {
        val prefs = getSharedPreferences(IntegrationStore.PREFERENCES, Context.MODE_PRIVATE)
        if (IntegrationStore.read(prefs).keepConnected) applicationContext.headset.ensureConnection()
    }
}
