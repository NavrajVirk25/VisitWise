package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.medications.adherencePercent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * What has happened since the patient's last completed visit, for the "Since your last visit"
 * card on the prepare screen.
 *
 * @property lastVisitDate Day of the last completed visit.
 * @property daysSinceLastVisit Whole days from that visit to today; 0 if it was today.
 * @property adherencePercent Share of medication doses taken since that visit, or null when no
 * dose was due in that time.
 * @property outOfRangeCounts How many entries of each type were outside the usual range (or
 * rated severe, for symptoms) since that visit. Only types with at least one are included, in
 * the order of [HealthEntryType].
 * @property openFollowUps Follow-ups from any visit that are not done yet.
 */
data class SinceLastVisitSummary(
    val lastVisitDate: LocalDate,
    val daysSinceLastVisit: Long,
    val adherencePercent: Int?,
    val outOfRangeCounts: Map<HealthEntryType, Int>,
    val openFollowUps: List<VisitItem>,
)

/**
 * Builds the [SinceLastVisitSummary] for [lastVisit] at [now], reading dates in [zone].
 *
 * The period starts at the beginning of the visit's day, so readings and doses from later on
 * that day count too. Adherence reuses [adherencePercent] and out-of-range readings reuse
 * [flagFor], so this card always agrees with the medication and health log screens.
 *
 * @param medications The medications to score; adherence only counts each one from its own
 * start date.
 * @param doseLogs Dose logs from at least the start of the period.
 * @param healthEntries Health entries from at least the start of the period; earlier ones are
 * ignored.
 * @return null when there is no completed visit yet, since there is nothing to compare with.
 */
fun sinceLastVisitSummary(
    lastVisit: Visit?,
    medications: List<Medication>,
    doseLogs: List<DoseLog>,
    healthEntries: List<HealthEntry>,
    openFollowUps: List<VisitItem>,
    now: Instant,
    zone: ZoneId,
): SinceLastVisitSummary? {
    if (lastVisit == null) return null
    val periodStart = sinceLastVisitStart(lastVisit.date, zone)
    val today = now.atZone(zone).toLocalDate()
    return SinceLastVisitSummary(
        lastVisitDate = lastVisit.date,
        // A visit dated after today should not happen, but would otherwise show a negative count.
        daysSinceLastVisit = ChronoUnit.DAYS.between(lastVisit.date, today).coerceAtLeast(0),
        adherencePercent = adherencePercent(medications, doseLogs, periodStart, now, zone),
        outOfRangeCounts = outOfRangeCounts(healthEntries, periodStart),
        openFollowUps = openFollowUps,
    )
}

/**
 * Where the "since your last visit" period starts: the beginning of [lastVisitDate] in [zone].
 * Shared with the code that loads the data, so both use the same period.
 */
fun sinceLastVisitStart(lastVisitDate: LocalDate, zone: ZoneId): Instant = lastVisitDate.atStartOfDay(zone).toInstant()

/** Counts the flagged entries of each type recorded at or after [from]. */
private fun outOfRangeCounts(entries: List<HealthEntry>, from: Instant): Map<HealthEntryType, Int> {
    val flagged = entries.filter { !it.recordedAt.isBefore(from) && flagFor(it) != HealthFlag.NORMAL }
    val countsByType = flagged.groupingBy { it.type }.eachCount()
    // Rebuilt in enum order so the card always lists the types in the same order.
    return HealthEntryType.entries
        .filter { it in countsByType }
        .associateWith { countsByType.getValue(it) }
}
