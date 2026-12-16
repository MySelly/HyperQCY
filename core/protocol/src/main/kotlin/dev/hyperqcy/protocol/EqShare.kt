package dev.hyperqcy.protocol

import dev.hyperqcy.protocol.autoeq.AutoEqFilterType
import kotlin.math.roundToInt

/** Which equaliser shape a shared curve came from. */
enum class EqShareKind { PARAMETRIC, GRAPHIC }

/** One band of a shared equaliser curve, in the same units the headset carries. */
data class SharedEqBand(
    val frequencyHz: Int,
    val gainCentiDb: Int,
    val qHundredths: Int = 100,
    val type: Int = 2,
)

/**
 * A portable equaliser curve for sharing between HyperQCY users.
 *
 * Only the equaliser itself is included — no noise mode, button, game or other headset
 * settings. [model] is a display label only; the importer fits the curve to whatever
 * equaliser its own headset reports.
 */
data class SharedEq(
    val model: String? = null,
    val kind: EqShareKind = EqShareKind.PARAMETRIC,
    val masterGainCentiDb: Int = 0,
    val bands: List<SharedEqBand>,
) {
    init {
        require(bands.isNotEmpty()) { "a shared equaliser needs at least one band" }
    }

    /** The curve as a response model, so it can be resampled for a different headset. */
    fun asCurve(name: String = "Shared EQ"): EqPresetCurve = EqPresetCurve(
        name = name,
        bands = bands.map { band ->
            EqCurveBand(
                frequencyHz = band.frequencyHz,
                gainDb = band.gainCentiDb / 100f,
                q = (band.qHundredths / 100f).takeIf { it > 0f } ?: 1f,
                type = filterType(band.type),
            )
        },
        masterGainDb = masterGainCentiDb / 100.0,
        parametric = kind == EqShareKind.PARAMETRIC,
    )

    /** Bands for a parametric headset, either exact or as a ten-band graphic approximation. */
    fun parametricBands(limitCentiDb: Int = 1_270): List<EqBand> =
        if (kind == EqShareKind.PARAMETRIC) {
            bands.map { band ->
                EqBand(
                    frequencyHz = band.frequencyHz,
                    gainCentiDb = band.gainCentiDb.coerceIn(-limitCentiDb, limitCentiDb),
                    qHundredths = band.qHundredths.coerceIn(10, 2_000),
                    type = band.type,
                )
            }
        } else {
            val curve = asCurve()
            ClassicEqualizer.BAND_FREQUENCIES_HZ.map { hz ->
                EqBand(
                    frequencyHz = hz,
                    gainCentiDb = (curve.responseDb(hz.toDouble()) * 100)
                        .roundToInt()
                        .coerceIn(-limitCentiDb, limitCentiDb),
                    qHundredths = 141,
                    type = WirePeaking,
                )
            }
        }

    /** Ten integer dB gains for the SDK graphic equaliser, shifted down if it exceeds the limit. */
    fun classicGains(limitDb: Int = ClassicEqualizer.GAIN_LIMIT_DB): List<Int> {
        val curve = asCurve()
        val raw = ClassicEqualizer.BAND_FREQUENCIES_HZ.map { curve.responseDb(it.toDouble()) }
        val peak = raw.maxOrNull() ?: 0.0
        val shift = (peak - limitDb).coerceAtLeast(0.0)
        return raw.map { (it - shift).roundToInt().coerceIn(-limitDb, limitDb) }
    }

    companion object {
        private const val WirePeaking = 2

        fun fromCurve(curve: EqPresetCurve, model: String? = null): SharedEq = SharedEq(
            model = model?.let(::cleanModel),
            kind = if (curve.parametric) EqShareKind.PARAMETRIC else EqShareKind.GRAPHIC,
            masterGainCentiDb = if (curve.parametric) {
                (curve.masterGainDb * 100).roundToInt().coerceIn(-1_270, 1_270)
            } else {
                0
            },
            bands = curve.bands.map { band ->
                SharedEqBand(
                    frequencyHz = band.frequencyHz,
                    gainCentiDb = (band.gainDb * 100).roundToInt().coerceIn(-2_400, 2_400),
                    qHundredths = (band.q * 100).roundToInt().coerceIn(10, 2_000),
                    type = wireType(band.type),
                )
            },
        )

        fun fromEqSettings(eq: EqSettings, model: String? = null): SharedEq = SharedEq(
            model = model?.let(::cleanModel),
            kind = EqShareKind.PARAMETRIC,
            masterGainCentiDb = eq.masterGainCentiDb.coerceIn(-1_270, 1_270),
            bands = eq.bands.map { band ->
                SharedEqBand(
                    frequencyHz = band.frequencyHz,
                    gainCentiDb = band.gainCentiDb,
                    qHundredths = band.qHundredths,
                    type = band.type,
                )
            },
        )

        fun fromClassicGains(gains: List<Int>, model: String? = null): SharedEq {
            require(gains.size == ClassicEqualizer.BAND_COUNT) {
                "a classic equaliser has ${ClassicEqualizer.BAND_COUNT} bands, got ${gains.size}"
            }
            return SharedEq(
                model = model?.let(::cleanModel),
                kind = EqShareKind.GRAPHIC,
                masterGainCentiDb = 0,
                bands = ClassicEqualizer.BAND_FREQUENCIES_HZ.mapIndexed { index, hz ->
                    SharedEqBand(
                        frequencyHz = hz,
                        gainCentiDb = gains[index].coerceIn(
                            -ClassicEqualizer.GAIN_LIMIT_DB,
                            ClassicEqualizer.GAIN_LIMIT_DB,
                        ) * 100,
                        qHundredths = 141,
                        type = WirePeaking,
                    )
                },
            )
        }

        private fun cleanModel(model: String?): String? = model
            ?.take(40)
            ?.filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        private fun filterType(type: Int): AutoEqFilterType = when (type and 0xFF) {
            0 -> AutoEqFilterType.HIGH_PASS
            1 -> AutoEqFilterType.LOW_PASS
            3 -> AutoEqFilterType.HIGH_SHELF
            4 -> AutoEqFilterType.LOW_SHELF
            else -> AutoEqFilterType.PEAKING
        }

        private fun wireType(type: AutoEqFilterType): Int = when (type) {
            AutoEqFilterType.HIGH_PASS -> 0
            AutoEqFilterType.LOW_PASS -> 1
            AutoEqFilterType.PEAKING -> WirePeaking
            AutoEqFilterType.HIGH_SHELF -> 3
            AutoEqFilterType.LOW_SHELF -> 4
        }
    }
}

