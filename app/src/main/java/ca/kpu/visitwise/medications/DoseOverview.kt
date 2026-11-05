package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.repository.DoseRecords
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Everything Home and the medication list need about doses at one moment.
 *
 * @property today The date of that moment, used for refill dates.
 * @property medications The active medications.
 * @property todayDoses Today's doses with their states, sorted by time.
 * @property weeklyAdherencePercent Adherence over the last 7 days for all medications, or null
 * when no dose was due yet.
 * @property weeklyAdherenceByMedication The same per medication ID; a value is null when that
 * medication had no dose due yet.
 */
data class DoseOverview(
    val today: LocalDate,
    val medications: List<Medication>,
    val todayDoses: List<TodayDose>,
    val weeklyAdherencePercent: Int?,
    val weeklyAdherenceByMedication: Map<Long, Int?>,
)

/**
 * Builds a [DoseOverview] at [now] from [today]'s records (for the dose list) and the
 * [week]'s records (for adherence), reading dates and dose times in [zone].
 */
fun buildDoseOverview(
    today: DoseRecords,
    week: DoseRecords,
    now: Instant,
    zone: ZoneId,
): DoseOverview {
    val medications = today.medications
    return DoseOverview(
        today = now.atZone(zone).toLocalDate(),
        medications = medications,
        todayDoses = buildTodayDoses(medications, today.logs, now, zone),
        weeklyAdherencePercent = adherencePercent(medications, week.logs, week.from, now, zone),
        weeklyAdherenceByMedication = medications.associate { medication ->
            medication.id to adherencePercent(listOf(medication), week.logs, week.from, now, zone)
        },
    )
}
