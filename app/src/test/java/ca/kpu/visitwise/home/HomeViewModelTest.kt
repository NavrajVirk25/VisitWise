package ca.kpu.visitwise.home

import ca.kpu.visitwise.core.FakePreferencesDataStore
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.core.MutableClock
import ca.kpu.visitwise.core.collectInBackground
import ca.kpu.visitwise.data.drugs.TestDrugs
import ca.kpu.visitwise.data.drugs.toDrugInfo
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.repository.DoseChangeType
import ca.kpu.visitwise.data.repository.DoseRepository
import ca.kpu.visitwise.data.repository.MedicationRepository
import ca.kpu.visitwise.data.repository.Profile
import ca.kpu.visitwise.data.repository.ProfileRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import ca.kpu.visitwise.medications.DoseState
import ca.kpu.visitwise.medications.FakeDoseLogDao
import ca.kpu.visitwise.medications.FakeMedicationDao
import ca.kpu.visitwise.medications.testLog
import ca.kpu.visitwise.medications.testMedication
import ca.kpu.visitwise.medications.toMedicationIngredients
import ca.kpu.visitwise.reminders.FakeDoseReminderScheduler
import ca.kpu.visitwise.visits.FakeVisitTables
import ca.kpu.visitwise.visits.plannedVisit
import ca.kpu.visitwise.visits.question
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Checks Home's dose progress, next dose, adherence, refill and safety alerts and logging actions. */
class HomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val today = LocalDate.of(2026, 11, 4)
    private val yesterday = today.minusDays(1)
    private val clock = MutableClock(at("2026-11-04T12:00:00Z"), ZoneOffset.UTC)
    private val medicationDao = FakeMedicationDao()
    private val doseLogDao = FakeDoseLogDao()
    private val visitTables = FakeVisitTables()
    private val profileRepository = ProfileRepository(FakePreferencesDataStore())
    private lateinit var viewModel: HomeViewModel

    // Created here, not as a field initializer: fields are set before the rule swaps the
    // main dispatcher, and the ViewModel starts its queries as soon as it is collected.
    @Before
    fun createViewModel() {
        viewModel = HomeViewModel(
            DoseRepository(medicationDao, doseLogDao, clock),
            VisitRepository(visitTables.visitDao, visitTables.visitItemDao),
            profileRepository,
            MedicationRepository(medicationDao, medicationDao, FakeDoseReminderScheduler()),
            clock,
        )
    }

    @Test
    fun beforeFirstLoad_isLoading() {
        assertTrue(viewModel.uiState.value.isLoading)
    }

    @Test
    fun noMedications_setsFlag() = runTest {
        collectInBackground(viewModel.uiState)

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.hasNoMedications)
        assertNull(state.nextDose)
        assertNull(state.weeklyAdherencePercent)
    }

    @Test
    fun takenMorningDose_showsProgressAndEveningAsNext() = runTest {
        val metformin = insert(testMedication("Metformin", startDate = yesterday))
        doseLogDao.insert(testLog(metformin, at("2026-11-04T08:00:00Z"), DoseStatus.TAKEN))
        collectInBackground(viewModel.uiState)

        val state = viewModel.uiState.value
        assertFalse(state.hasNoMedications)
        assertEquals(1, state.takenTodayCount)
        assertEquals(2, state.totalTodayCount)
        assertEquals(at("2026-11-04T20:00:00Z"), state.nextDose?.scheduledAt)
        assertEquals(DoseState.UPCOMING, state.nextDose?.state)
    }

    @Test
    fun missedDose_comesBeforeUpcomingOne() = runTest {
        insert(testMedication("Metformin", startDate = yesterday))
        collectInBackground(viewModel.uiState)

        val nextDose = viewModel.uiState.value.nextDose
        assertEquals(at("2026-11-04T08:00:00Z"), nextDose?.scheduledAt)
        assertEquals(DoseState.MISSED, nextDose?.state)
    }

    @Test
    fun weeklyAdherence_countsTakenOfDueDoses() = runTest {
        val metformin = insert(testMedication("Metformin", startDate = yesterday))
        doseLogDao.insert(testLog(metformin, at("2026-11-03T08:00:00Z"), DoseStatus.TAKEN))
        doseLogDao.insert(testLog(metformin, at("2026-11-03T20:00:00Z"), DoseStatus.SKIPPED))
        doseLogDao.insert(testLog(metformin, at("2026-11-04T08:00:00Z"), DoseStatus.TAKEN))
        collectInBackground(viewModel.uiState)

        // 2 of the 3 doses due by noon today.
        assertEquals(67, viewModel.uiState.value.weeklyAdherencePercent)
    }

    @Test
    fun markTaken_logsDoseAndUndoRemovesIt() = runTest {
        insert(testMedication("Metformin", startDate = yesterday))
        collectInBackground(viewModel.uiState)
        val missedDose = viewModel.uiState.value.nextDose!!

        viewModel.markTaken(missedDose)

        val afterMark = viewModel.uiState.value
        assertEquals(1, afterMark.takenTodayCount)
        assertEquals(at("2026-11-04T20:00:00Z"), afterMark.nextDose?.scheduledAt)
        val change = afterMark.lastChange!!
        assertEquals(DoseChangeType.MARKED_TAKEN, change.type)
        assertEquals("Metformin", change.medicationName)
        assertEquals(clock.current, change.log.takenAt)

        viewModel.changeShown()
        viewModel.undo(change)

        val afterUndo = viewModel.uiState.value
        assertEquals(0, afterUndo.takenTodayCount)
        assertEquals(missedDose.scheduledAt, afterUndo.nextDose?.scheduledAt)
        assertNull(afterUndo.lastChange)
        assertTrue(doseLogDao.all.isEmpty())
    }

    @Test
    fun everyDoseLogged_showsAllDone() = runTest {
        insert(testMedication("Metformin", startDate = yesterday))
        collectInBackground(viewModel.uiState)

        viewModel.markSkipped(viewModel.uiState.value.nextDose!!)
        viewModel.markTaken(viewModel.uiState.value.nextDose!!)

        val state = viewModel.uiState.value
        assertNull(state.nextDose)
        assertTrue(state.allDosesLogged)
        assertEquals(1, state.takenTodayCount)
        assertEquals(DoseChangeType.MARKED_TAKEN, state.lastChange?.type)
    }

    @Test
    fun nextDose_movesFromUpcomingToDueToMissed() = runTest {
        clock.current = at("2026-11-04T07:59:00Z")
        insert(testMedication("Metformin", startDate = yesterday))
        collectInBackground(viewModel.uiState)
        assertEquals(DoseState.UPCOMING, viewModel.uiState.value.nextDose?.state)

        // A minute later the 08:00 dose is due; the ticker re-reads the clock each minute.
        moveClockTo("2026-11-04T08:00:00Z")
        assertEquals(DoseState.DUE, viewModel.uiState.value.nextDose?.state)

        // Once the 60-minute grace period is over it is missed.
        moveClockTo("2026-11-04T09:01:00Z")
        val nextDose = viewModel.uiState.value.nextDose
        assertEquals(at("2026-11-04T08:00:00Z"), nextDose?.scheduledAt)
        assertEquals(DoseState.MISSED, nextDose?.state)
    }

    @Test
    fun lowSupply_givesRefillAlert() = runTest {
        // 1 tablet twice a day: 10 tablets last 5 days, 60 last 30 days.
        insert(testMedication("Amlodipine", startDate = yesterday, quantityOnHand = 10.0))
        insert(testMedication("Atorvastatin", startDate = yesterday, quantityOnHand = 60.0))
        insert(testMedication("Metformin", startDate = yesterday, quantityOnHand = null))
        collectInBackground(viewModel.uiState)

        assertEquals(listOf(RefillAlert("Amlodipine", today.plusDays(5))), viewModel.uiState.value.refillAlerts)
    }

    @Test
    fun sameIngredientInTwoMedicines_givesDuplicateAlert() = runTest {
        medicationDao.insertWithIngredients(
            testMedication("TYLENOL EXTRA STRENGTH", startDate = yesterday),
            TestDrugs.tylenol.toDrugInfo().toMedicationIngredients(),
        )
        medicationDao.insertWithIngredients(
            testMedication("COLD MEDICATION", startDate = yesterday),
            TestDrugs.coldMedicine.toDrugInfo().toMedicationIngredients(),
        )
        collectInBackground(viewModel.uiState)

        val duplicates = viewModel.uiState.value.medicineWarnings.duplicates
        assertEquals(listOf("ACETAMINOPHEN"), duplicates.map { it.baseName })
        assertEquals("COLD MEDICATION; TYLENOL EXTRA STRENGTH", duplicates.single().medicationNames)
    }

    @Test
    fun medicineMatchingAnAllergy_givesAllergyAlert_andUpdatesWithTheList() = runTest {
        medicationDao.insertWithIngredients(
            testMedication("NOVAMOXIN", startDate = yesterday),
            TestDrugs.novamoxin.toDrugInfo().toMedicationIngredients(),
        )
        collectInBackground(viewModel.uiState)
        assertTrue(viewModel.uiState.value.medicineWarnings.allergies.isEmpty())

        profileRepository.addAllergy("amoxicillin")

        assertEquals(
            listOf("NOVAMOXIN"),
            viewModel.uiState.value.medicineWarnings.allergies.map { it.medicationName },
        )
    }

    @Test
    fun nothingPlanned_hasNoNextVisit() = runTest {
        collectInBackground(viewModel.uiState)

        assertNull(viewModel.uiState.value.nextVisitDate)
        assertEquals(0, viewModel.uiState.value.readyQuestionCount)
    }

    @Test
    fun plannedVisit_showsItsDateAndQuestionsNotYetAsked() = runTest {
        visitTables.visitDao.insert(plannedVisit(today.minusDays(1)))
        val nextId = visitTables.visitDao.insert(plannedVisit(today.plusDays(18)))
        visitTables.visitItemDao.insert(question("First", visitId = nextId))
        visitTables.visitItemDao.insert(question("Second", visitId = nextId))
        visitTables.visitItemDao.insert(question("Already asked", visitId = nextId, done = true))
        // Not attached to the planned visit, so not counted.
        visitTables.visitItemDao.insert(question("Unattached"))
        collectInBackground(viewModel.uiState)

        assertEquals(today.plusDays(18), viewModel.uiState.value.nextVisitDate)
        assertEquals(2, viewModel.uiState.value.readyQuestionCount)
    }

    @Test
    fun visitPlannedForToday_isNoLongerNextAfterMidnight() = runTest {
        visitTables.visitDao.insert(plannedVisit(today))
        collectInBackground(viewModel.uiState)
        assertEquals(today, viewModel.uiState.value.nextVisitDate)

        moveClockTo("2026-11-05T00:00:30Z")

        assertNull(viewModel.uiState.value.nextVisitDate)
    }

    @Test
    fun noFirstName_greetsWithoutOne() = runTest {
        collectInBackground(viewModel.uiState)

        assertNull(viewModel.uiState.value.firstName)
    }

    @Test
    fun firstName_isShownAndFollowsChanges() = runTest {
        profileRepository.replace(Profile(firstName = "Jordan"))
        collectInBackground(viewModel.uiState)
        assertEquals("Jordan", viewModel.uiState.value.firstName)

        profileRepository.replace(Profile())

        assertNull(viewModel.uiState.value.firstName)
    }

    /**
     * Sets the clock to [text] and lets the ticker's next minute pass, so the ViewModel reads
     * the new time. The ticker's own wait uses the test's virtual time, not the clock.
     */
    private fun TestScope.moveClockTo(text: String) {
        clock.current = at(text)
        advanceTimeBy(ONE_MINUTE_MILLIS)
        runCurrent()
    }

    /** Saves [medication] in the fake table and returns it with its new ID. */
    private suspend fun insert(medication: Medication): Medication =
        medication.copy(id = medicationDao.insert(medication))

    private fun at(text: String): Instant = Instant.parse(text)

    private companion object {
        const val ONE_MINUTE_MILLIS = 60_000L
    }
}
