package ca.kpu.visitwise.visits

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.Serializable
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/**
 * A follow-up added on the record form but not saved yet.
 *
 * @property dueDate Optional day it should be done by.
 */
data class FollowUpDraft(
    val text: String,
    val dueDate: LocalDate? = null,
) : Serializable {
    companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        private const val serialVersionUID = 1L
    }
}

/**
 * Everything typed on the record form so far, kept as typed.
 *
 * Serializable so the whole draft can be stored in a [SavedStateHandle] and survive rotation
 * and the system closing the app in the background. Every field type is itself Serializable.
 *
 * @property followUps Follow-ups already added to the list below the notes.
 * @property newFollowUpText Text in the "new follow-up" field, not yet added to the list.
 * @property newFollowUpDueDate Due date picked for the new follow-up, if any.
 * @property plannedVisitId The planned visit the user said they are recording, or null when this
 * is a new visit. Saving then completes that planned visit instead of adding another.
 * @property plannedPromptDismissed True once the user answered No to "Is this your planned
 * visit?", so the question is not asked again.
 */
data class VisitDraft(
    val date: LocalDate,
    val reason: String = "",
    val doctorName: String = "",
    val notes: String = "",
    val followUps: List<FollowUpDraft> = emptyList(),
    val newFollowUpText: String = "",
    val newFollowUpDueDate: LocalDate? = null,
    val plannedVisitId: Long? = null,
    val plannedPromptDismissed: Boolean = false,
) : Serializable {
    companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        private const val serialVersionUID = 1L
    }
}

/**
 * Everything the record-visit screen shows.
 *
 * @property today The latest date the date picker allows, since a recorded visit has happened.
 * @property plannedVisit The latest planned visit on or before today, if there is one.
 * @property invalidFields Fields to show an error on, filled when Save is pressed.
 * @property followUpError Why the new follow-up could not be added, or null.
 * @property isSaving True while the visit is being written, so Save cannot be pressed twice.
 * @property isSaved True once the visit is stored; the screen then closes.
 */
data class RecordVisitUiState(
    val draft: VisitDraft,
    val today: LocalDate,
    val plannedVisit: Visit? = null,
    val invalidFields: Set<VisitField> = emptySet(),
    val followUpError: ItemTextError? = null,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
) {
    /** True when the screen should ask "Is this your visit planned for ...?". */
    val showPlannedPrompt: Boolean
        get() = plannedVisit != null && draft.plannedVisitId == null && !draft.plannedPromptDismissed

    /** The planned visit the user confirmed they are recording, or null. */
    val linkedPlannedVisit: Visit?
        get() = plannedVisit?.takeIf { it.id == draft.plannedVisitId }
}

/**
 * Holds the record-visit form: keeps the typed input (also in [savedStateHandle]), offers to
 * complete a planned visit, checks the input on Save, and stores the visit with its follow-ups.
 *
 * The doctor's name is personal information: it is stored on this phone only and must never be
 * sent to the AI summary.
 *
 * @param clock Source of today's date and of the time stored as each record's createdAt;
 * tests pass a fixed clock.
 */
