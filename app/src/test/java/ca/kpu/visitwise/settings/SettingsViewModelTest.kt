package ca.kpu.visitwise.settings

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.FakePreferencesDataStore
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.core.collectInBackground
import ca.kpu.visitwise.data.repository.Profile
import ca.kpu.visitwise.data.repository.ProfileRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** Checks the profile form, the allergy list, and deleting or replacing all data. */
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = Clock.fixed(Instant.parse("2026-11-05T12:00:00Z"), ZoneOffset.UTC)
    private val dataStore = FakePreferencesDataStore()
    private val profileRepository = ProfileRepository(dataStore)
    private val appDataRepository = FakeAppDataRepository(profileRepository)
    private val savedStateHandle = SavedStateHandle()
    private lateinit var viewModel: SettingsViewModel

    // Created here, not as a field initializer, so the rule has already swapped the main
    // dispatcher that viewModelScope uses.
    @Before
    fun setUp() {
        viewModel = createViewModel()
    }

    @Test
    fun beforeFirstLoad_isLoadingAndSaveDoesNothing() = runTest {
        profileRepository.replace(Profile(firstName = "Jordan"))

        // Nothing collects uiState here, so the profile has not arrived and the fields are empty.
        viewModel.saveProfile()

        assertTrue(viewModel.uiState.value.isLoading)
        assertEquals("Jordan", savedProfile().firstName)
    }

    @Test
    fun savedProfile_fillsTheFields() = runTest {
        profileRepository.replace(Profile("Jordan", 1985, 175))
        collectInBackground(viewModel.uiState)

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(ProfileDraft("Jordan", "1985", "175"), state.draft)
        assertEquals(41, state.approximateAge)
    }

    @Test
    fun fillingFieldsFromTheProfile_doesNotStartADraft() = runTest {
        profileRepository.replace(Profile(firstName = "Jordan"))
        collectInBackground(viewModel.uiState)

        // This is what the text listener reports when the screen fills the field.
        viewModel.onFirstNameChanged("Jordan")
        profileRepository.replace(Profile(firstName = "Sam"))

        assertEquals("Sam", viewModel.uiState.value.draft.firstName)
    }

    @Test
    fun typing_replacesWhatTheProfileShowedOnlyInThatField() = runTest {
        profileRepository.replace(Profile(firstName = "Jordan", heightCm = 175))
        collectInBackground(viewModel.uiState)

        viewModel.onFirstNameChanged("Sam")

        assertEquals(ProfileDraft("Sam", "", "175"), viewModel.uiState.value.draft)
    }

    @Test
    fun typing_updatesTheApproximateAge() = runTest {
        collectInBackground(viewModel.uiState)

        viewModel.onBirthYearChanged("1992")
        assertEquals(34, viewModel.uiState.value.approximateAge)

        viewModel.onBirthYearChanged("199")
        assertNull(viewModel.uiState.value.approximateAge)
    }

    @Test
    fun typedInput_survivesTheAppBeingClosedInTheBackground() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.onFirstNameChanged("Sam")
        viewModel.onBirthYearChanged("19")
        viewModel.onHeightChanged("17")
        viewModel.onAllergyInputChanged("Lat")

        // A new ViewModel with the same SavedStateHandle is what Android builds when the user
        // comes back after the system closed the app.
        val restored = createViewModel()

        val state = restored.uiState.value
        assertEquals(ProfileDraft("Sam", "19", "17"), state.draft)
        assertEquals("Lat", state.allergyInput)
    }

    @Test
    fun save_validInput_savesTrimmedValuesAndConfirms() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.onFirstNameChanged("  Jordan ")
        viewModel.onBirthYearChanged(" 1985")
        viewModel.onHeightChanged("175 ")

        viewModel.saveProfile()

        assertEquals(Profile("Jordan", 1985, 175), savedProfile())
        val state = viewModel.uiState.value
        assertEquals(ProfileDraft("Jordan", "1985", "175"), state.draft)
        assertEquals(SettingsMessage.PROFILE_SAVED, state.message)
        assertFalse(state.isBusy)
    }

    @Test
    fun save_writesTheDetailsInOneWrite() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.onFirstNameChanged("Jordan")
        viewModel.onBirthYearChanged("1985")
        viewModel.onHeightChanged("175")

        viewModel.saveProfile()

        assertEquals(1, dataStore.writeCount)
    }

    @Test
    fun save_keepsTheAllergies() = runTest {
        profileRepository.addAllergy("Latex")
        collectInBackground(viewModel.uiState)
        viewModel.onFirstNameChanged("Jordan")

        viewModel.saveProfile()

        assertEquals(listOf("Latex"), savedProfile().allergies.toList())
    }

    @Test
    fun save_emptyFields_removesThoseDetails() = runTest {
        profileRepository.replace(Profile("Jordan", 1985, 175))
        collectInBackground(viewModel.uiState)
        viewModel.onFirstNameChanged("")
        viewModel.onBirthYearChanged("")
        viewModel.onHeightChanged("")

        viewModel.saveProfile()

        assertEquals(Profile(), savedProfile())
    }

    @Test
    fun save_invalidInput_marksFieldsAndSavesNothing() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.onFirstNameChanged("a".repeat(51))
        viewModel.onBirthYearChanged("1899")
        viewModel.onHeightChanged("20")

        viewModel.saveProfile()

        assertEquals(
            setOf(ProfileField.FIRST_NAME, ProfileField.BIRTH_YEAR, ProfileField.HEIGHT),
            viewModel.uiState.value.invalidFields,
        )
        assertEquals(Profile(), savedProfile())
    }

    @Test
    fun editingAField_clearsOnlyItsError() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.onBirthYearChanged("1899")
        viewModel.onHeightChanged("20")
        viewModel.saveProfile()

        viewModel.onHeightChanged("175")

        assertEquals(setOf(ProfileField.BIRTH_YEAR), viewModel.uiState.value.invalidFields)
    }

    @Test
    fun save_diskError_keepsTheInputAndReportsIt() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.onFirstNameChanged("Jordan")
        dataStore.writeError = IOException("disk full")

        viewModel.saveProfile()

        val state = viewModel.uiState.value
        assertEquals("Jordan", state.draft.firstName)
        assertEquals(SettingsMessage.PROFILE_SAVE_FAILED, state.message)
        assertFalse(state.isBusy)
    }

    @Test
    fun messageShown_clearsTheMessage() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.saveProfile()

        viewModel.messageShown()

        assertNull(viewModel.uiState.value.message)
    }

    @Test
    fun addAllergy_savesItTrimmedAndEmptiesTheField() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.onAllergyInputChanged("  Latex ")

        viewModel.addAllergy()

        val state = viewModel.uiState.value
        assertEquals(listOf("Latex"), state.allergies)
        assertEquals("", state.allergyInput)
        assertNull(state.allergyError)
    }

    @Test
    fun addAllergy_duplicateInAnotherCase_isRejected() = runTest {
        profileRepository.addAllergy("Latex")
        collectInBackground(viewModel.uiState)
        viewModel.onAllergyInputChanged("LATEX")

        viewModel.addAllergy()

        val state = viewModel.uiState.value
        assertEquals(AllergyError.DUPLICATE, state.allergyError)
        assertEquals("LATEX", state.allergyInput)
        assertEquals(listOf("Latex"), state.allergies)
    }

    @Test
    fun addAllergy_blank_isRejected() = runTest {
        collectInBackground(viewModel.uiState)

        viewModel.addAllergy()

        assertEquals(AllergyError.BLANK, viewModel.uiState.value.allergyError)
    }

    @Test
    fun addAllergy_fullList_isRejected() = runTest {
        repeat(ProfileLimits.MAX_ALLERGIES) { profileRepository.addAllergy("Allergy $it") }
        collectInBackground(viewModel.uiState)
        viewModel.onAllergyInputChanged("One more")

        viewModel.addAllergy()

        assertEquals(AllergyError.TOO_MANY, viewModel.uiState.value.allergyError)
        assertEquals(ProfileLimits.MAX_ALLERGIES, viewModel.uiState.value.allergies.size)
    }

    @Test
    fun typingAnAllergy_clearsItsError() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.addAllergy()

        viewModel.onAllergyInputChanged("L")

        assertNull(viewModel.uiState.value.allergyError)
    }

    @Test
    fun removeAllergy_takesItOffTheList() = runTest {
        profileRepository.addAllergy("Aspirin")
        profileRepository.addAllergy("Latex")
        collectInBackground(viewModel.uiState)

        viewModel.removeAllergy("Aspirin")

        assertEquals(listOf("Latex"), viewModel.uiState.value.allergies)
    }

    @Test
    fun deleteAllData_clearsTheFormAndConfirms() = runTest {
        profileRepository.replace(Profile(firstName = "Jordan"))
        profileRepository.addAllergy("Latex")
        collectInBackground(viewModel.uiState)

        viewModel.deleteAllData()

        val state = viewModel.uiState.value
        assertEquals(1, appDataRepository.deleteCount)
        assertEquals(ProfileDraft(), state.draft)
        assertTrue(state.allergies.isEmpty())
        assertEquals(SettingsMessage.DATA_DELETED, state.message)
    }

    @Test
    fun deleteAllData_alsoThrowsAwayHalfTypedInput() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.onFirstNameChanged("Jordan")
        viewModel.onHeightChanged("20")
        viewModel.onAllergyInputChanged("Lat")
        viewModel.saveProfile()

        viewModel.deleteAllData()

        val state = viewModel.uiState.value
        assertEquals(ProfileDraft(), state.draft)
        assertEquals("", state.allergyInput)
        assertTrue(state.invalidFields.isEmpty())
    }

    @Test
    fun deleteAllData_failure_keepsTheInputAndReportsIt() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.onFirstNameChanged("Jordan")
        appDataRepository.error = IOException("disk error")

        viewModel.deleteAllData()

        val state = viewModel.uiState.value
        assertEquals("Jordan", state.draft.firstName)
        assertEquals(SettingsMessage.DELETE_FAILED, state.message)
        assertFalse(state.isBusy)
    }

    @Test
    fun loadDemoData_showsTheDemoProfileInsteadOfTypedInput() = runTest {
        collectInBackground(viewModel.uiState)
        viewModel.onFirstNameChanged("Sam")

        viewModel.loadDemoData()

        val state = viewModel.uiState.value
        assertEquals(1, appDataRepository.demoLoadCount)
        assertEquals(FakeAppDataRepository.DEMO_FIRST_NAME, state.draft.firstName)
        assertEquals(SettingsMessage.DEMO_LOADED, state.message)
    }

    @Test
    fun loadDemoData_failure_reportsIt() = runTest {
        collectInBackground(viewModel.uiState)
        appDataRepository.error = IOException("disk error")

        viewModel.loadDemoData()

        assertEquals(SettingsMessage.DEMO_LOAD_FAILED, viewModel.uiState.value.message)
    }

    private suspend fun savedProfile(): Profile = profileRepository.observeProfile().first()

    private fun createViewModel() =
        SettingsViewModel(profileRepository, appDataRepository, savedStateHandle, clock)
}
