package dev.hyperqcy.backup

import android.content.Context
import android.content.SharedPreferences
import dev.hyperqcy.AppearanceStore
import dev.hyperqcy.apps.AppProfileStore
import dev.hyperqcy.automation.SituationSettings
import dev.hyperqcy.eq.EqLibrary
import dev.hyperqcy.eq.SoundSettingsStore
import dev.hyperqcy.integration.IntegrationStore
import dev.hyperqcy.scenes.SceneStore
import java.util.Base64

/** One stored setting. [value] is an Int, a Boolean or a String. */
internal data class BackupEntry(val store: String, val key: String, val value: Any)

/**
 * Every setting the app keeps, as one text file.
 *
 * It holds the appearance and language, what the app does on the phone, the automation and
 * AutoEQ choice of each headset, the EQ library and the app profiles. What only describes this
 * phone at this moment stays out: the last connection, the battery history and the last place.
 */
object FullBackup {
    private const val HEADER = "HyperQCY backup 1"

    /** The preference files in a backup, each with the check a restored entry has to pass. */
    private val stores: Map<String, (key: String, value: Any) -> Boolean> = mapOf(
        AppearanceStore.PREFERENCES to { key, value -> sameType(AppearanceStore.typeOf(key), value) },
        IntegrationStore.PREFERENCES to { _, value -> value is Boolean },
        "device_automation" to ::isAutomationEntry,
        "autoeq_profiles" to { _, value -> value is String },
        EqLibrary.PREFERENCES to { key, value -> key == EqLibrary.KEY_CURVES && value is String },
        AppProfileStore.PREFERENCES to { key, value ->
            key == AppProfileStore.KEY_PROFILES && value is String
        },
        SoundSettingsStore.PREFERENCES to SoundSettingsStore::accepts,
        SceneStore.PREFERENCES to { key, value -> key == SceneStore.KEY_SCENES && value is String },
        SituationSettings.PREFERENCES to SituationSettings::accepts,
    )

    fun export(context: Context): String = encode(
        stores.keys.flatMap { store ->
            prefs(context, store).all.toSortedMap().mapNotNull { (key, value) ->
                value?.let { BackupEntry(store, key, it) }
            }
        },
    )

    /** Replaces the stored settings; false, changing nothing, when [text] is not a backup. */
    fun restore(context: Context, text: String): Boolean {
        val entries = decode(text) ?: return false
        stores.forEach { (store, isValid) ->
            val editor = prefs(context, store).edit().clear()
            entries.filter { it.store == store && isValid(it.key, it.value) }.forEach { entry ->
                when (val value = entry.value) {
                    is Int -> editor.putInt(entry.key, value)
                    is Boolean -> editor.putBoolean(entry.key, value)
                    is String -> editor.putString(entry.key, value)
                }
            }
            editor.apply()
        }
        return true
    }

    internal fun encode(entries: List<BackupEntry>): String = buildString {
        appendLine(HEADER)
        entries.forEach { (store, key, value) ->
            val (type, text) = when (value) {
                is Int -> "i" to value.toString()
                is Boolean -> "b" to value.toString()
                is String -> "s" to value
                else -> return@forEach
            }
            appendLine("$store ${base64(key)} $type ${base64(text)}")
        }
    }

    /** Null when [text] is not a backup; an entry that does not parse is left out. */
    internal fun decode(text: String): List<BackupEntry>? {
        val lines = text.trimStart('\uFEFF').lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.firstOrNull() != HEADER) return null
        return lines.drop(1).mapNotNull { line ->
            val fields = line.split(' ')
            // An empty string has empty Base64, and with it no fourth field after trimming.
            val value = plain(fields.getOrElse(3) { "" }) ?: return@mapNotNull null
            val key = fields.getOrNull(1)?.let(::plain) ?: return@mapNotNull null
            when (fields.getOrNull(2)) {
                "i" -> value.toIntOrNull()
                "b" -> value.toBooleanStrictOrNull()
                "s" -> value
                else -> null
            }?.let { BackupEntry(fields[0], key, it) }
        }.toList()
    }

    /**
     * A stored value of the wrong type makes every later read of it throw, so a damaged or
     * edited file must not get one past this point.
     */
    private fun isAutomationEntry(key: String, value: Any): Boolean {
        val number = value as? Int
        return when (key.substringAfterLast('.')) {
            "sleep" -> number != null && number in 0..24 * 60
            "start", "end" -> number != null && number in 0 until 24 * 60
            "batteryThreshold", "profileLevel" -> number != null && number in 0..100
            "profileClassic", "profileParametric" -> number != null && number in -1..255
            "schedule", "batteryAlerts", "profile" -> value is Boolean
            "inside", "outside", "profileSummary", "profileMode" -> value is String
            else -> false
        }
    }

    private fun sameType(expected: Any?, value: Any): Boolean =
        expected != null && expected::class == value::class

    private fun prefs(context: Context, store: String): SharedPreferences =
        context.getSharedPreferences(store, Context.MODE_PRIVATE)

    private fun base64(text: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray())

    private fun plain(base64: String): String? =
        runCatching { String(Base64.getUrlDecoder().decode(base64)) }.getOrNull()
}