class RecordVisitViewModel(
    private val repository: VisitRepository,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState())

    /** The form's current state. */
    val uiState: StateFlow<RecordVisitUiState> = _uiState.asStateFlow()

    init {
        // Keeps the planned visit up to date for as long as the form is open.
        viewModelScope.launch {
            repository.observePlannedVisitToRecord(_uiState.value.today).collect { planned ->
                _uiState.update { it.copy(plannedVisit = planned) }
            }
        }
    }

    /** Records the date picked for the visit. */
    fun onDateChanged(date: LocalDate) = updateDraft(VisitField.DATE) { it.copy(date = date) }

    /** Records a change to the reason for the visit. */
    fun onReasonChanged(reason: String) = updateDraft(VisitField.REASON) { it.copy(reason = reason) }

    /** Records a change to the doctor's name. */
    fun onDoctorNameChanged(name: String) = updateDraft(VisitField.DOCTOR_NAME) { it.copy(doctorName = name) }

    /** Records a change to the notes. */
    fun onNotesChanged(notes: String) = updateDraft(VisitField.NOTES) { it.copy(notes = notes) }

    /** Records a change to the new follow-up's text and clears its error. */
    fun onNewFollowUpTextChanged(text: String) {
        updateDraft { it.copy(newFollowUpText = text) }
        _uiState.update { it.copy(followUpError = null) }
    }

    /** Records the new follow-up's due date, or clears it when [date] is null. */
    fun onNewFollowUpDueDateChanged(date: LocalDate?) = updateDraft { it.copy(newFollowUpDueDate = date) }

    /** Adds the new follow-up to the list if its text is valid, and empties the fields for the next one. */
    fun addFollowUp() {
        val draft = _uiState.value.draft
        val error = validateFollowUp(draft.newFollowUpText)
        if (error != null) {
            _uiState.update { it.copy(followUpError = error) }
            return
        }
        updateDraft { it.withNewFollowUpAdded() }
    }

    /** Removes the follow-up at [index] in the list. */
    fun removeFollowUp(index: Int) = updateDraft { draft ->
        draft.copy(followUps = draft.followUps.filterIndexed { i, _ -> i != index })
    }

    /**
     * The user said this is the planned visit: saving will complete it. The date is set to the
     * planned date, and the planned reason is used unless the user already typed one.
     */
    fun confirmPlannedVisit() {
        val planned = _uiState.value.plannedVisit ?: return
        updateDraft(VisitField.DATE) { draft ->
            draft.copy(
                plannedVisitId = planned.id,
                date = planned.date,
                reason = draft.reason.ifBlank { planned.reason },
            )
        }
    }

    /** The user said this is a different visit: stop asking, and save it as a new visit. */
    fun dismissPlannedVisit() = updateDraft { it.copy(plannedVisitId = null, plannedPromptDismissed = true) }

    /**
     * Checks the form. If anything is invalid, marks those fields so the screen shows errors;
     * otherwise saves the visit with its follow-ups and sets [RecordVisitUiState.isSaved].
     *
     * Text still in the new follow-up field is saved as a follow-up too, so it is not lost
     * when the user forgets to press Add.
     */
    fun save() {
        val state = _uiState.value
        if (state.isSaving || state.isSaved) return

        val draft = state.draft
        val invalid = validateVisitInput(
            status = VisitStatus.COMPLETED,
            date = draft.date,
            reason = draft.reason,
            today = state.today,
            doctorName = draft.doctorName,
            notes = draft.notes,
        )
        val followUpError = draft.newFollowUpText.takeIf { it.isNotBlank() }?.let(::validateFollowUp)
        if (invalid.isNotEmpty() || followUpError != null) {
            _uiState.update { it.copy(invalidFields = invalid, followUpError = followUpError) }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            store(draft.withNewFollowUpAdded(), state.linkedPlannedVisit)
            _uiState.update { it.copy(isSaving = false, isSaved = true) }
        }
    }

    /** Completes [plannedVisit] with the form's details, or adds a new visit when it is null. */
    private suspend fun store(draft: VisitDraft, plannedVisit: Visit?) {
        val now = clock.instant()
        val followUps = draft.followUps.map { it.toItem(now) }
        if (plannedVisit != null) {
            repository.completePlannedVisit(draft.applyTo(plannedVisit), followUps)
        } else {
            val newVisit = Visit(status = VisitStatus.COMPLETED, date = draft.date, reason = "", createdAt = now)
            repository.saveVisitWithItems(draft.applyTo(newVisit), followUps)
        }
    }

    /** A saved draft (after rotation or the app being closed), or a new one dated today. */
    private fun initialState(): RecordVisitUiState {
        val today = LocalDate.now(clock)
        val draft = savedStateHandle[KEY_DRAFT] ?: VisitDraft(date = today)
        return RecordVisitUiState(draft = draft, today = today)
    }

    /**
     * Applies [transform] to the draft, stores the result in [savedStateHandle], and clears the
     * error on [editedField], since the user is now fixing it.
     */
    private fun updateDraft(editedField: VisitField? = null, transform: (VisitDraft) -> VisitDraft) {
        val draft = transform(_uiState.value.draft)
        savedStateHandle[KEY_DRAFT] = draft
        _uiState.update { it.copy(draft = draft, invalidFields = it.invalidFields - setOfNotNull(editedField)) }
    }

    /** Moves the new follow-up (if any text was typed) into the list and empties its fields. */
    private fun VisitDraft.withNewFollowUpAdded(): VisitDraft {
        if (newFollowUpText.isBlank()) return this
        val added = FollowUpDraft(text = newFollowUpText.trim(), dueDate = newFollowUpDueDate)
        return copy(followUps = followUps + added, newFollowUpText = "", newFollowUpDueDate = null)
    }

    /**
     * Copies the form's details onto [visit] as a completed visit. Empty optional fields are
     * stored as null rather than as empty text.
     */
    private fun VisitDraft.applyTo(visit: Visit): Visit = visit.copy(
        status = VisitStatus.COMPLETED,
        date = date,
        reason = reason.trim(),
        doctorName = doctorName.trim().ifEmpty { null },
        notes = notes.trim().ifEmpty { null },
    )

    private fun FollowUpDraft.toItem(createdAt: Instant): VisitItem =
        VisitItem(type = VisitItemType.FOLLOW_UP, text = text, dueDate = dueDate, createdAt = createdAt)

    companion object {
        /** SavedStateHandle key for the [VisitDraft]. */
        private const val KEY_DRAFT = "visit_draft"

        /** Creates this ViewModel with the shared repository and clock from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                RecordVisitViewModel(container.visitRepository, createSavedStateHandle(), container.clock)
            }
        }
    }
}
