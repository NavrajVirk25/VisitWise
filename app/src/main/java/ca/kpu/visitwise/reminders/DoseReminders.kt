package ca.kpu.visitwise.reminders

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.medications.DOSE_GRACE_PERIOD
import ca.kpu.visitwise.medications.DoseKey
import ca.kpu.visitwise.medications.isPastDue
import ca.kpu.visitwise.medications.scheduledDosesFor
import java.time.Instant
import java.time.ZoneId

/**
 * How many days ahead, counting the first one, to look for a dose to remind about. Every
 * medicine is taken every day, so a week is plenty even when the next few doses are already
 * logged.
 */
private const val DAYS_TO_SEARCH = 7L

/**
 * One reminder: the moment it goes off and the medicines due then, sorted by name. Each
 * medicine gets its own notification.
 */
data class DoseReminder(val scheduledAt: Instant, val medications: List<Medication>)

/**
 * What one run of the reminder job should do.
 *
 * @property show The reminder to show now, or null when there is nothing to show.
 * @property next The reminder to wait for after this one, or null when no dose is coming.
 */
data class ReminderPlan(val show: DoseReminder?, val next: DoseReminder?)

/**
 * The first moment after [after] when a dose of [medications] is due and not yet logged as
 * taken or skipped, with every medicine due at that moment.
 *
 * Dose times are read in [zone], and a medicine's doses only start on its start date and after
 * it was added to the app, the same as on Home (see [scheduledDosesFor]). A MISSED log does
 * not count as logged, the same as on Home.
 *
 * @return null when no medicine has a dose coming, for example when the list is empty.
 */
fun nextDoseReminder(
    medications: List<Medication>,
    logs: List<DoseLog>,
    after: Instant,
    zone: ZoneId,
): DoseReminder? {
    val firstDay = after.atZone(zone).toLocalDate()
    val logged = loggedDoses(logs)
    val upcoming = medications.flatMap { medication ->
        // A medicine that starts next month has no doses before then, so the search starts there.
        val startDay = maxOf(firstDay, medication.startDate)
        (0 until DAYS_TO_SEARCH)
            .flatMap { day -> scheduledDosesFor(medication, startDay.plusDays(day), zone) }
            .filter { it.isAfter(after) && DoseKey(medication.id, it) !in logged }
            .map { scheduledAt -> medication to scheduledAt }
    }
    val earliest = upcoming.minOfOrNull { (_, scheduledAt) -> scheduledAt } ?: return null
    return reminderAt(earliest, upcoming)
}

/**
 * The medicines from [medications] due exactly at [scheduledAt] and not yet logged as taken or
 * skipped, or null when there are none. The reminder job uses this when it wakes up, so a dose
 * logged early, or a medicine stopped or deleted since, gets no notification.
 */
fun doseReminderAt(
    medications: List<Medication>,
    logs: List<DoseLog>,
    scheduledAt: Instant,
    zone: ZoneId,
): DoseReminder? {
    val day = scheduledAt.atZone(zone).toLocalDate()
    val logged = loggedDoses(logs)
    val due = medications
        .filter { scheduledAt in scheduledDosesFor(it, day, zone) && DoseKey(it.id, scheduledAt) !in logged }
        .map { it to scheduledAt }
    return if (due.isEmpty()) null else reminderAt(scheduledAt, due)
}

/**
 * Decides what one run of the reminder job does at [now].
 *
 * [remindAt] is the dose time the run was set for, or null when the run only plans the next
 * reminder (after the switch is turned on or a medicine changes).
 * - On time, or late but within [DOSE_GRACE_PERIOD]: it shows the doses due at [remindAt].
 * - More than the grace period late (the phone was off): it shows nothing, because Home already
 *   shows that dose as missed, and a "Time for" notification would be wrong.
 * - Early (the phone's clock was changed): it shows nothing and waits for [remindAt] again.
 *
 * The next reminder is searched from [remindAt], so two dose times a minute apart both get one
 * even if the first run was a little late. It never goes back further than the grace period,
 * so a phone that was off for a day does not catch up on every dose it missed.
 */
fun planReminders(
    medications: List<Medication>,
    logs: List<DoseLog>,
    remindAt: Instant?,
    now: Instant,
    zone: ZoneId,
): ReminderPlan {
    if (remindAt == null || remindAt.isAfter(now)) {
        return ReminderPlan(show = null, next = nextDoseReminder(medications, logs, now, zone))
    }
    val show = if (isPastDue(remindAt, now)) null else doseReminderAt(medications, logs, remindAt, zone)
    val searchFrom = maxOf(remindAt, now.minus(DOSE_GRACE_PERIOD))
    return ReminderPlan(show = show, next = nextDoseReminder(medications, logs, searchFrom, zone))
}

/** Each dose logged as taken or skipped. */
private fun loggedDoses(logs: List<DoseLog>): Set<DoseKey> =
    logs.filter { it.status == DoseStatus.TAKEN || it.status == DoseStatus.SKIPPED }
        .mapTo(HashSet()) { DoseKey(it.medicationId, it.scheduledAt) }

/** The reminder at [scheduledAt], from the (medication, dose time) pairs in [doses]. */
private fun reminderAt(scheduledAt: Instant, doses: List<Pair<Medication, Instant>>): DoseReminder =
    DoseReminder(
        scheduledAt = scheduledAt,
        medications = doses
            .filter { (_, time) -> time == scheduledAt }
            .map { (medication, _) -> medication }
            .sortedBy { it.name.lowercase() },
    )
