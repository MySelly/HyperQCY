package dev.hyperqcy

import android.content.Context
import android.content.SharedPreferences
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito

/** Preferences in memory. Like the real ones, a read with the wrong type throws. */
class FakePreferences : SharedPreferences {
    val values = mutableMapOf<String, Any?>()

    override fun getAll(): Map<String, *> = values.toMap()
    override fun contains(key: String) = key in values
    override fun getString(key: String, default: String?) = values[key]?.let { it as String } ?: default
    override fun getInt(key: String, default: Int) = values[key]?.let { it as Int } ?: default
    override fun getLong(key: String, default: Long) = values[key]?.let { it as Long } ?: default
    override fun getFloat(key: String, default: Float) = values[key]?.let { it as Float } ?: default
    override fun getBoolean(key: String, default: Boolean) = values[key]?.let { it as Boolean } ?: default
    override fun getStringSet(key: String, default: Set<String>?): Set<String>? = error("not used")
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private var clear = false
        private val changes = mutableMapOf<String, Any?>()

        private fun change(key: String, value: Any?) = then { changes[key] = value }
        private fun then(block: () -> Unit): SharedPreferences.Editor {
            block()
            return this
        }

        override fun putString(key: String, value: String?) = change(key, value)
        override fun putInt(key: String, value: Int) = change(key, value)
        override fun putLong(key: String, value: Long) = change(key, value)
        override fun putFloat(key: String, value: Float) = change(key, value)
        override fun putBoolean(key: String, value: Boolean) = change(key, value)
        override fun putStringSet(key: String, value: Set<String>?) = change(key, value)
        override fun remove(key: String) = change(key, null)
        override fun clear() = then { clear = true }
        override fun apply() {
            commit()
        }

        override fun commit(): Boolean {
            if (clear) values.clear()
            changes.forEach { (key, value) -> if (value == null) values -= key else values[key] = value }
            return true
        }
    }
}

/** A context that only knows preferences. */
class FakePreferencesContext {
    private val files = mutableMapOf<String, FakePreferences>()

    fun file(name: String): FakePreferences = files.getOrPut(name) { FakePreferences() }

    val context: Context = Mockito.mock(Context::class.java).also { context ->
        Mockito.`when`(context.getSharedPreferences(anyString(), anyInt()))
            .thenAnswer { file(it.getArgument(0)) }
    }
}
