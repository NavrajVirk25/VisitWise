package ca.kpu.visitwise.medications

import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.core.MutableClock
import ca.kpu.visitwise.core.collectInBackground
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.repository.DoseChangeType
import ca.kpu.visitwise.data.repository.DoseRepository
import ca.kpu.visitwise.data.repository.MedicationRepository
import ca.kpu.visitwise.reminders.FakeDoseReminderScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Checks the list state, refill dates, today's dose chips and the card actions. */
class MedicationsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val today = LocalDate.of(2026, 11, 4)
    private val clock = MutableClock(Instant.parse("2026-11-04T12:00:00Z"), ZoneOffset.UTC)
    private val medicationDao = FakeMedicationDao()
    private val doseLogDao = FakeDoseLogDao()
    private val reminderScheduler = FakeDoseReminderScheduler()
    private lateinit var viewModel: MedicationsViewModel

    // Created here, not as a field initializer: fields are set before the rule swaps the
    // main dispatcher, and the ViewModel starts its database query as soon as it is built.
    @Before
    fun createViewModel() {
        viewModel = MedicationsViewModel(
            MedicationRepository(medicationDao, medicationDao, reminderScheduler),
            DoseRepository(medicationDao, doseLogDao, clock),
            clock,
        )
    }

    @Test
    fun beforeFirstLoad_isLoadingAndNotEmpty() {
        val state = viewModel.uiState.value

        assertTrue(state.isLoading)
        assertFalse(state.isEmpty)
    }

    @Test
    fun noMedications_isEmpty() = runTest {
        collectInBackground(viewModel.uiState)

        assertTrue(viewModel.uiState.value.isEmpty)
    }

    @Test
    fun medication_getsRefillDateAndSoonFlag() = runTest {
        // 1 tablet twice a day; 10 tablets last 5 days, which is within a week.
        medicationDao.insert(testMedication("Metformin", startDate = today, quantityOnHand = 10.0))
        // 60 tablets last 30 days.
        medicationDao.insert(testMedication("Atorvastatin", startDate = today, quantityOnHand = 60.0))
        collectInBackground(viewModel.uiState)

        val items = viewModel.uiState.value.items
        assertEquals(listOf("Atorvastatin", "Metformin"), items.map { it.medication.name })
        assertEquals(today.plusDays(30), items[0].refillDate)
        assertFalse(items[0].refillSoon)
        assertEquals(today.plusDays(5), items[1].refillDate)
        assertTrue(items[1].refillSoon)
    }

    @Test
    fun unknownQuantity_hasNoRefillDate() = runTest {
        medicationDao.insert(testMedication("Metformin", startDate = today, quantityOnHand = null))
        collectInBackground(viewModel.uiState)

        val item = viewModel.uiState.value.items.single()
        assertEquals(null, item.refillDate)
        assertFalse(item.refillSoon)
    }

    @Test
    fun medication_showsTodaysDosesAndWeeklyAdherence() = runTest {
        val id = medicationDao.insert(testMedication("Metformin", startDate = today.minusDays(1)))
        val metformin = medicationDao.all.single { it.id == id }
        doseLogDao.insert(testLog(metformin, at("2026-11-03T08:00:00Z"), DoseStatus.TAKEN))
        doseLogDao.insert(testLog(metformin, at("2026-11-03T20:00:00Z"), DoseStatus.TAKEN))
        doseLogDao.insert(testLog(metformin, at("2026-11-04T08:00:00Z"), DoseStatus.SKIPPED))
        collectInBackground(viewModel.uiState)

        val item = viewModel.uiState.value.items.single()
        assertEquals(listOf(DoseState.SKIPPED, DoseState.UPCOMING), item.todayDoses.map { it.state })
        // 2 of the 3 doses due by noon today.
        assertEquals(67, item.weeklyAdherencePercent)
    }

    @Test
    fun doseClick_marksUpcomingTakenThenClearsIt() = runTest {
        medicationDao.insert(testMedication("Metformin", startDate = today))
        collectInBackground(viewModel.uiState)

        viewModel.onDoseClick(eveningDose())
        assertEquals(DoseState.TAKEN, eveningDose().state)
        assertEquals(DoseChangeType.MARKED_TAKEN, viewModel.uiState.value.lastChange?.type)

        viewModel.onDoseClick(eveningDose())
        assertEquals(DoseState.UPCOMING, eveningDose().state)
        val cleared = viewModel.uiState.value.lastChange!!
        assertEquals(DoseChangeType.CLEARED, cleared.type)

        // Undo puts the removed log back.
        viewModel.undo(cleared)
        assertEquals(DoseState.TAKEN, eveningDose().state)
    }

    @Test
    fun stopTaking_removesFromListButKeepsRow() = runTest {
        val id = medicationDao.insert(testMedication("Metformin", startDate = today))
        collectInBackground(viewModel.uiState)

        viewModel.stopTaking(id)

        assertTrue(viewModel.uiState.value.isEmpty)
        assertFalse(medicationDao.all.single { it.id == id }.active)
        // Replanned, so the stopped medicine's waiting reminder is dropped.
        assertEquals(1, reminderScheduler.refreshCount)
    }

    @Test
    fun delete_removesRow() = runTest {
        val id = medicationDao.insert(testMedication("Metformin", startDate = today))
        collectInBackground(viewModel.uiState)

        viewModel.delete(id)

        assertTrue(viewModel.uiState.value.isEmpty)
        assertTrue(medicationDao.all.isEmpty())
        assertEquals(1, reminderScheduler.refreshCount)
    }

    @Test
    fun stopAndDelete_ofMissingMedication_changeNothing() = runTest {
        // A confirmation can come back after the medication was already deleted elsewhere.
        val id = medicationDao.insert(testMedication("Metformin", startDate = today))
        collectInBackground(viewModel.uiState)

        viewModel.stopTaking(id + 1)
        viewModel.delete(id + 1)

        assertTrue(medicationDao.all.single().active)
        assertEquals(0, reminderScheduler.refreshCount)
    }

    /** The only medication's 20:00 dose, as currently shown. */
    private fun eveningDose(): TodayDose =
        viewModel.uiState.value.items.single().todayDoses.single { it.scheduledAt == at("2026-11-04T20:00:00Z") }

    private fun at(text: String): Instant = Instant.parse(text)
}
