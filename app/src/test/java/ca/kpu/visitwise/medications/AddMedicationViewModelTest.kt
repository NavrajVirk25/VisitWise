package ca.kpu.visitwise.medications

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.FakePreferencesDataStore
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.drugs.FakeDrugDao
import ca.kpu.visitwise.data.drugs.TestDrugs
import ca.kpu.visitwise.data.drugs.toDrugInfo
import ca.kpu.visitwise.data.remote.FakeHealthCanadaApi
import ca.kpu.visitwise.data.remote.FakeNetworkMonitor
import ca.kpu.visitwise.data.remote.NetworkError
import ca.kpu.visitwise.data.repository.DrugRepository
import ca.kpu.visitwise.data.repository.MedicationRepository
import ca.kpu.visitwise.data.repository.ProfileRepository
import ca.kpu.visitwise.reminders.FakeDoseReminderScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.net.UnknownHostException
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * Checks the form's defaults, dose times, validation, saving, restoring after process death, and
 * the Health Canada search with its allergy and doubled-ingredient warnings.
 */
class AddMedicationViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val today = LocalDate.of(2026, 11, 4)
    private val clock = Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)
    private val dao = FakeMedicationDao()
    private val reminderScheduler = FakeDoseReminderScheduler()
    private val healthCanada = FakeHealthCanadaApi()
    private val profileRepository = ProfileRepository(FakePreferencesDataStore())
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
        assertEquals(0, reminderScheduler.refreshCount)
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
    fun save_replansReminders() {
        fillValidForm()

        viewModel.save()

        // The new medicine's first dose gets a reminder.
        assertEquals(1, reminderScheduler.refreshCount)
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

    @Test
    fun search_showsBundledResults() = runTest {
        viewModel.onDrugSearchChanged("norvasc")

        viewModel.searchDrugs()

        val results = viewModel.uiState.value.drugSearch as DrugSearchState.Results
        assertEquals(listOf("NORVASC"), results.drugs.map { it.brandName })
    }

    @Test
    fun search_offlineAndNotBundled_saysWhy() = runTest {
        healthCanada.error = UnknownHostException()
        viewModel.onDrugSearchChanged("zzzz")

        viewModel.searchDrugs()

        assertEquals(DrugSearchState.Failed(NetworkError.NO_CONNECTION), viewModel.uiState.value.drugSearch)
    }

    @Test
    fun pickDrug_fillsTheFormAndClosesTheResults() = runTest {
        viewModel.onDoseUnitChanged(DoseUnit.MILLILITRE)

        viewModel.pickDrug(TestDrugs.novamoxin.toDrugInfo())

        val state = viewModel.uiState.value
        assertEquals("NOVAMOXIN", state.draft.name)
        assertEquals("500 MG", state.draft.strength)
        assertEquals(DoseUnit.CAPSULE, state.draft.doseUnit)
        assertEquals(DrugSearchState.Idle, state.drugSearch)
    }

    @Test
    fun pickDrug_matchingAllergy_warns() = runTest {
        profileRepository.addAllergy("Amoxicillin")

        viewModel.pickDrug(TestDrugs.novamoxin.toDrugInfo())

        assertEquals(listOf("Amoxicillin"), viewModel.uiState.value.allergyWarnings.map { it.allergy })
    }

    @Test
    fun pickDrug_ingredientAlreadyTaken_warns() = runTest {
        dao.insertWithIngredients(
            testMedication("TYLENOL EXTRA STRENGTH", startDate = today),
            TestDrugs.tylenol.toDrugInfo().toMedicationIngredients(),
        )

        viewModel.pickDrug(TestDrugs.coldMedicine.toDrugInfo())

        assertEquals(
            listOf(SharedIngredient("ACETAMINOPHEN", "TYLENOL EXTRA STRENGTH")),
            viewModel.uiState.value.sharedIngredients,
        )
    }

    @Test
    fun clearPickedDrug_removesTheWarningsButKeepsTheTyping() = runTest {
        profileRepository.addAllergy("Amoxicillin")
        viewModel.pickDrug(TestDrugs.novamoxin.toDrugInfo())

        viewModel.clearPickedDrug()

        val state = viewModel.uiState.value
        assertNull(state.draft.pickedDrug)
        assertEquals("NOVAMOXIN", state.draft.name)
        assertTrue(state.allergyWarnings.isEmpty())
    }

    @Test
    fun save_pickedDrug_storesItsDinAndIngredients() = runTest {
        viewModel.pickDrug(TestDrugs.coldMedicine.toDrugInfo())
        viewModel.onDoseAmountChanged("2")
        viewModel.onDosesPerDayChanged(1)

        viewModel.save()

        val saved = dao.all.single()
        assertEquals("02039842", saved.din)
        assertEquals(
            listOf(
                "ACETAMINOPHEN",
                "CHLORPHENIRAMINE MALEATE",
                "PSEUDOEPHEDRINE HYDROCHLORIDE",
                "DEXTROMETHORPHAN HYDROBROMIDE",
            ),
            dao.allIngredients.map { it.baseName },
        )
        assertTrue(dao.allIngredients.all { it.medicationId == saved.id })
    }

    @Test
    fun save_typedByHand_hasNoDinOrIngredients() {
        fillValidForm()

        viewModel.save()

        assertNull(dao.all.single().din)
        assertTrue(dao.allIngredients.isEmpty())
    }

    @Test
    fun pickedDrug_isRestoredFromSavedState() {
        viewModel.pickDrug(TestDrugs.norvasc.toDrugInfo())

        assertEquals("00878928", createViewModel().uiState.value.draft.pickedDrug?.din)
    }

    private fun createViewModel() = AddMedicationViewModel(
        MedicationRepository(dao, dao, reminderScheduler),
        DrugRepository(FakeDrugDao(), healthCanada, FakeNetworkMonitor()),
        profileRepository,
        savedStateHandle,
        clock,
    )

    /** Enters "Metformin, 2 tablets, twice a day". */
    private fun fillValidForm() {
        viewModel.onNameChanged("  Metformin ")
        viewModel.onDoseAmountChanged("2")
        viewModel.onDosesPerDayChanged(2)
    }
}
