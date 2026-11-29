package ca.kpu.visitwise.tracking

import androidx.annotation.StringRes
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** How many days the trend chart covers, up to now. */
const val TREND_WINDOW_DAYS = 30L

/** A chart needs two readings to draw a line between them and to say which way it goes. */
private const val MIN_READINGS_FOR_TREND = 2

/**
 * How far the scale reaches above and below a flat line with no usual range (weight that never
 * changed), so the line sits in the middle instead of on the edge.
 */
private const val FLAT_SCALE_PADDING = 1.0

/** One reading on the chart: [x] is days since the start of the window, [y] the value. */
data class ChartPoint(
    val x: Double,
    val y: Double,
)

/** The usual range from [ReferenceRanges], shaded behind the line, from [low] to [high]. */
data class ChartBand(
    val low: Double,
    val high: Double,
)

/** Which way readings went from the first to the last in the window. */
enum class TrendDirection {
    RISING,
    FALLING,
    STEADY,
}

/**
 * The trend in words, for the chart's screen-reader description.
 *
 * @property first The oldest reading in the window.
 * @property last The newest reading in the window.
 * @property days Calendar days from [first] to [last]; 0 when both are on the same day.
 */
data class Trend(
    val direction: TrendDirection,
    val first: HealthEntry,
    val last: HealthEntry,
    val days: Long,
)

/**
 * Everything the trend chart draws for one type over the last [TREND_WINDOW_DAYS] days.
 *
 * @property windowStart Start of the window; [ChartPoint.x] counts days from here.
 * @property windowEnd End of the window (now).
 * @property main The main number of each reading, oldest first: systolic for blood pressure.
 * @property secondary Diastolic for blood pressure, oldest first; empty for every other type.
 * @property bands The usual ranges, shaded behind the lines; empty for weight, which has none.
 * @property minY Bottom of the scale: the lowest reading or band edge.
 * @property maxY Top of the scale: the highest reading or band edge.
 * @property trend Which way the readings went, or null when there are fewer than two in the
 * window; the screen then shows a short message instead of the chart.
 */
data class TrendChart(
    val type: HealthEntryType,
    val windowStart: Instant,
    val windowEnd: Instant,
    val main: List<ChartPoint>,
    val secondary: List<ChartPoint>,
    val bands: List<ChartBand>,
    val minY: Double,
    val maxY: Double,
    val trend: Trend?,
) {
    /** Length of the x axis in days. */
    val windowDays: Double get() = TREND_WINDOW_DAYS.toDouble()
}

/**
 * Builds the [TrendChart] for the entries of [type] in [entries] (other types are ignored).
 *
 * Like [summarize], the window is the last 30 × 24 hours up to and including [now], so it does
 * not jump at midnight. [zone] is only used to count calendar days for [Trend.days], since a
 * person says "over 3 days" by the dates on the calendar, not by hours.
 *
 * @return null for symptoms, which are words and severities rather than a measured value.
 */
fun trendChart(entries: List<HealthEntry>, type: HealthEntryType, now: Instant, zone: ZoneId): TrendChart? {
    if (type == HealthEntryType.SYMPTOM) return null
    val windowStart = now.minus(Duration.ofDays(TREND_WINDOW_DAYS))
    val readings = entries
        .filter { it.type == type && it.value != null }
        .filter { !it.recordedAt.isBefore(windowStart) && !it.recordedAt.isAfter(now) }
        .sortedWith(NEWEST_LAST)
    val main = readings.mapNotNull { entry ->
        entry.value?.let { ChartPoint(daysBetween(windowStart, entry.recordedAt), it) }
    }
    val secondary = readings.mapNotNull { entry ->
        entry.secondaryValue?.let { ChartPoint(daysBetween(windowStart, entry.recordedAt), it) }
    }
    val bands = usualRangesFor(type)
    val (minY, maxY) = scaleFor(main + secondary, bands)
    return TrendChart(
        type = type,
        windowStart = windowStart,
        windowEnd = now,
        main = main,
        secondary = secondary,
        bands = bands,
        minY = minY,
        maxY = maxY,
        trend = trendOf(readings, type, zone),
    )
}

/**
 * The usual ranges for [type], taken from [ReferenceRanges] so the chart agrees with the flags.
 * Blood pressure has one band for each number; they do not overlap (60 to 85, 90 to 135).
 */
