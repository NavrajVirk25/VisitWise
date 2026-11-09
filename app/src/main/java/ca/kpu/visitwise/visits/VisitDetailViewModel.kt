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
import ca.kpu.visitwise.ai.SummaryDraft
import ca.kpu.visitwise.ai.SummaryField
import ca.kpu.visitwise.ai.VisitSummary
import ca.kpu.visitwise.ai.scrubForAi
import ca.kpu.visitwise.ai.summarySourceOf
import ca.kpu.visitwise.ai.with
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitWithItems
import ca.kpu.visitwise.data.repository.AiProblem
import ca.kpu.visitwise.data.repository.AiSummaryRepository
import ca.kpu.visitwise.data.repository.AiSummaryResult
import ca.kpu.visitwise.data.repository.ProfileRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where asking the AI for a summary is up to. */
sealed interface AiSummaryStep {
    /** Not asking: the screen shows the saved summary, the draft, or the Summarize button. */
    data object Idle : AiSummaryStep

    /** Waiting for the AI on the computer. */
    data object Working : AiSummaryStep

    /** The last attempt failed for [problem]. */
    data class Failed(val problem: AiProblem) : AiSummaryStep
}

/**
 * Everything the visit detail screen shows.
 *
 * @property isLoading True until the visit has been read.
 * @property visit The visit, or null once loading finished and it no longer exists.
 * @property followUps The visit's follow-ups, in the order they were added.
 * @property questions The questions that were written for this visit.
 * @property summary The saved plain-language summary, or null.
 * @property summaryDraft An AI summary the patient is checking before saving, or null.
 * @property aiStep Whether the AI is being asked, or why it last failed.
 * @property aiModel The AI model that writes summaries, for messages such as how to download it.
 */
data class VisitDetailUiState(
    val isLoading: Boolean = true,
    val visit: Visit? = null,
    val followUps: List<VisitItem> = emptyList(),
    val questions: List<VisitItem> = emptyList(),
    val summary: VisitSummary? = null,
    val summaryDraft: SummaryDraft? = null,
    val aiStep: AiSummaryStep = AiSummaryStep.Idle,
    val aiModel: String = "",
) {
    /** True when the visit was not found, for example because it was deleted; the screen closes. */
    val isMissing: Boolean get() = !isLoading && visit == null

    /** True when the visit has a transcript or notes the AI can summarise. */
    val canSummarize: Boolean get() = visit?.let(::summarySourceOf) != null

    /** True when there is no transcript, so the AI would summarise the patient's notes instead. */
    val summarizesNotes: Boolean get() = visit?.let(::summarySourceOf)?.isTranscript == false
}

/**
 * Holds the state of [VisitDetailActivity]: one visit with its follow-ups and questions,
 * ticking an item done, and its plain-language AI summary.
 *
 * The summary is written by the local AI from the transcript, after names, contact details and
 * ID numbers are removed ([scrubForAi]); doses and readings are kept. The patient checks and can correct it before it is saved, because a
 * model can mishear or misunderstand; nothing the AI writes is saved unseen.
 *
 * @param savedStateHandle Holds the visit's ID from the Intent that opened the screen, and the
 * summary draft, so a half-checked summary survives rotation and the app being closed.
 */
