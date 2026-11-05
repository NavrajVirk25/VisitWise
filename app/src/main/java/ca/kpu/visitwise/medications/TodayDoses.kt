package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.Medication
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Where one of today's doses stands, as shown to the patient. */
enum class DoseState {
    /** Logged as taken. */
    TAKEN,

    /** Logged as skipped on purpose. */
    SKIPPED,

    /** More than [DOSE_GRACE_PERIOD] has passed since its time and nothing was logged. */
    MISSED,

    /** Its time has come but it is still within [DOSE_GRACE_PERIOD], and nothing was logged. */
    DUE,

    /** Its time has not come yet and nothing was logged. */
    UPCOMING,
}

/**
 * How long after its scheduled time a dose can still be taken before it counts as missed.
 * People rarely take a dose on the exact minute, so without this a dose would show as missed,
 * and lower adherence, a minute after it was due.
 */
val DOSE_GRACE_PERIOD: Duration = Duration.ofMinutes(60)

/**
 * One scheduled dose of [medication] today.
 *
 * @property scheduledAt When the dose is due.
 * @property log What the patient logged for it, or null if nothing was logged yet.
 * @property state Where the dose stands at the moment it was built.
 */
data class TodayDose(
    val medication: Medication,
    val scheduledAt: Instant,
    val log: DoseLog?,
    val state: DoseState,
)

/** Identifies one scheduled dose: which medication and when it is due. */
internal data class DoseKey(val medicationId: Long, val scheduledAt: Instant)

/**
 * True once the grace period after [scheduledAt] has fully passed at [now]. At exactly the end
 * of the grace period the dose is still not past due, so it gets the whole window.
 */
fun isPastDue(scheduledAt: Instant, now: Instant): Boolean =
    scheduledAt.plus(DOSE_GRACE_PERIOD).isBefore(now)

/**
 * The moment each of [medication]'s doses is due on [date], earliest first.
 *
 * Dose times are wall-clock times, so they are read in [zone]: 08:00 in Vancouver is a
 * different instant from 08:00 in Toronto. Duplicate times count once, because the database
 * keeps one log per medication and time.
 *
 * Doses before the medication was added to the app ([Medication.createdAt]) are left out, so a
 * medication added at 3 PM does not start with a missed 8 AM dose.
 *
 * @return An empty list when [date] is before the medication's start date.
 */
fun scheduledDosesFor(medication: Medication, date: LocalDate, zone: ZoneId): List<Instant> {
    if (date.isBefore(medication.startDate)) return emptyList()
    return medication.doseTimes
        .distinct()
        .sorted()
        .map { time -> date.atTime(time).atZone(zone).toInstant() }
        .filter { !it.isBefore(medication.createdAt) }
}

/**
 * Every dose of [medications] due on the day that contains [now] (in [zone]), each paired
 * with its log from [logs] and given a [DoseState]. Sorted by time, then by medication name
 * so doses at the same time keep a steady order.
 *
 * Logs that do not match a scheduled dose (for example from another day) are ignored.
 */
fun buildTodayDoses(
    medications: List<Medication>,
    logs: List<DoseLog>,
    now: Instant,
    zone: ZoneId,
): List<TodayDose> {
    val today = now.atZone(zone).toLocalDate()
    val logsByDose = logsByDose(logs)
    return medications
        .flatMap { medication ->
            scheduledDosesFor(medication, today, zone).map { scheduledAt ->
                val log = logsByDose[DoseKey(medication.id, scheduledAt)]
                TodayDose(medication, scheduledAt, log, doseState(scheduledAt, log, now))
            }
        }
        .sortedWith(compareBy<TodayDose> { it.scheduledAt }.thenBy { it.medication.name.lowercase() })
}

/** Looks up each log by the dose it belongs to. */
internal fun logsByDose(logs: List<DoseLog>): Map<DoseKey, DoseLog> =
    logs.associateBy { DoseKey(it.medicationId, it.scheduledAt) }

/**
 * A logged dose takes its logged status. An unlogged dose is UPCOMING before its time, DUE from
 * its time until the grace period ends, and MISSED after that. A stored MISSED status is
 * treated like no log, so the time decides.
 */
private fun doseState(scheduledAt: Instant, log: DoseLog?, now: Instant): DoseState =
    when (log?.status) {
        DoseStatus.TAKEN -> DoseState.TAKEN
        DoseStatus.SKIPPED -> DoseState.SKIPPED
        DoseStatus.MISSED, null -> unloggedDoseState(scheduledAt, now)
    }

private fun unloggedDoseState(scheduledAt: Instant, now: Instant): DoseState = when {
    isPastDue(scheduledAt, now) -> DoseState.MISSED
    scheduledAt.isAfter(now) -> DoseState.UPCOMING
    else -> DoseState.DUE
}
