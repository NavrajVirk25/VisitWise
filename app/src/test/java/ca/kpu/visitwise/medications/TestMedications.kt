package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.Medication
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Morning and evening dose times used by most tests. */
val MORNING_AND_EVENING: List<LocalTime> = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0))

/**
 * A medication taken 1 tablet at a time; tests only pass the fields they care about.
 *
 * [createdAt] defaults to 0 (1970), like a row from database version 1, so only [startDate]
 * limits its doses. Tests about the creation time pass a real one.
 */
fun testMedication(
    name: String,
    startDate: LocalDate,
    id: Long = 0,
    doseTimes: List<LocalTime> = MORNING_AND_EVENING,
    quantityOnHand: Double? = null,
    createdAt: Instant = Instant.EPOCH,
): Medication = Medication(
    id = id,
    name = name,
    doseAmount = 1.0,
    doseUnit = DoseUnit.TABLET.storageKey,
    dosesPerDay = doseTimes.size,
    doseTimes = doseTimes,
    quantityOnHand = quantityOnHand,
    startDate = startDate,
    createdAt = createdAt,
)

/** A log for [medication]'s dose due at [scheduledAt]. */
fun testLog(medication: Medication, scheduledAt: Instant, status: DoseStatus): DoseLog =
    DoseLog(
        medicationId = medication.id,
        scheduledAt = scheduledAt,
        takenAt = if (status == DoseStatus.TAKEN) scheduledAt else null,
        status = status,
    )
