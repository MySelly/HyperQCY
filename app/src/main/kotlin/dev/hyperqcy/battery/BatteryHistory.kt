package dev.hyperqcy.battery

import dev.hyperqcy.protocol.BatteryStatus
import java.io.File
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * The battery at one moment. [connected] is false for the sample that ends a connection, so the
 * time after it is not counted as listening.
 */
data class BatterySample(
    val minute: Long,
    val left: Int,
    val right: Int,
    val case: Int,
    val leftCharging: Boolean,
    val rightCharging: Boolean,
    val connected: Boolean,
) {
    /** Level of the emptier earbud in use, or null while both are charging or unknown. */
    val levelInUse: Int?
        get() = listOfNotNull(
            left.takeIf { it > 0 && !leftCharging },
            right.takeIf { it > 0 && !rightCharging },
        ).minOrNull()

    fun sameLevels(other: BatterySample): Boolean =
        copy(minute = 0, connected = true) == other.copy(minute = 0, connected = true)
}

fun BatteryStatus.toSample(minute: Long, connected: Boolean = true): BatterySample = BatterySample(
    minute = minute,
    left = leftPercent,
    right = if (isAggregate) 0 else rightPercent,
    case = if (hasCase) casePercent else 0,
    leftCharging = leftCharging,
    rightCharging = rightCharging && !isAggregate,
    connected = connected,
)

/** How long a full charge lasted in one month. */
data class MonthlyRuntime(val month: YearMonth, val fullChargeMinutes: Int)

/** What the history says about the battery. A null value means there is not enough data yet. */
data class BatteryInsight(
    val remainingMinutes: Int?,
    val fullChargeMinutes: Int?,
    val months: List<MonthlyRuntime>,
) {
    /**
     * Change of the runtime between the first and the last month, in percent; negative when a
     * charge lasts shorter now. Null until there are two months to compare.
     */
    val changePercent: Int?
        get() {
            val first = months.firstOrNull()?.fullChargeMinutes ?: return null
            val last = months.last().fullChargeMinutes
            return if (months.size < 2 || first == 0) null else (last - first) * 100 / first
        }
}

/**
 * Samples are taken at least this often while connected, so a longer gap means the app was not
 * running and says nothing about the drain.
 */
internal const val SAMPLE_INTERVAL_MINUTES = 15L
private const val MAX_GAP_MINUTES = 20L

/** The current drain is measured over this much recent listening. */
private const val RECENT_MINUTES = 4 * 60L
private const val MIN_RECENT_MINUTES = 30L
private const val MIN_RECENT_DRAIN = 5
private const val MIN_MONTH_MINUTES = 120L
private const val MIN_MONTH_DRAIN = 20

/** The earbuds' drain over some connected time, each side summed by itself. */
private class Drain {
    var minutes = 0L
    private var left = 0
    private var right = 0

    /** Both sides drain together, so the faster one decides, not their sum. */
    val percent get() = maxOf(left, right)

    fun add(from: BatterySample, to: BatterySample) {
        minutes += to.minute - from.minute
        left += drop(from.left, to.left)
        right += drop(from.right, to.right)
    }

    private fun drop(from: Int, to: Int): Int =
        if (from > 0 && to > 0) (from - to).coerceAtLeast(0) else 0

    fun fullChargeMinutes(): Int = (minutes * 100 / percent).toInt()
}

