package ca.kpu.visitwise.medications

import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.repository.MedicationRepository
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Checks the list state, refill dates and the stop and delete actions. */
class MedicationsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val today = LocalDate.of(2026, 11, 4)
    private val clock = Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)
    private val dao = FakeMedicationDao()
    private lateinit var viewModel: MedicationsViewModel

    // Created here, not as a field initializer: fields are set before the rule swaps the
    // main dispatcher, and the ViewModel starts its database query as soon as it is built.
    @Before
    fun createViewModel() {
        viewModel = MedicationsViewModel(MedicationRepository(dao), clock)
    }

    @Test
    fun beforeFirstLoad_isLoadingAndNotEmpty() {
        val state = viewModel.uiState.value

        assertTrue(state.isLoading)
        assertFalse(state.isEmpty)
    }

    @Test
    fun noMedications_isEmpty() = runTest {
        collectState()

        assertTrue(viewModel.uiState.value.isEmpty)
    }

    @Test
    fun medication_getsRefillDateAndSoonFlag() = runTest {
        // 1 tablet twice a day; 10 tablets last 5 days, which is within a week.
        dao.insert(medication("Metformin", quantityOnHand = 10.0))
        // 60 tablets last 30 days.
        dao.insert(medication("Atorvastatin", quantityOnHand = 60.0))
        collectState()

        val items = viewModel.uiState.value.items
        assertEquals(listOf("Atorvastatin", "Metformin"), items.map { it.medication.name })
        assertEquals(today.plusDays(30), items[0].refillDate)
        assertFalse(items[0].refillSoon)
        assertEquals(today.plusDays(5), items[1].refillDate)
        assertTrue(items[1].refillSoon)
    }

    @Test
    fun unknownQuantity_hasNoRefillDate() = runTest {
        dao.insert(medication("Metformin", quantityOnHand = null))
        collectState()

        val item = viewModel.uiState.value.items.single()
        assertEquals(null, item.refillDate)
        assertFalse(item.refillSoon)
    }

    @Test
    fun stopTaking_removesFromListButKeepsRow() = runTest {
        val id = dao.insert(medication("Metformin"))
        collectState()

        viewModel.stopTaking(viewModel.uiState.value.items.single().medication)

        assertTrue(viewModel.uiState.value.isEmpty)
        assertFalse(dao.all.single { it.id == id }.active)
    }

    @Test
    fun delete_removesRow() = runTest {
        dao.insert(medication("Metformin"))
        collectState()

        viewModel.delete(viewModel.uiState.value.items.single().medication)

        assertTrue(viewModel.uiState.value.isEmpty)
        assertTrue(dao.all.isEmpty())
    }

    /**
     * uiState only reads the database while someone collects it (WhileSubscribed), as the
     * Activity does. This collects it for the rest of the test.
     */
    private fun TestScope.collectState() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
    }

    private fun medication(name: String, quantityOnHand: Double? = null) = Medication(
        name = name,
        doseAmount = 1.0,
        doseUnit = DoseUnit.TABLET.storageKey,
        dosesPerDay = 2,
        doseTimes = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
        quantityOnHand = quantityOnHand,
        startDate = today,
    )
}
