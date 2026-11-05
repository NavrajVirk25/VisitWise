package ca.kpu.visitwise.medications

import java.time.Duration
import java.time.LocalTime

/** Fewest doses a day the app accepts. */
const val MIN_DOSES_PER_DAY = 1

/** Most doses a day the app accepts. */
const val MAX_DOSES_PER_DAY = 6

/** Up to this many doses a day fit in a 08:00 to 20:00 waking day. */
private const val MAX_DOSES_IN_STANDARD_DAY = 4

/** Every default schedule starts with a morning dose at this time. */
private val FIRST_DOSE_TIME: LocalTime = LocalTime.of(8, 0)

/** Last dose for 2 to 4 doses a day, so the gaps are 12, 6 and 4 hours. */
private val LAST_DOSE_TIME_STANDARD: LocalTime = LocalTime.of(20, 0)

/** Last dose for 5 or 6 doses a day. Stretched later so the gaps do not get too short. */
private val LAST_DOSE_TIME_FREQUENT: LocalTime = LocalTime.of(22, 0)

/**
 * Suggests a time for each of [dosesPerDay] doses, spread evenly through the waking day.
 *
 * One dose is at 08:00. Two to four doses run from 08:00 to 20:00 (for example 08:00, 14:00,
 * 20:00), and five or six run from 08:00 to 22:00. The user can change any of them afterwards.
 *
 * @throws IllegalArgumentException if [dosesPerDay] is outside [MIN_DOSES_PER_DAY] to
 * [MAX_DOSES_PER_DAY].
 */
fun defaultDoseTimes(dosesPerDay: Int): List<LocalTime> {
    require(dosesPerDay in MIN_DOSES_PER_DAY..MAX_DOSES_PER_DAY) { "dosesPerDay must be 1 to 6" }
    if (dosesPerDay == 1) return listOf(FIRST_DOSE_TIME)

    val lastDoseTime =
        if (dosesPerDay <= MAX_DOSES_IN_STANDARD_DAY) LAST_DOSE_TIME_STANDARD else LAST_DOSE_TIME_FREQUENT
    // n doses have n - 1 equal gaps between the first and the last one.
    val gapMinutes = Duration.between(FIRST_DOSE_TIME, lastDoseTime).toMinutes() / (dosesPerDay - 1)
    return List(dosesPerDay) { index -> FIRST_DOSE_TIME.plusMinutes(gapMinutes * index) }
}
