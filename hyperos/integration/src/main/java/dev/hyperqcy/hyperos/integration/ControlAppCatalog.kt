package dev.hyperqcy.hyperos.integration

/**
 * Verified Android package identities for vendor headset controllers.
 *
 * Package names are transport ownership boundaries, not device-identification evidence. Adapters
 * opt into one or more entries; an installed application alone never changes adapter matching.
 */
object ControlAppCatalog {
    val qcy = ControlAppSpec(
        packageName = "com.qcymall.googleearphonesetup",
        displayName = "QCY",
    )

    val qcyChina = ControlAppSpec(
        packageName = "com.qcymall.earphonesetup",
        displayName = "QCY（中国版）",
    )

    val all: List<ControlAppSpec> = listOf(
        qcy,
        qcyChina,
    )

    private val byPackage = all.associateBy(ControlAppSpec::packageName)

    init {
        require(byPackage.size == all.size) { "Control app package names must be unique" }
    }

    fun find(packageName: String): ControlAppSpec? = byPackage[packageName]

    val packageNames: Set<String> = byPackage.keys

    /** Preserves adapter-declared priority when several controller processes are alive. */
    fun activeOwner(
        candidates: List<ControlAppSpec>,
        activePackages: Set<String>,
    ): ControlAppSpec? = candidates.firstOrNull { it.packageName in activePackages }
}