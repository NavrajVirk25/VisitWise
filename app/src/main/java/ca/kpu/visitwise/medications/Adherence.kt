package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.Medication
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** Multiplier that turns a fraction (0.0 to 1.0) into a percent. */
private const val PERCENT = 100.0

/**
 * The share of [medications]' doses that were taken, as a whole percent (0 to 100).
 *
 * Only doses scheduled from [from] (included) that are already past due at [now] are counted:
 * a dose counts once its grace period ([DOSE_GRACE_PERIOD]) is over, so doses later today, or
 * due right now, do not lower the score before the patient had a chance to take them.
 * A skipped dose counts as not taken, the same as a missed one.
 *
 * Pass one medication to get that medication's adherence, or all of them for the overall score.
 *
 * @return null when no dose was due yet in that time, because 0% would wrongly suggest
 * every dose was missed.
 */
fun adherencePercent(
    medications: List<Medication>,
    logs: List<DoseLog>,
    from: Instant,
    now: Instant,
    zone: ZoneId,
): Int? {
    val dueDoses = dueDoses(medications, from, now, zone)
    if (dueDoses.isEmpty()) return null
    val logsByDose = logsByDose(logs)
    val takenCount = dueDoses.count { logsByDose[it]?.status == DoseStatus.TAKEN }
    return (takenCount * PERCENT / dueDoses.size).roundToInt()
}

/** Every dose of [medications] scheduled from [from] that is already past due at [now]. */
private fun dueDoses(
    medications: List<Medication>,
    from: Instant,
    now: Instant,
    zone: ZoneId,
): List<DoseKey> {
    val lastDate = now.atZone(zone).toLocalDate()
    val dueDoses = mutableListOf<DoseKey>()
    var date = from.atZone(zone).toLocalDate()
    while (!date.isAfter(lastDate)) {
        for (medication in medications) {
            scheduledDosesFor(medication, date, zone)
                // The first day may start part-way through, so doses before [from] are left out.
                .filter { !it.isBefore(from) && isPastDue(it, now) }
                .mapTo(dueDoses) { DoseKey(medication.id, it) }
        }
        date = date.plusDays(1)
    }
    return dueDoses
}
