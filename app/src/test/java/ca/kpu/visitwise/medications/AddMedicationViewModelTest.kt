package ca.kpu.visitwise.medications

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.repository.MedicationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Checks the form's defaults, dose times, validation, saving and restoring after process death. */
class AddMedicationViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val today = LocalDate.of(2026, 11, 4)
    private val clock = Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)
    private val dao = FakeMedicationDao()
    private val savedStateHandle = SavedStateHandle()
    private lateinit var viewModel: AddMedicationViewModel

    // Created here, not as a field initializer, so the rule has already swapped the main
    // dispatcher that viewModelScope uses.
    @Before
    fun setUp() {
        viewModel = createViewModel()
    }

    @Test
    fun newForm_startsTodayWithTablets() {
        val draft = viewModel.uiState.value.draft

        assertEquals(today, draft.startDate)
        assertEquals(DoseUnit.TABLET, draft.doseUnit)
        assertNull(draft.dosesPerDay)
        assertTrue(draft.doseTimes.isEmpty())
    }

    @Test
    fun choosingDosesPerDay_fillsDefaultTimes() {
        viewModel.onDosesPerDayChanged(3)

        assertEquals(defaultDoseTimes(3), viewModel.uiState.value.draft.doseTimes)
    }

    @Test
    fun editingOneDoseTime_changesOnlyThatDose() {
        viewModel.onDosesPerDayChanged(2)

        viewModel.onDoseTimeChanged(1, LocalTime.of(21, 30))

        assertEquals(listOf(LocalTime.of(8, 0), LocalTime.of(21, 30)), viewModel.uiState.value.draft.doseTimes)
    }

    @Test
    fun saveWithEmptyForm_marksRequiredFieldsAndSavesNothing() {
        viewModel.save()

        val state = viewModel.uiState.value
        assertEquals(
            setOf(MedicationField.NAME, MedicationField.DOSE_AMOUNT, MedicationField.DOSES_PER_DAY),
            state.invalidFields,
        )
        assertFalse(state.isSaved)
        assertTrue(dao.all.isEmpty())
    }

    @Test
    fun editingInvalidField_clearsOnlyItsError() {
        viewModel.save()

        viewModel.onNameChanged("Metformin")

        val invalid = viewModel.uiState.value.invalidFields
        assertFalse(MedicationField.NAME in invalid)
        assertTrue(MedicationField.DOSE_AMOUNT in invalid)
    }

    @Test
    fun saveWithValidForm_storesMedication() {
        fillValidForm()
        viewModel.onStrengthChanged("  ")
        viewModel.onQuantityOnHandChanged("60")

        viewModel.save()

        assertTrue(viewModel.uiState.value.isSaved)
        val saved = dao.all.single()
        assertEquals("Metformin", saved.name)
        assertNull(saved.strength)
        assertEquals(2.0, saved.doseAmount, 0.0)
        assertEquals("tablet", saved.doseUnit)
        assertEquals(2, saved.dosesPerDay)
        assertEquals(defaultDoseTimes(2), saved.doseTimes)
        assertEquals(60.0, saved.quantityOnHand!!, 0.0)
        assertEquals(today, saved.startDate)
        assertEquals(clock.instant(), saved.createdAt)
        assertTrue(saved.active)
    }

    @Test
    fun saveTwice_storesOnlyOnce() {
        fillValidForm()

        viewModel.save()
        viewModel.save()

        assertEquals(1, dao.all.size)
    }

    @Test
    fun draft_isRestoredFromSavedState() {
        fillValidForm()
        viewModel.onDoseUnitChanged(DoseUnit.MILLILITRE)

        // A new ViewModel with the same SavedStateHandle is what Android builds after it
        // closed the app in the background and the user came back.
        val restored = createViewModel().uiState.value.draft

        assertEquals(viewModel.uiState.value.draft, restored)
    }

    private fun createViewModel() = AddMedicationViewModel(MedicationRepository(dao), savedStateHandle, clock)

    /** Enters "Metformin, 2 tablets, twice a day". */
    private fun fillValidForm() {
        viewModel.onNameChanged("  Metformin ")
        viewModel.onDoseAmountChanged("2")
        viewModel.onDosesPerDayChanged(2)
    }
}