fun usualRangesFor(type: HealthEntryType): List<ChartBand> = when (type) {
    HealthEntryType.BLOOD_PRESSURE -> listOf(
        ChartBand(ReferenceRanges.BLOOD_PRESSURE_LOW_SYSTOLIC, ReferenceRanges.BLOOD_PRESSURE_HIGH_SYSTOLIC),
        ChartBand(ReferenceRanges.BLOOD_PRESSURE_LOW_DIASTOLIC, ReferenceRanges.BLOOD_PRESSURE_HIGH_DIASTOLIC),
    )
    HealthEntryType.HEART_RATE -> listOf(ChartBand(ReferenceRanges.HEART_RATE_LOW, ReferenceRanges.HEART_RATE_HIGH))
    HealthEntryType.BLOOD_GLUCOSE ->
        listOf(ChartBand(ReferenceRanges.BLOOD_GLUCOSE_LOW, ReferenceRanges.BLOOD_GLUCOSE_HIGH))
    HealthEntryType.TEMPERATURE ->
        listOf(ChartBand(ReferenceRanges.TEMPERATURE_LOW, ReferenceRanges.TEMPERATURE_FEVER))
    HealthEntryType.WEIGHT, HealthEntryType.SYMPTOM -> emptyList()
}

/**
 * The sentence for [direction]. Rising and falling name both readings; steady names only the
 * latest, since "from 72 to 72" would sound like a mistake, so it takes one argument fewer.
 */
@StringRes
fun trendTextFor(direction: TrendDirection): Int = when (direction) {
    TrendDirection.RISING -> R.string.health_chart_rising
    TrendDirection.FALLING -> R.string.health_chart_falling
    TrendDirection.STEADY -> R.string.health_chart_steady
}

/**
 * The key under the chart, which says in words what each line and the shading mean, so colour
 * is never the only way to read it. Null for weight: one line and no usual range need no key.
 */
@StringRes
fun chartKeyFor(chart: TrendChart): Int? = when {
    chart.type == HealthEntryType.BLOOD_PRESSURE -> R.string.health_chart_key_blood_pressure
    chart.bands.isNotEmpty() -> R.string.health_chart_key_range
    else -> null
}

/**
 * Which way [last] went from [first], compared at the precision the screen shows, so two
 * readings that look the same (77.2 and 77.24 kg) count as steady.
 *
 * Blood pressure goes by systolic, the number doctors usually lead with, and only falls back to
 * diastolic when systolic did not change.
 */
fun trendDirection(first: HealthEntry, last: HealthEntry, type: HealthEntryType): TrendDirection {
    val decimals = textFor(type).decimals
    val mainChange = shownChange(first.value, last.value, decimals)
    val change = if (mainChange == 0) shownChange(first.secondaryValue, last.secondaryValue, decimals) else mainChange
    return when {
        change > 0 -> TrendDirection.RISING
        change < 0 -> TrendDirection.FALLING
        else -> TrendDirection.STEADY
    }
}

/** The [Trend] of [readings] (oldest first), or null when there are fewer than two. */
private fun trendOf(readings: List<HealthEntry>, type: HealthEntryType, zone: ZoneId): Trend? {
    if (readings.size < MIN_READINGS_FOR_TREND) return null
    val first = readings.first()
    val last = readings.last()
    val days = ChronoUnit.DAYS.between(
        first.recordedAt.atZone(zone).toLocalDate(),
        last.recordedAt.atZone(zone).toLocalDate(),
    )
    return Trend(trendDirection(first, last, type), first, last, days)
}

/**
 * The scale from the lowest to the highest of [points] and [bands], so the usual range is always
 * in view and the patient can see how far a reading is from it.
 */
private fun scaleFor(points: List<ChartPoint>, bands: List<ChartBand>): Pair<Double, Double> {
    val values = points.map { it.y } + bands.flatMap { listOf(it.low, it.high) }
    if (values.isEmpty()) return 0.0 to FLAT_SCALE_PADDING
    val low = values.min()
    val high = values.max()
    return if (high > low) low to high else (low - FLAT_SCALE_PADDING) to (high + FLAT_SCALE_PADDING)
}

/** Days from [start] to [instant], with the time of day as a fraction, for the x axis. */
private fun daysBetween(start: Instant, instant: Instant): Double =
    Duration.between(start, instant).toMillis().toDouble() / Duration.ofDays(1).toMillis()

/** -1, 0 or 1: how [to] compares with [from] once both are rounded to [decimals] places. */
private fun shownChange(from: Double?, to: Double?, decimals: Int): Int {
    if (from == null || to == null) return 0
    // HALF_EVEN, as NumberFormat rounds, so "steady" matches the numbers the patient sees.
    return rounded(to, decimals).compareTo(rounded(from, decimals))
}

private fun rounded(value: Double, decimals: Int): BigDecimal =
    BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_EVEN)
