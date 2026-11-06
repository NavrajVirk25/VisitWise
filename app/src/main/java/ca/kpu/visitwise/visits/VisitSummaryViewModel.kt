package ca.kpu.visitwise.visits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitWithItems
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * One card in the visit list.
 *
 * @property followUpsDone How many of the visit's follow-ups are ticked as done.
 * @property followUpsTotal How many follow-ups the visit has.
 */
data class VisitListItem(
    val visit: Visit,
    val followUpsDone: Int,
    val followUpsTotal: Int,
)

/**
 * Everything the visit list shows.
 *
 * @property isLoading True until the first list arrives, so the empty state does not flash.
 * @property items Completed visits, newest first.
 * @property deletedVisit A visit that was just deleted, with its items, to confirm in a
 * Snackbar whose Undo puts it back.
 */
data class VisitSummaryUiState(
    val isLoading: Boolean = true,
    val items: List<VisitListItem> = emptyList(),
    val deletedVisit: VisitWithItems? = null,
) {
    /** True once loading has finished and no visit has been recorded. */
    val isEmpty: Boolean get() = !isLoading && items.isEmpty()
}

/** Holds the state of [VisitSummaryActivity]: the completed visits, and delete with Undo. */
class VisitSummaryViewModel(private val repository: VisitRepository) : ViewModel() {

    private val deletedVisit = MutableStateFlow<VisitWithItems?>(null)

    /**
     * The list's state, rebuilt whenever a visit or one of its items changes.
     *
     * WhileSubscribed keeps the query running for 5 seconds after the screen stops, so a
     * rotation does not restart it, but a longer trip away does.
     */
    val uiState: StateFlow<VisitSummaryUiState> =
        combine(repository.observeCompletedVisits(), deletedVisit) { visits, deleted ->
            VisitSummaryUiState(isLoading = false, items = visits.map(::toListItem), deletedVisit = deleted)
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), VisitSummaryUiState())

    /**
     * Deletes the visit with [visitId] and its items. A copy is kept first, so the screen can
     * offer Undo through [VisitSummaryUiState.deletedVisit].
     */
    fun delete(visitId: Long) {
        viewModelScope.launch {
            val saved = repository.getVisit(visitId) ?: return@launch
            repository.deleteVisit(saved.visit)
            deletedVisit.value = saved
        }
    }

    /** Puts back [saved] exactly as it was, with the same IDs, for the Snackbar's Undo button. */
    fun undoDelete(saved: VisitWithItems) {
        viewModelScope.launch { repository.saveVisitWithItems(saved.visit, saved.items) }
    }

    /** Called once the Snackbar for [VisitSummaryUiState.deletedVisit] is on screen, so it shows once. */
    fun deletionShown() {
        deletedVisit.value = null
    }

    private fun toListItem(visit: VisitWithItems): VisitListItem {
        val followUps = visit.items.filter { it.type == VisitItemType.FOLLOW_UP }
        return VisitListItem(
            visit = visit.visit,
            followUpsDone = followUps.count { it.done },
            followUpsTotal = followUps.size,
        )
    }

    companion object {
        /** How long the query keeps running after the screen stops collecting. */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        /** Creates this ViewModel with the shared repository from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                VisitSummaryViewModel(container.visitRepository)
            }
        }
    }
}