fun batteryInsight(samples: List<BatterySample>, zone: ZoneId = ZoneId.systemDefault()): BatteryInsight {
    // Stretches of listening: connected all the way, and nothing in use was charging.
    val stretches = samples.zipWithNext().filter { (from, to) ->
        from.connected && to.minute > from.minute && to.minute - from.minute <= MAX_GAP_MINUTES &&
            from.levelInUse != null && to.levelInUse != null &&
            from.leftCharging == to.leftCharging && from.rightCharging == to.rightCharging
    }
    val recent = Drain()
    for ((from, to) in stretches.asReversed()) {
        if (recent.minutes >= RECENT_MINUTES) break
        recent.add(from, to)
    }
    val full = recent
        .takeIf { it.minutes >= MIN_RECENT_MINUTES && it.percent >= MIN_RECENT_DRAIN }
        ?.fullChargeMinutes()
    val now = samples.lastOrNull()?.takeIf { it.connected }?.levelInUse
    val months = stretches
        .groupBy { (from, _) ->
            YearMonth.from(Instant.ofEpochSecond(from.minute * 60).atZone(zone))
        }
        .toSortedMap()
        .mapNotNull { (month, pairs) ->
            val drain = Drain().apply { pairs.forEach { (from, to) -> add(from, to) } }
            if (drain.minutes < MIN_MONTH_MINUTES || drain.percent < MIN_MONTH_DRAIN) {
                null
            } else {
                MonthlyRuntime(month, drain.fullChargeMinutes())
            }
        }
    return BatteryInsight(
        remainingMinutes = if (full != null && now != null) full * now / 100 else null,
        fullChargeMinutes = full,
        months = months,
    )
}

/** One text file of samples per headset, oldest first. */
class BatteryHistoryStore(private val directory: File) {

    fun load(headset: String): List<BatterySample> = runCatching {
        file(headset).takeIf { it.exists() }?.readLines()?.mapNotNull(::parse).orEmpty()
    }.getOrDefault(emptyList())

    /** Adds [sample] and returns the history with it, without the entries that are too old. */
    fun append(headset: String, history: List<BatterySample>, sample: BatterySample): List<BatterySample> {
        val next = history + sample
        runCatching {
            directory.mkdirs()
            if (next.size > MAX_SAMPLES) {
                val kept = next.takeLast(KEPT_SAMPLES)
                file(headset).writeText(kept.joinToString("") { format(it) })
                return kept
            }
            file(headset).appendText(format(sample))
        }
        return next
    }

    fun clear(headset: String) {
        runCatching { file(headset).delete() }
    }

    private fun file(headset: String): File =
        File(directory, headset.uppercase().filter { it.isLetterOrDigit() } + ".csv")

    private fun format(s: BatterySample): String =
        "${s.minute},${s.left},${s.right},${s.case},${bit(s.leftCharging)}," +
            "${bit(s.rightCharging)},${bit(s.connected)}\n"

    private fun bit(value: Boolean): Int = if (value) 1 else 0

    private fun parse(line: String): BatterySample? {
        val fields = line.split(',').map { it.toLongOrNull() ?: return null }
        if (fields.size != 7) return null
        return BatterySample(
            minute = fields[0],
            left = fields[1].toInt(),
            right = fields[2].toInt(),
            case = fields[3].toInt(),
            leftCharging = fields[4] == 1L,
            rightCharging = fields[5] == 1L,
            connected = fields[6] == 1L,
        )
    }

    private companion object {
        /** About a year of daily use. */
        const val MAX_SAMPLES = 8_000
        const val KEPT_SAMPLES = 7_000
    }
}

/** One point of the level chart. */
data class LevelPoint(val minute: Long, val level: Int)

/**
 * The level in use since [since], as one line for each stretch without a gap: the time the
 * headset was away or charging is left open instead of being drawn as a slow drain.
 */
fun levelLines(samples: List<BatterySample>, since: Long): List<List<LevelPoint>> {
    val lines = mutableListOf<MutableList<LevelPoint>>()
    var open = false
    var lastMinute = 0L
    for (sample in samples) {
        val level = sample.levelInUse
        if (sample.minute < since || level == null) {
            open = false
            continue
        }
        if (!open || sample.minute - lastMinute > MAX_GAP_MINUTES) lines += mutableListOf<LevelPoint>()
        lines.last() += LevelPoint(sample.minute, level)
        lastMinute = sample.minute
        open = sample.connected
    }
    return lines
}
