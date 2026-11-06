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
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.repository.DoseRepository
import ca.kpu.visitwise.data.repository.HealthRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import ca.kpu.visitwise.visits.ItemTextError
import ca.kpu.visitwise.visits.VisitField
import ca.kpu.visitwise.visits.validateQuestion
import ca.kpu.visitwise.visits.validateVisitInput
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.Serializable
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/**
 * What has been entered in the "plan your next visit" form, kept as typed.
 *
 * Serializable so it can be stored in a [SavedStateHandle] and survive the app being closed.
 *
 * @property date Day picked for the visit, or null until one is picked.
 * @property isEditing True when the form is changing the existing planned visit rather than
 * planning a new one.
 */
data class PlanDraft(
    val date: LocalDate? = null,
    val reason: String = "",
    val isEditing: Boolean = false,
) : Serializable {
    companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        private const val serialVersionUID = 1L
    }
}

/**
 * What has been typed in the question field, kept as typed.
 *
 * @property editingId ID of the question being changed, or null when the text is a new question.
 */
data class QuestionDraft(
    val text: String = "",
    val editingId: Long? = null,
) : Serializable {
    companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        private const val serialVersionUID = 1L
    }
}

/**
 * Everything the prepare-for-next-visit screen shows.
 *
 * @property today The earliest date a visit can be planned for.
 * @property isLoading True until the first data arrives, so nothing flashes before it loads.
 * @property plannedVisit The next planned visit, or null when none is planned.
 * @property questions Questions for [plannedVisit], or the unattached ones when none is planned.
 * @property sinceLastVisit What happened since the last completed visit, or null if there has
 * never been one.
 * @property planErrors Plan-form fields to show an error on, filled when Save is pressed.
 * @property questionError Why the typed question could not be saved, or null.
 * @property deletedQuestion A question that was just deleted, to confirm in a Snackbar with Undo.
 */
data class PrepareVisitUiState(
    val today: LocalDate,
    val isLoading: Boolean = true,
    val plannedVisit: Visit? = null,
    val questions: List<VisitItem> = emptyList(),
    val sinceLastVisit: SinceLastVisitSummary? = null,
    val planDraft: PlanDraft = PlanDraft(),
    val planErrors: Set<VisitField> = emptySet(),
    val questionDraft: QuestionDraft = QuestionDraft(),
    val questionError: ItemTextError? = null,
    val deletedQuestion: VisitItem? = null,
) {
    /** True when the plan form is shown: nothing is planned yet, or the plan is being changed. */
    val showPlanForm: Boolean get() = !isLoading && (plannedVisit == null || planDraft.isEditing)
}

/**
 * Holds the state of [PrepareVisitActivity]: the next planned visit, the questions for it, and
 * the "since your last visit" summary, with the actions that change them.
 *
 * The typed plan and question are kept in [savedStateHandle] so they survive rotation and the
 * system closing the app in the background.
 *
 * @param clock Source of today's date, of "now" for the summary, and of each new record's
 * createdAt; tests pass a fixed clock.
 */
