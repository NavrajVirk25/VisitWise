package ca.kpu.visitwise.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.local.VisitWithItems
import ca.kpu.visitwise.data.repository.AiServerStatus
import ca.kpu.visitwise.data.repository.AiSummaryRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * One recorded visit, as the AI tab lists it.
 *
 * @property status Whether it is summarised, can be, or has nothing to summarise.
 * @property overview The saved summary's first sentences, to preview on the card, or null.
 */
data class AiVisitItem(
    val visitId: Long,
    val date: LocalDate,
    val reason: String,
    val status: SummaryStatus,
    val overview: String? = null,
)

/** Whether the local AI is ready, or that it is still being checked (null). */
typealias AiServerCheck = AiServerStatus?

/**
 * Everything the AI tab shows.
 *
 * @property server Whether Ollama answers and has the model; null while checking.
 * @property model The model that writes summaries, for example "qwen2.5:7b".
 * @property visits Every recorded (completed) visit, newest first, with its summary status.
 * @property deletedVisit A visit deleted from its details screen, for the Undo Snackbar.
 */
data class AiUiState(
    val isLoading: Boolean = true,
    val server: AiServerCheck = null,
    val model: String = "",
    val visits: List<AiVisitItem> = emptyList(),
    val deletedVisit: VisitWithItems? = null,
) {
    /** How many visits have a saved summary. */
    val summarizedCount: Int get() = visits.count { it.status == SummaryStatus.SUMMARIZED }

    /** How many visits can be summarised but are not yet. */
    val readyCount: Int
        get() = visits.count {
            it.status == SummaryStatus.READY_FROM_TRANSCRIPT || it.status == SummaryStatus.READY_FROM_NOTES
        }

    /** How many visits have neither a transcript nor notes. */
    val emptyCount: Int get() = visits.count { it.status == SummaryStatus.NOTHING_TO_SUMMARIZE }
}

/**
 * Holds the AI tab: whether the local AI is ready, and every recorded visit with where it stands:
 * summarised (with a preview), ready to summarise, or with nothing to summarise. Opening a visit
 * goes to its details screen, where the summary is written and checked; a visit deleted there
 * is deleted here, with Undo, as on the Visits tab.
 */
class AiViewModel(
    private val aiRepository: AiSummaryRepository,
    private val visitRepository: VisitRepository,
) : ViewModel() {

    private val server = MutableStateFlow<AiServerCheck>(null)
    private val deletedVisit = MutableStateFlow<VisitWithItems?>(null)

    /** The running server check, so a second one is not started while it runs. */
    private var checkJob: Job? = null

    /** The tab's state, rebuilt whenever a visit changes or the server check finishes. */
    val uiState: StateFlow<AiUiState> =
        combine(visitRepository.observeCompletedVisits(), server, deletedVisit) { visits, status, deleted ->
            AiUiState(
                isLoading = false,
                server = status,
                model = aiRepository.model,
                visits = visits.map { (visit) ->
                    AiVisitItem(
                        visitId = visit.id,
                        date = visit.date,
                        reason = visit.reason,
                        status = summaryStatusOf(visit),
                        overview = visit.summaryJson?.let(VisitSummary::fromJson)?.overview?.ifBlank { null },
                    )
                },
                deletedVisit = deleted,
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            AiUiState(model = aiRepository.model),
        )

    /**
     * Asks Ollama whether it is running and has the model. Also used by the Check again button.
     * The screen calls it once the phone is allowed to reach the computer, so there is no
     * automatic check that would only time out.
     */
    fun checkServer() {
        checkJob?.cancel()
        server.value = null
        checkJob = viewModelScope.launch { server.value = aiRepository.checkServer() }
    }

    /** [checkServer], unless a check already ran or is running (for example after rotation). */
    fun checkServerIfNotChecked() {
        if (server.value == null && checkJob?.isActive != true) checkServer()
    }

    /** Deletes the visit with [visitId] and keeps a copy, so the screen can offer Undo. */
    fun delete(visitId: Long) {
        viewModelScope.launch {
            val saved = visitRepository.getVisit(visitId) ?: return@launch
            visitRepository.deleteVisit(saved.visit)
            deletedVisit.value = saved
        }
    }

    /** Puts back [saved] exactly as it was, for the Snackbar's Undo button. */
    fun undoDelete(saved: VisitWithItems) {
        viewModelScope.launch { visitRepository.saveVisitWithItems(saved.visit, saved.items) }
    }

    /** Called once the Snackbar for [AiUiState.deletedVisit] is on screen, so it shows once. */
    fun deletionShown() {
        deletedVisit.value = null
    }

    companion object {
        /** How long the query keeps running after the screen stops collecting. */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        /** Creates this ViewModel with the shared repositories from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                AiViewModel(container.aiSummaryRepository, container.visitRepository)
            }
        }
    }
}
