package dev.hyperqcy.hyperos.presentation

/** The native host's registrations, independent of the source Android package names. */
internal data class NativeOwnershipRecords(
    val deviceId: String,
    val fallbackDeviceId: String,
    val appleType: String,
    val thirdPartyType: String,
) {
    val admission: NativeAdmission
        get() = if (listOf(deviceId, fallbackDeviceId, appleType, thirdPartyType).any(String::isNotEmpty)) {
            NativeAdmission.SYSTEM
        } else NativeAdmission.HYPERQCY
}
