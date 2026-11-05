package ca.kpu.visitwise.medications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.repository.MedicationRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

/**
 * One card in the medication list.
 *
 * @property refillDate Last day the supply covers, or null when the quantity on hand is unknown.
 * @property refillSoon True when [refillDate] is a week away or less, so the card warns.
 */
data class MedicationListItem(
    val medication: Medication,
    val refillDate: LocalDate?,
    val refillSoon: Boolean,
)

/**
 * Everything the medication list screen shows.
 *
 * @property isLoading True until the first list arrives from the database, so the empty
 * state does not flash on screen before the medications load.
 */
data class MedicationsUiState(
    val isLoading: Boolean = true,
    val items: List<MedicationListItem> = emptyList(),
) {
    /** True once loading has finished and there are no active medications. */
    val isEmpty: Boolean get() = !isLoading && items.isEmpty()
}

/**
 * Holds the state of [MedicationsActivity]: the active medications with their refill dates,
 * and the stop and delete actions.
 *
 * @param clock Source of "today" for refill dates; tests pass a fixed clock.
 */
class MedicationsViewModel(
    private val repository: MedicationRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

    /**
     * The list screen's state, rebuilt whenever the medications table changes.
     *
     * WhileSubscribed keeps the database query running for 5 seconds after the screen stops,
     * so a rotation does not restart it, but a longer trip away does, which also refreshes
     * "today" for the refill dates.
     */
    val uiState: StateFlow<MedicationsUiState> = repository.observeActive()
        .map { medications ->
            val today = LocalDate.now(clock)
            MedicationsUiState(isLoading = false, items = medications.map { toListItem(it, today) })
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), MedicationsUiState())

    /** Moves [medication] off the active list; it stays in the database for history. */
    fun stopTaking(medication: Medication) {
        viewModelScope.launch { repository.stop(medication) }
    }

    /** Permanently deletes [medication]. */
    fun delete(medication: Medication) {
        viewModelScope.launch { repository.delete(medication) }
    }

    private fun toListItem(medication: Medication, today: LocalDate): MedicationListItem {
        val refill = refillDate(
            quantityOnHand = medication.quantityOnHand,
            doseAmount = medication.doseAmount,
            dosesPerDay = medication.dosesPerDay,
            today = today,
        )
        return MedicationListItem(
            medication = medication,
            refillDate = refill,
            refillSoon = refill != null && needsRefillSoon(refill, today),
        )
    }

    companion object {
        /** How long the query keeps running after the screen stops collecting. */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        /** Creates this ViewModel with the shared repository from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as VisitWiseApp
                MedicationsViewModel(app.container.medicationRepository)
            }
        }
    }
}
