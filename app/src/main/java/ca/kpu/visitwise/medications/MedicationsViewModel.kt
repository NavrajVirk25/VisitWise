package ca.kpu.visitwise.medications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.repository.DoseChange
import ca.kpu.visitwise.data.repository.DoseRepository
import ca.kpu.visitwise.data.repository.MedicationRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

/**
 * One card in the medication list.
 *
 * @property refillDate Last day the supply covers, or null when the quantity on hand is unknown.
 * @property refillSoon True when [refillDate] is a week away or less, so the card warns.
 * @property todayDoses This medication's doses today, earliest first, shown as chips.
 * @property weeklyAdherencePercent Adherence over the last 7 days, or null when no dose was due.
 */
data class MedicationListItem(
    val medication: Medication,
    val refillDate: LocalDate?,
    val refillSoon: Boolean,
    val todayDoses: List<TodayDose>,
    val weeklyAdherencePercent: Int?,
)

/**
 * Everything the medication list screen shows.
 *
 * @property isLoading True until the first list arrives from the database, so the empty
 * state does not flash on screen before the medications load.
 * @property lastChange A dose change to confirm with a Snackbar, or null.
 */
data class MedicationsUiState(
    val isLoading: Boolean = true,
    val items: List<MedicationListItem> = emptyList(),
    val lastChange: DoseChange? = null,
) {
    /** True once loading has finished and there are no active medications. */
    val isEmpty: Boolean get() = !isLoading && items.isEmpty()
}

/**
 * Holds the state of [MedicationsActivity]: the active medications with their refill dates,
 * today's doses and weekly adherence, and the stop, delete and dose-logging actions.
 *
 * @param clock Source of "now" for refill dates and dose states; tests pass a fixed clock.
 */
class MedicationsViewModel(
    private val medicationRepository: MedicationRepository,
    doseRepository: DoseRepository,
    clock: Clock,
) : ViewModel() {

    private val doseActions = DoseLogActions(doseRepository, viewModelScope)

    /**
     * The list screen's state, rebuilt whenever the medications or dose logs change, and every
     * minute so upcoming doses turn into missed ones on time.
     *
     * WhileSubscribed keeps the queries running for 5 seconds after the screen stops, so a
     * rotation does not restart them, but a longer trip away does.
     */
    val uiState: StateFlow<MedicationsUiState> =
        combine(observeDoseOverview(doseRepository, clock), doseActions.lastChange) { overview, change ->
            MedicationsUiState(
                isLoading = false,
                items = overview.medications.map { toListItem(it, overview) },
                lastChange = change,
            )
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), MedicationsUiState())

    /**
     * Moves the medication with [medicationId] off the active list; it stays in the database for
     * history. Does nothing if it no longer exists.
     *
     * Takes an ID, not a Medication, because it is called from a confirmation dialog that can
     * outlive this screen: the row is read again so the latest copy is changed.
     */
    fun stopTaking(medicationId: Long) {
        viewModelScope.launch {
            medicationRepository.getById(medicationId)?.let { medicationRepository.stop(it) }
        }
    }

    /**
     * Permanently deletes the medication with [medicationId]. Does nothing if it no longer exists.
     * Takes an ID for the same reason as [stopTaking].
     */
    fun delete(medicationId: Long) {
        viewModelScope.launch {
            medicationRepository.getById(medicationId)?.let { medicationRepository.delete(it) }
        }
    }

    /**
     * A tap on a dose chip: an upcoming, due or missed dose is marked taken, and a taken or
     * skipped dose has its log removed, so one tap always reverses the last one.
     */
    fun onDoseClick(dose: TodayDose) {
        when (dose.state) {
            DoseState.UPCOMING, DoseState.DUE, DoseState.MISSED -> doseActions.markTaken(dose)
            DoseState.TAKEN, DoseState.SKIPPED -> doseActions.clear(dose)
        }
    }

    /** Reverses [change], for the Snackbar's Undo button. */
    fun undo(change: DoseChange) = doseActions.undo(change)

    /** Called once the Snackbar for [MedicationsUiState.lastChange] is on screen. */
    fun changeShown() = doseActions.changeShown()

    private fun toListItem(medication: Medication, overview: DoseOverview): MedicationListItem {
        val refill = refillDate(medication, overview.today)
        return MedicationListItem(
            medication = medication,
            refillDate = refill,
            refillSoon = refill != null && needsRefillSoon(refill, overview.today),
            todayDoses = overview.todayDoses.filter { it.medication.id == medication.id },
            weeklyAdherencePercent = overview.weeklyAdherenceByMedication[medication.id],
        )
    }

    companion object {
        /** How long the query keeps running after the screen stops collecting. */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        /** Creates this ViewModel with the shared repositories and clock from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                MedicationsViewModel(
                    container.medicationRepository,
                    container.doseRepository,
                    container.clock,
                )
            }
        }
    }
}