/**
 * Text codec for [SharedEq].
 *
 * Uses a `HQE1-` URL-safe Base64 payload, like the appearance code, so it survives chat
 * apps. The digit is the format version; older builds ignore codes they do not recognise.
 */
object EqShareCode {
    private const val PREFIX = "HQE1-"
    private val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
    private val decoder = java.util.Base64.getUrlDecoder()
    private val Pattern = Regex("""HQE1-[A-Za-z0-9_-]+""")

    fun looksLike(text: String): Boolean = Pattern.containsMatchIn(text)

    fun export(shared: SharedEq): String {
        val lines = buildList {
            add("v=1")
            shared.model?.takeIf { it.isNotBlank() }?.let { add("m=$it") }
            add("t=" + if (shared.kind == EqShareKind.PARAMETRIC) "p" else "g")
            add("g=${shared.masterGainCentiDb}")
            for (band in shared.bands) {
                add(
                    "b=${band.frequencyHz},${band.gainCentiDb}," +
                        "${band.qHundredths},${band.type and 0xFF}",
                )
            }
        }
        return PREFIX + encoder.encodeToString(lines.joinToString("\n").toByteArray())
    }

    /** Parses the first valid code in [text], or null when there is none. */
    fun parse(text: String): SharedEq? {
        val match = Pattern.find(text)?.value ?: return null
        val encoded = match.removePrefix(PREFIX)
        if (encoded.length > 8_192) return null
        val body = runCatching {
            String(decoder.decode(encoded), Charsets.UTF_8)
        }.getOrNull() ?: return null
        val fields = body.lineSequence()
            .mapNotNull { line ->
                val separator = line.indexOf('=')
                if (separator <= 0) null else line.substring(0, separator) to line.substring(separator + 1)
            }
            .toList()
        val kind = when (fields.firstOrNull { it.first == "t" }?.second) {
            "p" -> EqShareKind.PARAMETRIC
            "g" -> EqShareKind.GRAPHIC
            else -> return null
        }
        val model = fields.firstOrNull { it.first == "m" }?.second
            ?.takeIf { it.length <= 40 && it.all { ch -> ch.isLetterOrDigit() || ch == ' ' || ch == '-' || ch == '_' } }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val master = fields.firstOrNull { it.first == "g" }?.second?.toIntOrNull() ?: 0
        val bands = fields.filter { it.first == "b" }.mapNotNull { (_, value) ->
            val parts = value.split(',')
            if (parts.size != 4) return@mapNotNull null
            val frequencyHz = parts[0].toIntOrNull() ?: return@mapNotNull null
            val gainCentiDb = parts[1].toIntOrNull() ?: return@mapNotNull null
            val qHundredths = parts[2].toIntOrNull() ?: return@mapNotNull null
            val type = parts[3].toIntOrNull()?.takeIf { it in 0..4 || it == 0xFF } ?: return@mapNotNull null
            if (frequencyHz !in 20..24_000) return@mapNotNull null
            if (gainCentiDb !in -2_400..2_400) return@mapNotNull null
            if (qHundredths !in 10..2_000) return@mapNotNull null
            SharedEqBand(frequencyHz, gainCentiDb, qHundredths, type)
        }
        if (bands.isEmpty() || bands.size > 16) return null
        return SharedEq(
            model = model,
            kind = kind,
            masterGainCentiDb = master.coerceIn(-1_270, 1_270),
            bands = bands,
        )
    }
}
