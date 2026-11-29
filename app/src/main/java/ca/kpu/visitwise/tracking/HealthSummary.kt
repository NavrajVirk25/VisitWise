package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import java.time.Duration
import java.time.Instant

/** Length of the window the summary averages and counts over. */
private val SUMMARY_WINDOW: Duration = Duration.ofDays(7)

/**
 * Orders entries oldest to newest. The form saves times to the minute, so two entries logged in
 * the same minute tie on time; the one saved later has the higher ID and counts as newer.
 */
internal val NEWEST_LAST: Comparator<HealthEntry> = compareBy({ it.recordedAt }, { it.id })

/**
 * An average over the summary window.
 *
 * @property value Average of the main number: systolic for blood pressure, severity for a
 * symptom, otherwise the reading itself.
 * @property secondaryValue Average diastolic for blood pressure; null for every other type.
 */
data class HealthAverage(
    val value: Double,
    val secondaryValue: Double? = null,
)

/**
 * The summary card for one type of entry.
 *
 * @property latest The most recent entry of any age, or null when there are none.
 * @property average Average over the last 7 days, or null when there are no entries in them.
 * @property countLast7Days Entries recorded in the last 7 days.
 * @property flaggedLast7Days Of those, the entries [flagFor] marks as not normal.
 */
data class HealthSummary(
    val latest: HealthEntry?,
    val average: HealthAverage?,
    val countLast7Days: Int,
    val flaggedLast7Days: Int,
)

/**
 * Summarizes the entries of [type] in [entries] (other types are ignored).
 *
 * "The last 7 days" is the 7 × 24 hours up to and including [now], so the window moves
 * smoothly instead of jumping at midnight, and does not depend on the time zone.
 */
fun summarize(entries: List<HealthEntry>, type: HealthEntryType, now: Instant): HealthSummary {
    val ofType = entries.filter { it.type == type }
    val windowStart = now.minus(SUMMARY_WINDOW)
    val recent = ofType.filter { !it.recordedAt.isBefore(windowStart) && !it.recordedAt.isAfter(now) }
    return HealthSummary(
        latest = ofType.maxWithOrNull(NEWEST_LAST),
        average = averageOf(recent, type),
        countLast7Days = recent.size,
        flaggedLast7Days = recent.count { flagFor(it) != HealthFlag.NORMAL },
    )
}

/**
 * Averages [entries], or returns null when none has the number to average. Blood pressure
 * averages systolic and diastolic separately, as a doctor reads them.
 */
private fun averageOf(entries: List<HealthEntry>, type: HealthEntryType): HealthAverage? {
    val mainValues = entries.mapNotNull { mainValueOf(it) }
    if (mainValues.isEmpty()) return null
    val secondary = if (type == HealthEntryType.BLOOD_PRESSURE) {
        entries.mapNotNull { it.secondaryValue }.takeIf { it.isNotEmpty() }?.average()
    } else {
        null
    }
    return HealthAverage(mainValues.average(), secondary)
}

/** The number averaged for [entry]: its severity for a symptom, its reading otherwise. */
private fun mainValueOf(entry: HealthEntry): Double? =
    if (entry.type == HealthEntryType.SYMPTOM) entry.severity?.toDouble() else entry.value