class PrepareVisitViewModel(
    private val visitRepository: VisitRepository,
    private val doseRepository: DoseRepository,
    private val healthRepository: HealthRepository,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState())

    /** The screen's current state. */
    val uiState: StateFlow<PrepareVisitUiState> = _uiState.asStateFlow()

    init {
        // One collector for all the data, so isLoading turns false only when every part is ready.
        viewModelScope.launch {
            val today = _uiState.value.today
            combine(visitRepository.observeNextVisit(today), observeSinceLastVisit(clock.instant())) { next, since ->
                Pair(next, since)
            }.collect { (next, since) ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        plannedVisit = next.plannedVisit,
                        questions = next.questions,
                        sinceLastVisit = since,
                    )
                }
            }
        }
    }

    /** Records the date picked in the plan form. */
    fun onPlanDateChanged(date: LocalDate) = updatePlanDraft(VisitField.DATE) { it.copy(date = date) }

    /** Records a change to the reason in the plan form. */
    fun onPlanReasonChanged(reason: String) = updatePlanDraft(VisitField.REASON) { it.copy(reason = reason) }

    /** Opens the plan form filled with the planned visit's details, to change them. */
    fun editPlannedVisit() {
        val planned = _uiState.value.plannedVisit ?: return
        updatePlanDraft { PlanDraft(date = planned.date, reason = planned.reason, isEditing = true) }
    }

    /** Closes the plan form without saving the changes. */
    fun cancelEditingPlan() = resetPlanDraft()

    /**
     * Checks the plan form and, if it is valid, saves it: changes the planned visit when editing,
     * otherwise plans a new visit, which also attaches the unattached questions to it.
     */
    fun savePlan() {
        val state = _uiState.value
        val draft = state.planDraft
        val invalid = validateVisitInput(VisitStatus.PLANNED, draft.date, draft.reason, state.today)
        val date = draft.date
        if (invalid.isNotEmpty() || date == null) {
            _uiState.update { it.copy(planErrors = invalid) }
            return
        }
        val reason = draft.reason.trim()
        val planned = state.plannedVisit
        resetPlanDraft()
        viewModelScope.launch {
            if (draft.isEditing && planned != null) {
                visitRepository.updateVisit(planned.copy(date = date, reason = reason))
            } else {
                val visit = Visit(status = VisitStatus.PLANNED, date = date, reason = reason, createdAt = clock.instant())
                visitRepository.planVisit(visit)
            }
        }
    }

    /** Removes the planned visit. Its questions are kept for the next visit that is planned. */
    fun clearPlannedVisit() {
        val planned = _uiState.value.plannedVisit ?: return
        resetPlanDraft()
        viewModelScope.launch { visitRepository.clearPlannedVisit(planned) }
    }

    /** Records a change to the question being typed, and clears its error. */
    fun onQuestionTextChanged(text: String) {
        updateQuestionDraft { it.copy(text = text) }
        _uiState.update { it.copy(questionError = null) }
    }

    /** Puts [question]'s text in the question field, so saving it changes that question. */
    fun startEditingQuestion(question: VisitItem) =
        updateQuestionDraft { QuestionDraft(text = question.text, editingId = question.id) }

    /** Empties the question field without saving the changes. */
    fun cancelEditingQuestion() {
        updateQuestionDraft { QuestionDraft() }
        _uiState.update { it.copy(questionError = null) }
    }

    /**
     * Checks the typed question and, if it is valid, saves it: changes the question being edited,
     * or adds a new one to the planned visit (or unattached when none is planned).
     */
    fun saveQuestion() {
        val state = _uiState.value
        val draft = state.questionDraft
        val error = validateQuestion(draft.text)
        if (error != null) {
            _uiState.update { it.copy(questionError = error) }
            return
        }
        val text = draft.text.trim()
        val edited = state.questions.find { it.id == draft.editingId }
        updateQuestionDraft { QuestionDraft() }
        viewModelScope.launch {
            if (edited != null) {
                visitRepository.updateItem(edited.copy(text = text))
            } else {
                visitRepository.addItem(newQuestion(text, state.plannedVisit))
            }
        }
    }

    /** Ticks [question] as asked, or unticks it. Saved straight away. */
    fun setQuestionAsked(question: VisitItem, asked: Boolean) {
        viewModelScope.launch { visitRepository.setItemDone(question, asked) }
    }

    /** Deletes [question]; the screen then offers Undo through [PrepareVisitUiState.deletedQuestion]. */
    fun deleteQuestion(question: VisitItem) {
        if (_uiState.value.questionDraft.editingId == question.id) cancelEditingQuestion()
        viewModelScope.launch {
            visitRepository.deleteItem(question)
            _uiState.update { it.copy(deletedQuestion = question) }
        }
    }

    /**
     * Puts back [question] with its old ID, for the Snackbar's Undo button. It goes to the visit
     * planned now, in case the plan changed since it was deleted.
     */
    fun undoDeleteQuestion(question: VisitItem) {
        val visitId = _uiState.value.plannedVisit?.id
        viewModelScope.launch { visitRepository.addItem(question.copy(visitId = visitId)) }
    }

    /** Called once the Snackbar for [PrepareVisitUiState.deletedQuestion] is on screen, so it shows once. */
    fun deletionShown() {
        _uiState.update { it.copy(deletedQuestion = null) }
    }

    /**
     * The "since your last visit" summary, rebuilt when anything it uses changes. Each new last
     * visit starts fresh queries for its own period.
     */
    // flatMapLatest is still marked experimental, though it is widely used and stable in practice.
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeSinceLastVisit(now: Instant): Flow<SinceLastVisitSummary?> =
        visitRepository.observeLastCompletedVisit().flatMapLatest { lastVisit ->
            if (lastVisit == null) {
                flowOf(null)
            } else {
                combine(
                    doseRepository.observeFromDay(lastVisit.date, now),
                    healthRepository.observeSince(sinceLastVisitStart(lastVisit.date, clock.zone)),
                    visitRepository.observeOpenFollowUps(),
                ) { doses, entries, followUps ->
                    sinceLastVisitSummary(lastVisit, doses.medications, doses.logs, entries, followUps, now, clock.zone)
                }
            }
        }

    private fun newQuestion(text: String, plannedVisit: Visit?): VisitItem =
        VisitItem(
            visitId = plannedVisit?.id,
            type = VisitItemType.QUESTION,
            text = text,
            createdAt = clock.instant(),
        )

    /** Saved drafts (after rotation or the app being closed), or empty ones. */
    private fun initialState(): PrepareVisitUiState =
        PrepareVisitUiState(
            today = LocalDate.now(clock),
            planDraft = savedStateHandle[KEY_PLAN_DRAFT] ?: PlanDraft(),
            questionDraft = savedStateHandle[KEY_QUESTION_DRAFT] ?: QuestionDraft(),
        )

    /**
     * Applies [transform] to the plan draft, stores the result in [savedStateHandle], and clears
     * the error on [editedField], since the user is now fixing it.
     */
    private fun updatePlanDraft(editedField: VisitField? = null, transform: (PlanDraft) -> PlanDraft) {
        val draft = transform(_uiState.value.planDraft)
        savedStateHandle[KEY_PLAN_DRAFT] = draft
        _uiState.update { it.copy(planDraft = draft, planErrors = it.planErrors - setOfNotNull(editedField)) }
    }

    private fun resetPlanDraft() {
        updatePlanDraft { PlanDraft() }
        _uiState.update { it.copy(planErrors = emptySet()) }
    }

    private fun updateQuestionDraft(transform: (QuestionDraft) -> QuestionDraft) {
        val draft = transform(_uiState.value.questionDraft)
        savedStateHandle[KEY_QUESTION_DRAFT] = draft
        _uiState.update { it.copy(questionDraft = draft) }
    }

    companion object {
        /** SavedStateHandle key for the [PlanDraft]. */
        private const val KEY_PLAN_DRAFT = "plan_draft"

        /** SavedStateHandle key for the [QuestionDraft]. */
        private const val KEY_QUESTION_DRAFT = "question_draft"

        /** Creates this ViewModel with the shared repositories and clock from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                PrepareVisitViewModel(
                    visitRepository = container.visitRepository,
                    doseRepository = container.doseRepository,
                    healthRepository = container.healthRepository,
                    savedStateHandle = createSavedStateHandle(),
                    clock = container.clock,
                )
            }
        }
    }
}
