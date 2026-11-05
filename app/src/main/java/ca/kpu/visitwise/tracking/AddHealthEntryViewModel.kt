package ca.kpu.visitwise.tracking

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.core.parseDecimalInput
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.repository.HealthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.Serializable
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * What the user has entered in the add-health-entry form so far, kept as typed (text, not yet
 * numbers) so a half-finished value such as "37." is not lost. Only the fields the entry's type
 * uses are ever filled.
 *
 * Serializable so the whole draft can be stored in a [SavedStateHandle] and survive the system
 * closing the app in the background. Every field type is itself Serializable.
 *
 * @property value Systolic for blood pressure, otherwise the reading.
 * @property secondaryValue Diastolic, for blood pressure only.
 * @property date Day the reading was taken, in the phone's time zone.
 * @property time Time of day the reading was taken, to the minute.
 */
data class HealthEntryDraft(
    val value: String = "",
    val secondaryValue: String = "",
    val symptomText: String = "",
    val severity: Int = DEFAULT_SEVERITY,
    val date: LocalDate,
    val time: LocalTime,
) : Serializable {

    companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        private const val serialVersionUID = 1L

        /** Where the severity slider starts: the middle of the 1 to 10 scale. */
        const val DEFAULT_SEVERITY = 5
    }
}

/**
 * Everything the add-health-entry screen shows.
 *
 * @property type What is being logged; decides which fields the form shows.
 * @property today The latest date the date picker allows, since a reading cannot be in the future.
 * @property invalidFields Fields to show an error on, filled when Save is pressed.
 * @property isSaving True while the entry is being written, so Save cannot be pressed twice.
 * @property isSaved True once the entry is stored; the screen then closes.
 */
data class AddHealthEntryUiState(
    val type: HealthEntryType,
    val draft: HealthEntryDraft,
    val today: LocalDate,
    val invalidFields: Set<HealthField> = emptySet(),
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
)

/**
 * Holds the add-health-entry form: keeps the typed input (also in [savedStateHandle]), checks
 * it on Save, and stores the new entry through [repository].
 *
 * @param savedStateHandle Holds the entry type passed in by [HealthLogActivity] (under
 * [KEY_TYPE]) and the draft, so both survive rotation and the app being closed in the background.
 * @param clock Source of the default date and time and of "now" for the future-time check;
 * tests pass a fixed clock.
 */
class AddHealthEntryViewModel(
    private val repository: HealthRepository,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState())

    /** The form's current state. */
    val uiState: StateFlow<AddHealthEntryUiState> = _uiState.asStateFlow()

    /** Records a change to the main number (systolic for blood pressure). */
    fun onValueChanged(value: String) = updateDraft(HealthField.VALUE) { it.copy(value = value) }

    /** Records a change to the diastolic number. */
    fun onSecondaryValueChanged(value: String) =
        updateDraft(HealthField.SECONDARY_VALUE) { it.copy(secondaryValue = value) }

    /** Records a change to the symptom description. */
    fun onSymptomTextChanged(text: String) = updateDraft(HealthField.SYMPTOM_TEXT) { it.copy(symptomText = text) }

    /** Records the severity picked on the slider. */
    fun onSeverityChanged(severity: Int) = updateDraft(HealthField.SEVERITY) { it.copy(severity = severity) }

    /** Records the date picked for the reading. */
    fun onDateChanged(date: LocalDate) = updateDraft(HealthField.RECORDED_AT) { it.copy(date = date) }

    /** Records the time picked for the reading. */
    fun onTimeChanged(time: LocalTime) = updateDraft(HealthField.RECORDED_AT) { it.copy(time = time) }

    /**
     * Checks the form. If anything is invalid, marks those fields so the screen shows errors;
     * otherwise saves the entry and sets [AddHealthEntryUiState.isSaved].
     */
    fun save() {
        val state = _uiState.value
        if (state.isSaving || state.isSaved) return

        val draft = state.draft
        val recordedAt = draft.date.atTime(draft.time).atZone(clock.zone).toInstant()
        val invalid = validateHealthEntry(
            type = state.type,
            valueText = draft.value,
            secondaryValueText = draft.secondaryValue,
            symptomText = draft.symptomText,
            severity = draft.severity,
            recordedAt = recordedAt,
            now = clock.instant(),
        )
        if (invalid.isNotEmpty()) {
            _uiState.update { it.copy(invalidFields = invalid) }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            repository.add(draft.toEntry(state.type, recordedAt))
            _uiState.update { it.copy(isSaving = false, isSaved = true) }
        }
    }

    /** The type passed in by the list screen, and a saved draft or a new one set to now. */
    private fun initialState(): AddHealthEntryUiState {
        val typeName = savedStateHandle.get<String>(KEY_TYPE)
        val type = HealthEntryType.entries.find { it.name == typeName } ?: HealthEntryType.BLOOD_PRESSURE
        // Whole minutes, because the time picker cannot show seconds.
        val now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MINUTES)
        val draft = savedStateHandle[KEY_DRAFT] ?: HealthEntryDraft(date = now.toLocalDate(), time = now.toLocalTime())
        return AddHealthEntryUiState(type = type, draft = draft, today = now.toLocalDate())
    }

    /**
     * Applies [transform] to the draft, stores the result in [savedStateHandle], and clears
     * the error on [editedField], since the user is now fixing it.
     */
    private fun updateDraft(editedField: HealthField, transform: (HealthEntryDraft) -> HealthEntryDraft) {
        val draft = transform(_uiState.value.draft)
        savedStateHandle[KEY_DRAFT] = draft
        _uiState.update { it.copy(draft = draft, invalidFields = it.invalidFields - editedField) }
    }

    /**
     * Builds the row to store, keeping only the fields [type] uses. Only called after
     * [validateHealthEntry] passed, so the numbers are known to parse.
     */
    private fun HealthEntryDraft.toEntry(type: HealthEntryType, recordedAt: Instant): HealthEntry {
        val isSymptom = type == HealthEntryType.SYMPTOM
        return HealthEntry(
            type = type,
            value = if (isSymptom) null else parseDecimalInput(value),
            secondaryValue = if (type == HealthEntryType.BLOOD_PRESSURE) parseDecimalInput(secondaryValue) else null,
            text = if (isSymptom) symptomText.trim() else null,
            severity = if (isSymptom) severity else null,
            recordedAt = recordedAt,
        )
    }

    companion object {
        /** Intent extra and SavedStateHandle key holding the [HealthEntryType] name to log. */
        const val KEY_TYPE = "type"

        /** SavedStateHandle key for the [HealthEntryDraft]. */
        private const val KEY_DRAFT = "draft"

        /**
         * Creates this ViewModel with the shared repository and clock from [VisitWiseApp]'s
         * container and a SavedStateHandle that also holds the Activity's Intent extras.
         */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                AddHealthEntryViewModel(container.healthRepository, createSavedStateHandle(), container.clock)
            }
        }
    }
}
