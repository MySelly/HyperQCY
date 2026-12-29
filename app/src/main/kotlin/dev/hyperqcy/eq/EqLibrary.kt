package dev.hyperqcy.eq

import android.content.Context
import dev.hyperqcy.protocol.EqShareCode
import dev.hyperqcy.protocol.SharedEq
import java.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An equaliser curve the user saved under a name of their own. */
data class NamedCurve(val name: String, val shared: SharedEq)

/**
 * The user's own equaliser curves, for every headset.
 *
 * A curve is stored in the same form it is shared in, so one saved on a parametric headset can
 * be applied to a graphic one: it is converted when it is written, never when it is saved.
 */
class EqLibrary(context: Context) {

    private val prefs = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    private val _curves = MutableStateFlow(load())
    val curves: StateFlow<List<NamedCurve>> = _curves.asStateFlow()

    fun find(name: String): NamedCurve? =
        _curves.value.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** Saves [shared] as [name], replacing a curve of that name in place. */
    fun save(name: String, shared: SharedEq) {
        val clean = cleanCurveName(name)
        if (clean.isEmpty()) return
        val curve = NamedCurve(clean, shared)
        val current = _curves.value
        val index = current.indexOfFirst { it.name.equals(clean, ignoreCase = true) }
        store(
            if (index >= 0) {
                current.toMutableList().also { it[index] = curve }
            } else {
                (current + curve).takeLast(MAX_CURVES)
            },
        )
    }

    fun delete(name: String) {
        store(_curves.value.filterNot { it.name.equals(name, ignoreCase = true) })
    }

    /** Reads the stored curves again after a backup was restored. */
    fun reload() {
        _curves.value = load()
    }

    private fun load(): List<NamedCurve> =
        NamedCurveCodec.decode(prefs.getString(KEY_CURVES, null).orEmpty())

    private fun store(curves: List<NamedCurve>) {
        prefs.edit().putString(KEY_CURVES, NamedCurveCodec.encode(curves)).apply()
        _curves.value = curves
    }

    companion object {
        const val PREFERENCES = "eq_library"
        const val KEY_CURVES = "curves"
        const val MAX_CURVES = 50
    }
}

internal const val MAX_CURVE_NAME = 40

/** One line, without surrounding space and short enough for a list row. */
internal fun cleanCurveName(name: String): String =
    name.replace(Regex("\\s+"), " ").trim().take(MAX_CURVE_NAME).trim()

/** One curve per line: the name in Base64, a space, and the curve's share code. */
internal object NamedCurveCodec {

    fun encode(curves: List<NamedCurve>): String = curves.joinToString("\n") { curve ->
        val name = Base64.getUrlEncoder().withoutPadding().encodeToString(curve.name.toByteArray())
        "$name ${EqShareCode.export(curve.shared)}"
    }

    /** Leaves out lines that do not parse, so one bad entry does not lose the others. */
    fun decode(text: String): List<NamedCurve> = text.lineSequence().mapNotNull { line ->
        val name = runCatching {
            String(Base64.getUrlDecoder().decode(line.substringBefore(' ')))
        }.getOrNull()?.let(::cleanCurveName)
        val shared = EqShareCode.parse(line.substringAfter(' ', ""))
        if (name.isNullOrEmpty() || shared == null) null else NamedCurve(name, shared)
    }.distinctBy { it.name.lowercase() }.take(EqLibrary.MAX_CURVES).toList()
}
