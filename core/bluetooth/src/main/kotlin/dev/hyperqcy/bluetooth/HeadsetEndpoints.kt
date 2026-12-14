package dev.hyperqcy.bluetooth

/**
 * The two Bluetooth identities one headset can expose.
 *
 * `QCY H3` is the classic audio identity (A2DP/HFP) and `QCY H3 app` the vendor control endpoint
 * that accepts the BLE GATT session. They are separate Bluetooth devices with different addresses.
 *
 * @property control the endpoint the app opens its GATT session on (the companion when there is one)
 * @property media the endpoint that carries audio, or null when the headset has a single identity
 */
data class HeadsetEndpoints(
    val control: DiscoveredDevice,
    val media: DiscoveredDevice?,
) {
    /** True when audio rides a different address than the control session. */
    val splitsAudio: Boolean
        get() = media != null && media.address != control.address

    /** Address to ask the system bridge to connect, when audio needs a separate connection. */
    val mediaAddress: String?
        get() = if (splitsAudio) media?.address else null
}

/** All scan results that belong to the same physical headset as [device]. */
fun headsetSiblings(
    device: DiscoveredDevice,
    candidates: List<DiscoveredDevice>,
): List<DiscoveredDevice> {
    val key = device.baseKey
    if (key.isEmpty()) return emptyList()
    return candidates.filter { it.address != device.address && it.baseKey == key }
}

/**
 * Picks the control and media endpoints for the headset the user tapped.
 *
 * The control socket always wants the companion identity, because the classic audio identity
 * usually refuses GATT. Whatever the user tapped, if the other identity is visible in the list the
 * pair is resolved from both; a lone identity is used for both roles.
 */
fun resolveHeadsetEndpoints(
    selected: DiscoveredDevice,
    candidates: List<DiscoveredDevice>,
): HeadsetEndpoints {
    val siblings = headsetSiblings(selected, candidates)
    val control = if (selected.isCompanion) {
        selected
    } else {
        siblings.firstOrNull { it.isCompanion } ?: selected
    }
    val audioCandidates = (listOf(selected) + siblings).filterNot { it.isCompanion }
    val media = audioCandidates.firstOrNull { !it.name.isNullOrBlank() } ?: audioCandidates.firstOrNull()
    return HeadsetEndpoints(control = control, media = media)
}
