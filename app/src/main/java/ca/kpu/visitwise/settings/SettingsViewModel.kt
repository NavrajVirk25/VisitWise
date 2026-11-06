package ca.kpu.visitwise.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.repository.AppDataRepository
import ca.kpu.visitwise.data.repository.Profile
import ca.kpu.visitwise.data.repository.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.Serializable
import java.time.Clock
import java.time.LocalDate

/** A one-off confirmation or failure to show in a Snackbar. */
enum class SettingsMessage {
    PROFILE_SAVED,
    PROFILE_SAVE_FAILED,
    ALLERGY_SAVE_FAILED,
    DATA_DELETED,
    DELETE_FAILED,
    DEMO_LOADED,
    DEMO_LOAD_FAILED,
}

/**
 * What the profile fields show, kept as typed (text, not yet numbers).
 *
 * Serializable so it can be stored in a [SavedStateHandle] and survive the system closing the
 * app in the background.
 */
data class ProfileDraft(
    val firstName: String = "",
    val birthYear: String = "",
    val height: String = "",
) : Serializable {

    private companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        const val serialVersionUID = 1L
    }
}

/**
 * Everything the settings screen shows.
 *
 * @property isLoading True until the saved profile arrives. Save does nothing until then, or it
 * would overwrite the profile with the empty fields.
 * @property draft The text in the profile fields.
 * @property approximateAge Age worked out from the birth year field, or null when it is not a
 * valid year.
 * @property currentYear The latest birth year accepted, for the error message.
 * @property allergies Saved allergies in alphabetical order.
 * @property allergyInput The text in the add-allergy field.
 * @property invalidFields Profile fields to show an error on, filled when Save is pressed.
 * @property allergyError Why the allergy could not be added, or null.
 * @property isBusy True while something is being saved or deleted, so it cannot run twice.
 * @property message A Snackbar to show once, or null.
 */
data class SettingsUiState(
    val isLoading: Boolean = true,
    val draft: ProfileDraft = ProfileDraft(),
    val approximateAge: Int? = null,
    val currentYear: Int,
    val allergies: List<String> = emptyList(),
    val allergyInput: String = "",
    val invalidFields: Set<ProfileField> = emptySet(),
    val allergyError: AllergyError? = null,
    val isBusy: Boolean = false,
    val message: SettingsMessage? = null,
)

/**
 * Holds the settings screen: the profile form, the allergy list, and the actions that delete
 * everything or load the demo data.
 *
 * The profile fields show the saved profile until the patient types. From then on a
 * [ProfileDraft] in [savedStateHandle] takes over, so the typing survives rotation and the app
 * being closed in the background. The draft is discarded once it is saved or the data is
 * replaced, which puts the fields back to showing the saved profile.
 *
 * @param clock Source of "today" for the birth year limit and the age; tests pass a fixed clock.
 */