class VisitDetailViewModel(
    private val repository: VisitRepository,
    private val aiRepository: AiSummaryRepository,
    private val profileRepository: ProfileRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val visitId: Long = savedStateHandle[KEY_VISIT_ID] ?: NO_VISIT_ID

    /** The summary draft and the AI step, which belong to this screen rather than the database. */
    private val aiState = MutableStateFlow(
        AiState(draft = savedStateHandle[KEY_SUMMARY_DRAFT], step = AiSummaryStep.Idle),
    )

    /** The screen's state, rebuilt whenever the visit, one of its items or the summary changes. */
    val uiState: StateFlow<VisitDetailUiState> =
        combine(repository.observeVisit(visitId), aiState, ::toUiState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), VisitDetailUiState())

    /**
     * Asks the AI to summarise the transcript, or the patient's notes when there is no
     * transcript. On success the summary becomes a draft for the patient to check; nothing is
     * saved yet.
     *
     * The visit is read from the database rather than the screen's state, so this also works
     * straight after the screen opens (the AI tab's Summarize button), before the state loads.
     */
    fun summarize() {
        if (aiState.value.step == AiSummaryStep.Working) return
        aiState.update { it.copy(step = AiSummaryStep.Working) }
        viewModelScope.launch {
            val visit = repository.getVisit(visitId)?.visit
            val source = visit?.let(::summarySourceOf)
            if (source == null) {
                aiState.update { it.copy(step = AiSummaryStep.Idle) }
                return@launch
            }
            val firstName = profileRepository.observeProfile().first().firstName
            val scrubbed = scrubForAi(source.text, listOfNotNull(firstName), listOfNotNull(visit.doctorName))
            when (val result = aiRepository.summarize(scrubbed, fromNotes = !source.isTranscript)) {
                is AiSummaryResult.Success -> {
                    setDraft(result.summary.toDraft())
                    aiState.update { it.copy(step = AiSummaryStep.Idle) }
                }
                is AiSummaryResult.Failed -> aiState.update { it.copy(step = AiSummaryStep.Failed(result.problem)) }
            }
        }
    }

    /** Records the patient's correction to one part of the draft. */
    fun onDraftChanged(field: SummaryField, text: String) {
        val draft = aiState.value.draft ?: return
        setDraft(draft.with(field, text))
    }

    /** Opens the saved summary as a draft, so the patient can correct it. */
    fun editSummary() {
        uiState.value.summary?.let { setDraft(it.toDraft()) }
    }

    /**
     * Saves the checked draft as the visit's summary. A draft the patient emptied completely
     * removes the summary instead.
     */
    fun saveSummary() {
        val visit = uiState.value.visit ?: return
        val summary = aiState.value.draft?.toSummary() ?: return
        viewModelScope.launch {
            repository.updateVisit(visit.copy(summaryJson = summary.takeUnless { it.isEmpty }?.toJson()))
            setDraft(null)
        }
    }

    /** Throws the draft away; a saved summary, if any, stays as it was. */
    fun discardDraft() {
        setDraft(null)
        aiState.update { it.copy(step = AiSummaryStep.Idle) }
    }

    /** Keeps [draft] in memory and in the saved state, or clears both when it is null. */
    private fun setDraft(draft: SummaryDraft?) {
        savedStateHandle[KEY_SUMMARY_DRAFT] = draft
        aiState.update { it.copy(draft = draft) }
    }

    /** Ticks [item] as done (or asked) or unticks it. The change is saved straight away. */
    fun setDone(item: VisitItem, done: Boolean) {
        viewModelScope.launch { repository.setItemDone(item, done) }
    }

    private fun toUiState(visit: VisitWithItems?, ai: AiState): VisitDetailUiState =
        VisitDetailUiState(
            isLoading = false,
            visit = visit?.visit,
            followUps = visit?.items.orEmpty().filter { it.type == VisitItemType.FOLLOW_UP },
            questions = visit?.items.orEmpty().filter { it.type == VisitItemType.QUESTION },
            summary = visit?.visit?.summaryJson?.let(VisitSummary::fromJson),
            summaryDraft = ai.draft,
            aiStep = ai.step,
            aiModel = aiRepository.model,
        )

    /** The parts of the state that come from asking the AI, not from the database. */
    private data class AiState(val draft: SummaryDraft?, val step: AiSummaryStep)

    companion object {
        /** Intent extra and SavedStateHandle key holding the ID of the visit to show. */
        const val KEY_VISIT_ID = "visit_id"

        /** SavedStateHandle key for the [SummaryDraft] being checked. */
        private const val KEY_SUMMARY_DRAFT = "summary_draft"

        /** Used when no ID was passed. Room never gives a row this ID, so nothing is found. */
        private const val NO_VISIT_ID = 0L

        /** How long the query keeps running after the screen stops collecting. */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        /**
         * Creates this ViewModel with the shared repository from [VisitWiseApp]'s container and
         * a SavedStateHandle that also holds the Activity's Intent extras.
         */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                VisitDetailViewModel(
                    container.visitRepository,
                    container.aiSummaryRepository,
                    container.profileRepository,
                    createSavedStateHandle(),
                )
            }
        }
    }
}
