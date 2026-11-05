package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.Medication
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/** A refill is due "soon" when this many days or fewer are left. */
private const val REFILL_SOON_DAYS = 7

/**
 * Works out the last day the patient's supply covers: [today] plus the number of whole days
 * that [quantityOnHand] lasts at [doseAmount] taken [dosesPerDay] times a day.
 *
 * Partial days are dropped (floor), so the date is never later than the day the supply
 * really runs out. For example 10 tablets at 2 tablets twice a day last 2 days, not 2.5.
 *
 * @return null when [quantityOnHand] is unknown, or when the daily use is not above zero and
 * so no date can be worked out.
 */
fun refillDate(
    quantityOnHand: Double?,
    doseAmount: Double,
    dosesPerDay: Int,
    today: LocalDate,
): LocalDate? {
    if (quantityOnHand == null) return null
    val dailyUse = doseAmount * dosesPerDay
    if (dailyUse <= 0.0) return null
    val daysLeft = floor(quantityOnHand / dailyUse).toLong()
    return today.plusDays(daysLeft)
}

/** [refillDate] for [medication]'s quantity on hand and dose, counted from [today]. */
fun refillDate(medication: Medication, today: LocalDate): LocalDate? =
    refillDate(
        quantityOnHand = medication.quantityOnHand,
        doseAmount = medication.doseAmount,
        dosesPerDay = medication.dosesPerDay,
        today = today,
    )

/**
 * True when [refillDate] is 7 days or fewer after [today], including dates that have
 * already passed.
 */
fun needsRefillSoon(refillDate: LocalDate, today: LocalDate): Boolean =
    ChronoUnit.DAYS.between(today, refillDate) <= REFILL_SOON_DAYS