class SettingsViewModel(
    private val profileRepository: ProfileRepository,
    private val appDataRepository: AppDataRepository,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock,
) : ViewModel() {

    private val savedDraft: StateFlow<ProfileDraft?> = savedStateHandle.getStateFlow(KEY_DRAFT, null)

    private val allergyInput: StateFlow<String> = savedStateHandle.getStateFlow(KEY_ALLERGY_INPUT, "")

    private val feedback = MutableStateFlow(Feedback())

    /**
     * The screen's state, rebuilt whenever the profile, the typed input or the feedback changes.
     *
     * WhileSubscribed keeps the profile read running for 5 seconds after the screen stops, so a
     * rotation does not restart it.
     */
    val uiState: StateFlow<SettingsUiState> =
        combine(profileRepository.observeProfile(), savedDraft, allergyInput, feedback, ::toUiState)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                SettingsUiState(
                    draft = savedDraft.value ?: ProfileDraft(),
                    allergyInput = allergyInput.value,
                    currentYear = today().year,
                ),
            )

    /** Records a change to the first name field. */
    fun onFirstNameChanged(text: String) =
        updateDraft(ProfileField.FIRST_NAME) { it.copy(firstName = text) }

    /** Records a change to the birth year field. */
    fun onBirthYearChanged(text: String) =
        updateDraft(ProfileField.BIRTH_YEAR) { it.copy(birthYear = text) }

    /** Records a change to the height field. */
    fun onHeightChanged(text: String) =
        updateDraft(ProfileField.HEIGHT) { it.copy(height = text) }

    /** Records a change to the add-allergy field and clears its error. */
    fun onAllergyInputChanged(text: String) {
        if (text == allergyInput.value) return
        savedStateHandle[KEY_ALLERGY_INPUT] = text
        feedback.update { it.copy(allergyError = null) }
    }

    /**
     * Checks the profile fields. If anything is invalid, marks those fields so the screen shows
     * errors; otherwise saves them. An empty field removes that detail.
     */
    fun saveProfile() {
        val state = uiState.value
        if (state.isLoading || feedback.value.isBusy) return

        val draft = state.draft
        val invalid = validateProfile(draft.firstName, draft.birthYear, draft.height, today())
        if (invalid.isNotEmpty()) {
            feedback.update { it.copy(invalidFields = invalid) }
            return
        }
        write(success = SettingsMessage.PROFILE_SAVED, failure = SettingsMessage.PROFILE_SAVE_FAILED) {
            profileRepository.saveDetails(
                firstName = draft.firstName.trim().ifEmpty { null },
                birthYear = draft.birthYear.trim().toIntOrNull(),
                heightCm = draft.height.trim().toIntOrNull(),
            )
            discardDraft()
        }
    }

    /** Adds the typed allergy if it is valid, otherwise shows why it cannot be added. */
    fun addAllergy() {
        val state = uiState.value
        if (state.isLoading || feedback.value.isBusy) return

        val error = validateAllergy(state.allergyInput, state.allergies)
        if (error != null) {
            feedback.update { it.copy(allergyError = error) }
            return
        }
        write(failure = SettingsMessage.ALLERGY_SAVE_FAILED) {
            profileRepository.addAllergy(state.allergyInput.trim())
            savedStateHandle[KEY_ALLERGY_INPUT] = ""
        }
    }

    /** Removes [allergy] from the list. */
    fun removeAllergy(allergy: String) {
        if (feedback.value.isBusy) return
        write(failure = SettingsMessage.ALLERGY_SAVE_FAILED) { profileRepository.removeAllergy(allergy) }
    }

    /** Deletes every table and the profile. The screen asks the patient to confirm first. */
    fun deleteAllData() {
        replaceAllData(SettingsMessage.DATA_DELETED, SettingsMessage.DELETE_FAILED) {
            appDataRepository.deleteAllData()
        }
    }

    /** Replaces all data with the demo patient. The screen asks the patient to confirm first. */
    fun loadDemoData() {
        replaceAllData(SettingsMessage.DEMO_LOADED, SettingsMessage.DEMO_LOAD_FAILED) {
            appDataRepository.loadDemoData()
        }
    }

    /** Called once the Snackbar for [SettingsUiState.message] is on screen, so it shows once. */
    fun messageShown() {
        feedback.update { it.copy(message = null) }
    }

    /**
     * Runs [replace], then throws away anything half-typed. Otherwise the old details would stay
     * in the fields, and pressing Save would write deleted data straight back.
     */
    private fun replaceAllData(
        success: SettingsMessage,
        failure: SettingsMessage,
        replace: suspend () -> Unit,
    ) {
        if (feedback.value.isBusy) return
        write(success, failure) {
            replace()
            discardDraft()
            savedStateHandle[KEY_ALLERGY_INPUT] = ""
            feedback.update { it.copy(allergyError = null) }
        }
    }

    /** Runs [action] in the background and reports how it went through [SettingsUiState.message]. */
    private fun write(
        success: SettingsMessage? = null,
        failure: SettingsMessage,
        action: suspend () -> Unit,
    ) {
        feedback.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val message = try {
                action()
                success
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Disk and database errors all mean the same to the patient. The exception's
                // text is left out on purpose, since it could hold health details.
                failure
            }
            feedback.update { it.copy(isBusy = false, message = message) }
        }
    }

    /**
     * Applies [transform] to what the fields show and keeps the result as the draft.
     *
     * Filling a field from the saved profile also triggers its text listener. That reports the
     * text already shown, so it changes nothing and no draft is started.
     */
    private fun updateDraft(editedField: ProfileField, transform: (ProfileDraft) -> ProfileDraft) {
        val current = savedDraft.value ?: uiState.value.draft
        val updated = transform(current)
        if (updated == current) return
        savedStateHandle[KEY_DRAFT] = updated
        feedback.update { it.copy(invalidFields = it.invalidFields - editedField) }
    }

    /**
     * Goes back to showing the saved profile. Sets null rather than calling remove(), because
     * remove() would disconnect the StateFlow from the saved state.
     */
    private fun discardDraft() {
        savedStateHandle[KEY_DRAFT] = null
        feedback.update { it.copy(invalidFields = emptySet()) }
    }

    private fun toUiState(
        profile: Profile,
        draft: ProfileDraft?,
        allergyInput: String,
        feedback: Feedback,
    ): SettingsUiState {
        val today = today()
        val shownDraft = draft ?: profile.toDraft()
        return SettingsUiState(
            isLoading = false,
            draft = shownDraft,
            approximateAge = parseBirthYear(shownDraft.birthYear, today)?.let { ageFrom(it, today) },
            currentYear = today.year,
            allergies = profile.allergies.toList(),
            allergyInput = allergyInput,
            invalidFields = feedback.invalidFields,
            allergyError = feedback.allergyError,
            isBusy = feedback.isBusy,
            message = feedback.message,
        )
    }

    private fun Profile.toDraft(): ProfileDraft =
        ProfileDraft(
            firstName = firstName.orEmpty(),
            birthYear = birthYear?.toString().orEmpty(),
            height = heightCm?.toString().orEmpty(),
        )

    private fun today(): LocalDate = LocalDate.now(clock)

    /** The parts of [SettingsUiState] that come from what the patient just did. */
    private data class Feedback(
        val invalidFields: Set<ProfileField> = emptySet(),
        val allergyError: AllergyError? = null,
        val isBusy: Boolean = false,
        val message: SettingsMessage? = null,
    )

    companion object {
        /** How long the profile read keeps running after the screen stops collecting. */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        /** SavedStateHandle key for the [ProfileDraft]. */
        private const val KEY_DRAFT = "draft"

        /** SavedStateHandle key for the add-allergy field. */
        private const val KEY_ALLERGY_INPUT = "allergy_input"

        /**
         * Creates this ViewModel with the shared repositories and clock from [VisitWiseApp]'s
         * container and a SavedStateHandle tied to the Activity's saved state.
         */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                SettingsViewModel(
                    container.profileRepository,
                    container.appDataRepository,
                    createSavedStateHandle(),
                    container.clock,
                )
            }
        }
    }
}
