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
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.repository.HealthRepository
import ca.kpu.visitwise.data.repository.Profile
import ca.kpu.visitwise.data.repository.ProfileRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

/** One row in the health log list: an entry and how it compares with the usual range. */
data class HealthLogItem(
    val entry: HealthEntry,
    val flag: HealthFlag,
)

/**
 * Everything the health log screen shows.
 *
 * @property selectedType The type picked in the filter chips; only its entries are shown.
 * @property isLoading True until the first list arrives from the database, so the empty
 * state does not flash on screen before the entries load.
 * @property items Entries of [selectedType], newest first.
 * @property summary The summary card's numbers, or null while loading.
 * @property deletedEntry An entry that was just deleted, to confirm in a Snackbar with Undo.
 * @property bmi BMI from the latest weight, or null unless weight is selected, a weight and a
 * height are known, and the adult ranges apply to the patient's age.
 * @property chart The last 30 days of [selectedType] for the trend chart, or null while loading
 * and for symptoms.
 */
data class HealthLogUiState(
    val selectedType: HealthEntryType = HealthEntryType.BLOOD_PRESSURE,
    val isLoading: Boolean = true,
    val items: List<HealthLogItem> = emptyList(),
    val summary: HealthSummary? = null,
    val deletedEntry: HealthEntry? = null,
    val bmi: BmiReading? = null,
    val chart: TrendChart? = null,
) {
    /** True once loading has finished and there are no entries of [selectedType]. */
    val isEmpty: Boolean get() = !isLoading && items.isEmpty()
}

/**
 * Holds the state of [HealthLogActivity]: the selected type, its entries with their flags, the
 * summary, and the delete and undo actions.
 *
 * @param savedStateHandle Keeps the selected type, so it survives the system closing the app
 * in the background.
 * @param clock Source of "now" for the 7-day summary and the 30-day chart, and of the time zone
 * the chart counts days in; tests pass a fixed clock.
 */
class HealthLogViewModel(
    private val repository: HealthRepository,
    profileRepository: ProfileRepository,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock,
) : ViewModel() {

    private val selectedType: StateFlow<HealthEntryType> =
        savedStateHandle.getStateFlow(KEY_SELECTED_TYPE, HealthEntryType.BLOOD_PRESSURE)

    private val deletedEntry = MutableStateFlow<HealthEntry?>(null)

    /**
     * The screen's state, rebuilt whenever the selected type, its entries or the profile change.
     *
     * WhileSubscribed keeps the query running for 5 seconds after the screen stops, so a
     * rotation does not restart it, but a longer trip away does.
     */
    val uiState: StateFlow<HealthLogUiState> =
        combine(
            observeEntriesOfSelectedType(),
            deletedEntry,
            profileRepository.observeProfile(),
        ) { state, deleted, profile ->
            state.copy(deletedEntry = deleted, bmi = bmiFor(state, profile))
        }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                HealthLogUiState(selectedType = selectedType.value),
            )

    /** Shows the entries of [type]. */
    fun selectType(type: HealthEntryType) {
        savedStateHandle[KEY_SELECTED_TYPE] = type
    }

    /** Deletes [entry]; the screen then offers Undo through [HealthLogUiState.deletedEntry]. */
    fun delete(entry: HealthEntry) {
        viewModelScope.launch {
            repository.delete(entry)
            deletedEntry.value = entry
        }
    }

    /** Puts back [entry] exactly as it was, for the Snackbar's Undo button. */
    fun undoDelete(entry: HealthEntry) {
        viewModelScope.launch { repository.add(entry) }
    }

    /** Called once the Snackbar for [HealthLogUiState.deletedEntry] is on screen, so it shows once. */
    fun deletionShown() {
        deletedEntry.value = null
    }

    /** The loaded state for whichever type is selected, switching queries when the type changes. */
    // flatMapLatest is still marked experimental, though it is widely used and stable in practice.
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeEntriesOfSelectedType(): Flow<HealthLogUiState> =
        selectedType.flatMapLatest { type ->
            // flatMapLatest stops the previous type's query as soon as another type is picked.
            repository.observeByType(type).map { entries -> loadedState(type, entries) }
        }

    /** BMI from the latest weight in [state], or null if it does not apply or a number is missing. */
    private fun bmiFor(state: HealthLogUiState, profile: Profile): BmiReading? {
        val heightCm = profile.heightCm
        if (state.selectedType != HealthEntryType.WEIGHT || heightCm == null) return null
        if (!adultBmiApplies(profile.birthYear, LocalDate.now(clock))) return null
        val weightKg = state.summary?.latest?.value ?: return null
        return bmiReading(weightKg, heightCm)
    }

    private fun loadedState(type: HealthEntryType, entries: List<HealthEntry>): HealthLogUiState {
        // One "now" for both, so the summary and the chart never disagree about a reading.
        val now = clock.instant()
        return HealthLogUiState(
            selectedType = type,
            isLoading = false,
            items = entries.map { HealthLogItem(it, flagFor(it)) },
            summary = summarize(entries, type, now),
            chart = trendChart(entries, type, now, clock.zone),
        )
    }

    companion object {
        /** How long the query keeps running after the screen stops collecting. */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        /** SavedStateHandle key for the selected [HealthEntryType]. */
        private const val KEY_SELECTED_TYPE = "selected_type"

        /**
         * Creates this ViewModel with the shared repository and clock from [VisitWiseApp]'s
         * container and a SavedStateHandle tied to the Activity's saved state.
         */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                HealthLogViewModel(
                    container.healthRepository,
                    container.profileRepository,
                    createSavedStateHandle(),
                    container.clock,
                )
            }
        }
    }
}
