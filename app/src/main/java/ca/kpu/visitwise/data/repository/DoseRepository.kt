package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseLogDao
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.local.MedicationDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/**
 * The active medications together with their dose logs for one stretch of time.
 *
 * @property from Start of the stretch (included).
 * @property until End of the stretch (not included).
 */
data class DoseRecords(
    val from: Instant,
    val until: Instant,
    val medications: List<Medication>,
    val logs: List<DoseLog>,
)

/**
 * The one place ViewModels go to read and log doses.
 *
 * @param medicationDao Room access to the `medications` table.
 * @param doseLogDao Room access to the `dose_logs` table.
 * @param clock Source of the current time for "taken at" and of the time zone that decides
 * where a day starts; tests pass a fixed clock.
 */
class DoseRepository(
    private val medicationDao: MedicationDao,
    private val doseLogDao: DoseLogDao,
    private val clock: Clock,
) {

    /** Active medications and the logs for the day that contains [now]. Emits after every change. */
    fun observeToday(now: Instant): Flow<DoseRecords> {
        val today = today(now)
        return observeRecords(startOf(today), startOf(today.plusDays(1)))
    }

    /**
     * Active medications and the logs for the 7 days ending with the day that contains [now]:
     * today plus the 6 days before it. Emits after every change.
     */
    fun observeLast7Days(now: Instant): Flow<DoseRecords> {
        val today = today(now)
        val firstDay = today.minusDays(DAYS_BEFORE_TODAY_IN_WEEK)
        return observeRecords(startOf(firstDay), startOf(today.plusDays(1)))
    }

    /**
     * Active medications and the logs from the start of [firstDay] to the end of the day that
     * contains [now]. Emits after every change.
     */
    fun observeFromDay(firstDay: LocalDate, now: Instant): Flow<DoseRecords> =
        observeRecords(startOf(firstDay), startOf(today(now).plusDays(1)))

    /** Logs the dose of [medicationId] due at [scheduledAt] as taken now, and returns the saved log. */
    suspend fun markTaken(medicationId: Long, scheduledAt: Instant): DoseLog =
        save(
            DoseLog(
                medicationId = medicationId,
                scheduledAt = scheduledAt,
                takenAt = clock.instant(),
                status = DoseStatus.TAKEN,
            )
        )

    /** Logs the dose of [medicationId] due at [scheduledAt] as skipped, and returns the saved log. */
    suspend fun markSkipped(medicationId: Long, scheduledAt: Instant): DoseLog =
        save(DoseLog(medicationId = medicationId, scheduledAt = scheduledAt, status = DoseStatus.SKIPPED))

    /** Removes [log], so its dose goes back to upcoming or missed. */
    suspend fun undo(log: DoseLog) {
        doseLogDao.delete(log)
    }

    /** Puts back [log] exactly as it was before it was removed, including its row ID. */
    suspend fun restore(log: DoseLog) {
        doseLogDao.insert(log)
    }

    /** Reverses [change]: a mark is removed, and a removed log is put back. */
    suspend fun revert(change: DoseChange) {
        when (change.type) {
            DoseChangeType.MARKED_TAKEN, DoseChangeType.MARKED_SKIPPED -> undo(change.log)
            DoseChangeType.CLEARED -> restore(change.log)
        }
    }

    /**
     * Saves [log], replacing any earlier log of the same dose, and returns it with its new row ID
     * so it can be removed again by Undo.
     */
    private suspend fun save(log: DoseLog): DoseLog = log.copy(id = doseLogDao.insert(log))

    private fun observeRecords(from: Instant, until: Instant): Flow<DoseRecords> =
        combine(medicationDao.observeActive(), doseLogDao.observeBetween(from, until)) { medications, logs ->
            DoseRecords(from, until, medications, logs)
        }

    private fun today(now: Instant): LocalDate = now.atZone(clock.zone).toLocalDate()

    /** Midnight at the start of [date] in the clock's zone. Not always 00:00 on DST change days. */
    private fun startOf(date: LocalDate): Instant = date.atStartOfDay(clock.zone).toInstant()

    private companion object {
        /** A 7-day window is today plus this many earlier days. */
        const val DAYS_BEFORE_TODAY_IN_WEEK = 6L
    }
}
