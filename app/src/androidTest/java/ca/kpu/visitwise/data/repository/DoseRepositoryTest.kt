package ca.kpu.visitwise.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.TEST_NOW
import ca.kpu.visitwise.data.local.TEST_TODAY
import ca.kpu.visitwise.data.local.VisitWiseDatabase
import ca.kpu.visitwise.data.local.createInMemoryDatabase
import ca.kpu.visitwise.data.local.testMedication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset

/** Checks [DoseRepository] against a real (in-memory) Room database. */
@RunWith(AndroidJUnit4::class)
class DoseRepositoryTest {

    private lateinit var database: VisitWiseDatabase
    private lateinit var repository: DoseRepository
    private var medicationId = 0L

    /** The test medication's 08:00 dose today. */
    private val morningDose: Instant = TEST_TODAY.atTime(LocalTime.of(8, 0)).toInstant(ZoneOffset.UTC)

    @Before
    fun createDatabase() {
        database = createInMemoryDatabase()
        val clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC)
        repository = DoseRepository(database.medicationDao(), database.doseLogDao(), clock)
        runTest { medicationId = database.medicationDao().insert(testMedication("METFORMIN")) }
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun markTaken_savesTakenLogWithCurrentTime() = runTest {
        val saved = repository.markTaken(medicationId, morningDose)

        val log = todaysLogs().single()
        assertEquals(saved, log)
        assertEquals(DoseStatus.TAKEN, log.status)
        assertEquals(TEST_NOW, log.takenAt)
    }

    @Test
    fun markSkippedThenTaken_replacesTheRow() = runTest {
        repository.markSkipped(medicationId, morningDose)
        val taken = repository.markTaken(medicationId, morningDose)

        val log = todaysLogs().single()
        assertEquals(taken.id, log.id)
        assertEquals(DoseStatus.TAKEN, log.status)
    }

    @Test
    fun undo_deletesTheLog() = runTest {
        val saved = repository.markTaken(medicationId, morningDose)

        repository.undo(saved)

        assertTrue(todaysLogs().isEmpty())
    }

    @Test
    fun revertCleared_putsTheSameLogBack() = runTest {
        val saved = repository.markTaken(medicationId, morningDose)
        repository.undo(saved)

        repository.revert(DoseChange(DoseChangeType.CLEARED, "METFORMIN", saved))

        assertEquals(listOf(saved), todaysLogs())
    }

    @Test
    fun observeToday_includesActiveMedications() = runTest {
        val records = repository.observeToday(TEST_NOW).first()

        assertEquals(listOf(medicationId), records.medications.map { it.id })
    }

    @Test
    fun observeLast7Days_coversTodayAndSixDaysBefore() = runTest {
        val sixDaysAgo = morningDose.minusSeconds(SECONDS_PER_DAY * 6)
        val sevenDaysAgo = morningDose.minusSeconds(SECONDS_PER_DAY * 7)
        repository.markTaken(medicationId, sixDaysAgo)
        repository.markTaken(medicationId, sevenDaysAgo)
        repository.markTaken(medicationId, morningDose)

        val logs = repository.observeLast7Days(TEST_NOW).first().logs

        assertEquals(listOf(sixDaysAgo, morningDose), logs.map { it.scheduledAt })
    }

    private suspend fun todaysLogs(): List<DoseLog> = repository.observeToday(TEST_NOW).first().logs

    private companion object {
        const val SECONDS_PER_DAY = 24L * 60 * 60
    }
}
