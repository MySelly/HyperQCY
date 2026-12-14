package dev.hyperqcy.hyperos.hook

import android.os.Bundle
import dev.hyperqcy.hyperos.integration.AdapterSnapshot
import dev.hyperqcy.hyperos.integration.EarbudCapabilities
import dev.hyperqcy.hyperos.integration.EarbudState
import dev.hyperqcy.hyperos.integration.HeadsetFormFactor
import dev.hyperqcy.hyperos.integration.MiLinkCardPresentationId
import dev.hyperqcy.hyperos.integration.NoiseMode

/**
 * Maps semantic headset form factors onto stock MiLink registry entries.
 *
 * These IDs are compatibility carriers, not model identity. MiLink can therefore run its native
 * admission, duplicate suppression and cross-process type reconstruction without any registry or
 * obfuscated classifier hooks.
 */
internal object MiLinkCarrierIdentity {
    const val TWS_DEVICE_ID = "01010607"

    /**
     * Xiaomi O70C family entry classified as native headset type 7 on MiLink 17.2.x.
     *
     * Keep carrier verification in compatibility tests when adding another supported MiLink
     * release; adapters must never depend on the Xiaomi model represented by this value.
     */
    const val HEADPHONES_DEVICE_ID = "01013A04"

    fun deviceId(adapter: AdapterSnapshot): String = when (adapter.formFactor) {
        HeadsetFormFactor.TWS -> TWS_DEVICE_ID
        HeadsetFormFactor.HEADPHONES -> HEADPHONES_DEVICE_ID
    }
}

/**
 * Optional HyperQCY presentation metadata carried by MiLink's extensible service-properties
 * bundle. Generic headset behavior never depends on these keys.
 */
internal object MiLinkPresentationContract {
    const val SCHEMA_KEY = "dev.hyperqcy.hyperos.presentation.schema"
    const val PRESENTATION_KEY = "dev.hyperqcy.hyperos.presentation.id"
    const val SCHEMA_VERSION = 1

    fun decode(
        schemaVersion: Int,
        presentationId: String?,
    ): MiLinkCardPresentationId? =
        presentationId
            ?.takeIf { schemaVersion in 1..SCHEMA_VERSION && it.isNotBlank() }
            ?.let(::MiLinkCardPresentationId)
}

/**
 * Everything HyperQCY knows about the active headset, published into MiLink's extensible
 * service-properties bundle.
 *
 * The stock circulation card only reads MiLink's own model, so these keys are an additive
 * extension: Xiaomi's detail window (or a future CardAdapter) can read them without any new
 * hook into the headset API, and an untouched host simply ignores them. Nothing in the
 * generic flow depends on the keys being consumed.
 */
internal object MiLinkInfoContract {
    private const val PREFIX = "dev.hyperqcy.hyperos.info."

    const val SCHEMA_KEY = "${PREFIX}schema"
    const val SCHEMA_VERSION = 1

    const val DEVICE_NAME_KEY = "${PREFIX}device_name"
    const val ADAPTER_NAME_KEY = "${PREFIX}adapter_name"
    const val MODEL_ID_KEY = "${PREFIX}model_id"
    const val FORM_FACTOR_KEY = "${PREFIX}form_factor"
    const val BATTERY_OVERALL_KEY = "${PREFIX}battery_overall"
    const val BATTERY_LEFT_KEY = "${PREFIX}battery_left"
    const val BATTERY_RIGHT_KEY = "${PREFIX}battery_right"
    const val BATTERY_CASE_KEY = "${PREFIX}battery_case"
    const val CHARGING_KEY = "${PREFIX}charging"
    const val NOISE_MODE_KEY = "${PREFIX}noise_mode"
    const val SUPPORTED_NOISE_MODES_KEY = "${PREFIX}supported_noise_modes"
    const val TRANSPORT_KINDS_KEY = "${PREFIX}transport_kinds"
    const val CAPABILITIES_KEY = "${PREFIX}capabilities"
    const val CONNECTED_KEY = "${PREFIX}connected"
    const val PRIVATE_CHANNEL_KEY = "${PREFIX}private_channel_connected"
    const val HANDSHAKE_KEY = "${PREFIX}handshake_accepted"

    /** Unknown values are omitted rather than encoded as -1, so consumers can tell them apart. */
    fun publish(bundle: Bundle, state: EarbudState) {
        for ((key, value) in info(state)) {
            when (value) {
                is Int -> bundle.putInt(key, value)
                is Boolean -> bundle.putBoolean(key, value)
                is Array<*> -> bundle.putStringArray(
                    key,
                    value.filterIsInstance<String>().toTypedArray(),
                )
                else -> bundle.putString(key, value.toString())
            }
        }
    }

    /** Pure snapshot of everything the bridge knows, keyed by [Bundle] key. */
    fun info(state: EarbudState): Map<String, Any> {
        val adapter = state.adapter
        val battery = state.battery
        val values = linkedMapOf<String, Any>(SCHEMA_KEY to SCHEMA_VERSION)
        state.deviceName?.takeIf(String::isNotBlank)?.let {
            values[DEVICE_NAME_KEY] = it
        }
        adapter?.displayName?.takeIf(String::isNotBlank)?.let {
            values[ADAPTER_NAME_KEY] = it
        }
        adapter?.id?.takeIf(String::isNotBlank)?.let { values[MODEL_ID_KEY] = it }
        adapter?.let { values[FORM_FACTOR_KEY] = it.formFactor.name }
        battery.overall.percent?.let { values[BATTERY_OVERALL_KEY] = it }
        battery.left.percent?.let { values[BATTERY_LEFT_KEY] = it }
        battery.right.percent?.let { values[BATTERY_RIGHT_KEY] = it }
        battery.case.percent?.let { values[BATTERY_CASE_KEY] = it }
        values[CHARGING_KEY] =
            battery.left.charging || battery.right.charging || battery.case.charging
        state.noiseMode?.let { values[NOISE_MODE_KEY] = it.name }
        adapter?.let {
            values[SUPPORTED_NOISE_MODES_KEY] =
                it.supportedNoiseModes.map(NoiseMode::name).toTypedArray()
            values[TRANSPORT_KINDS_KEY] = it.transportKinds.map { kind -> kind.name }.toTypedArray()
            values[CAPABILITIES_KEY] = it.capabilities.enabledNames().toTypedArray()
        }
        values[CONNECTED_KEY] = state.connected
        values[PRIVATE_CHANNEL_KEY] = state.privateChannelConnected
        values[HANDSHAKE_KEY] = state.handshakeAccepted
        return values
    }

    /** Capability machine names, the same vocabulary the contract's own extras use. */
    private fun EarbudCapabilities.enabledNames(): List<String> = buildList {
        if (battery) add("battery")
        if (noiseControl) add("noise")
        if (windNoiseControl) add("wind")
        if (audioHandoff) add("handoff")
        if (spatialAudio) add("spatial")
        if (wearDetection) add("wear")
        if (findDevice) add("find")
    }
}
