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
import ca.kpu.visitwise.data.local.VisitWithItems
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Everything the visit detail screen shows.
 *
 * @property isLoading True until the visit has been read.
 * @property visit The visit, or null once loading finished and it no longer exists.
 * @property followUps The visit's follow-ups, in the order they were added.
 * @property questions The questions that were written for this visit.
 */
data class VisitDetailUiState(
    val isLoading: Boolean = true,
    val visit: Visit? = null,
    val followUps: List<VisitItem> = emptyList(),
    val questions: List<VisitItem> = emptyList(),
) {
    /** True when the visit was not found, for example because it was deleted; the screen closes. */
    val isMissing: Boolean get() = !isLoading && visit == null
}

/**
 * Holds the state of [VisitDetailActivity]: one visit with its follow-ups and questions, and
 * ticking an item done.
 *
 * @param savedStateHandle Holds the visit's ID from the Intent that opened the screen.
 */
class VisitDetailViewModel(
    private val repository: VisitRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val visitId: Long = savedStateHandle[KEY_VISIT_ID] ?: NO_VISIT_ID

    /** The screen's state, rebuilt whenever the visit or one of its items changes. */
    val uiState: StateFlow<VisitDetailUiState> =
        repository.observeVisit(visitId)
            .map(::toUiState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), VisitDetailUiState())

    /** Ticks [item] as done (or asked) or unticks it. The change is saved straight away. */
    fun setDone(item: VisitItem, done: Boolean) {
        viewModelScope.launch { repository.setItemDone(item, done) }
    }

    private fun toUiState(visit: VisitWithItems?): VisitDetailUiState =
        VisitDetailUiState(
            isLoading = false,
            visit = visit?.visit,
            followUps = visit?.items.orEmpty().filter { it.type == VisitItemType.FOLLOW_UP },
            questions = visit?.items.orEmpty().filter { it.type == VisitItemType.QUESTION },
        )

    companion object {
        /** Intent extra and SavedStateHandle key holding the ID of the visit to show. */
        const val KEY_VISIT_ID = "visit_id"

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
                VisitDetailViewModel(container.visitRepository, createSavedStateHandle())
            }
        }
    }
}
