package ca.kpu.visitwise.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.core.minuteTicker
import ca.kpu.visitwise.data.local.DuplicateIngredient
import ca.kpu.visitwise.data.repository.DoseChange
import ca.kpu.visitwise.data.repository.DoseRepository
import ca.kpu.visitwise.data.repository.MedicationRepository
import ca.kpu.visitwise.data.repository.NextVisit
import ca.kpu.visitwise.data.repository.ProfileRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import ca.kpu.visitwise.medications.AllergyMatch
import ca.kpu.visitwise.medications.DoseLogActions
import ca.kpu.visitwise.medications.DoseOverview
import ca.kpu.visitwise.medications.DoseState
import ca.kpu.visitwise.medications.TodayDose
import ca.kpu.visitwise.medications.allergyMatches
import ca.kpu.visitwise.medications.needsRefillSoon
import ca.kpu.visitwise.medications.observeDoseOverview
import ca.kpu.visitwise.medications.refillDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate

/** A medication that runs out within a week, shown in Home's alert strip. */
data class RefillAlert(val medicationName: String, val refillDate: LocalDate)

/**
 * Safety alerts about the medicines the patient takes, shown in Home's alert strip.
 *
 * @property duplicates Ingredients found in more than one of them.
 * @property allergies Ingredients that match one of the patient's allergies.
 */
data class MedicineWarnings(
    val duplicates: List<DuplicateIngredient> = emptyList(),
    val allergies: List<AllergyMatch> = emptyList(),
)

/**
 * Everything the Home screen shows about medications and the next visit.
 *
 * @property isLoading True until the first data arrives, so the empty state does not flash.
 * @property hasNoMedications True when there are no active medications.
 * @property takenTodayCount How many of today's doses were logged as taken.
 * @property totalTodayCount How many doses are scheduled today.
 * @property nextDose The earliest of today's doses that still needs logging (missed, due or
 * upcoming), or null when every dose today is logged.
 * @property weeklyAdherencePercent Adherence over the last 7 days, or null when no dose was due.
 * @property refillAlerts Medications that need a refill within a week.
 * @property medicineWarnings Doubled ingredients and allergy matches among current medicines.
 * @property lastChange A dose change to confirm with a Snackbar, or null.
 * @property nextVisitDate Day of the next planned visit, or null when none is planned.
 * @property readyQuestionCount Questions written for the next visit and not yet asked.
 * @property firstName The patient's first name for the greeting, or null when it is not set.
 */
data class HomeUiState(
    val isLoading: Boolean = true,
    val hasNoMedications: Boolean = false,
    val takenTodayCount: Int = 0,
    val totalTodayCount: Int = 0,
    val nextDose: TodayDose? = null,
    val weeklyAdherencePercent: Int? = null,
    val refillAlerts: List<RefillAlert> = emptyList(),
    val medicineWarnings: MedicineWarnings = MedicineWarnings(),
    val lastChange: DoseChange? = null,
    val nextVisitDate: LocalDate? = null,
    val readyQuestionCount: Int = 0,
    val firstName: String? = null,
) {
    /** True when there were doses today and all of them are logged. */
    val allDosesLogged: Boolean get() = totalTodayCount > 0 && nextDose == null
}

/**
 * Holds the state of [HomeActivity]'s Today card, alert strip and Next visit card, and the
 * actions for logging the next dose.
 *
 * @param clock Source of "now"; tests pass a clock they control.
 */
class HomeViewModel(
    doseRepository: DoseRepository,
    private val visitRepository: VisitRepository,
    profileRepository: ProfileRepository,
    medicationRepository: MedicationRepository,
    private val clock: Clock,
) : ViewModel() {

    private val doseActions = DoseLogActions(doseRepository, viewModelScope)

    /**
     * Home's state, rebuilt when doses, visits, medicines or the profile change and every minute.
     *
     * WhileSubscribed keeps the queries and the ticker running for 5 seconds after the screen
     * stops, so a rotation does not restart them, but they stop when the app is in the background.
     */
    val uiState: StateFlow<HomeUiState> =
        combine(
            observeDoseOverview(doseRepository, clock),
            doseActions.lastChange,
            observeNextVisit(),
            profileRepository.observeProfile().map { it.firstName },
            observeMedicineWarnings(medicationRepository, profileRepository),
            ::toUiState,
        )
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), HomeUiState())

    /** Logs [dose] as taken now. */
    fun markTaken(dose: TodayDose) = doseActions.markTaken(dose)

    /** Logs [dose] as skipped. */
    fun markSkipped(dose: TodayDose) = doseActions.markSkipped(dose)

    /** Reverses [change], for the Snackbar's Undo button. */
    fun undo(change: DoseChange) = doseActions.undo(change)

    /** Called once the Snackbar for [HomeUiState.lastChange] is on screen. */
    fun changeShown() = doseActions.changeShown()

    /**
     * The next planned visit and its questions. It moves on to a new day at midnight, because
     * a visit planned for yesterday is no longer the next one.
     */
    // flatMapLatest is still marked experimental, though it is widely used and stable in practice.
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeNextVisit(): Flow<NextVisit> =
        minuteTicker(clock)
            .map { now -> now.atZone(clock.zone).toLocalDate() }
            // Only a new day starts a new query, not every minute.
            .distinctUntilChanged()
            .flatMapLatest { today -> visitRepository.observeNextVisit(today) }

    /**
     * Doubled ingredients (one SQL query) and allergy matches among the medicines the patient
     * takes, updated whenever the medicines or the allergy list change.
     */
    private fun observeMedicineWarnings(
        medicationRepository: MedicationRepository,
        profileRepository: ProfileRepository,
    ): Flow<MedicineWarnings> =
        combine(
            medicationRepository.observeDuplicateIngredients(),
            medicationRepository.observeActiveIngredients(),
            profileRepository.observeProfile().map { it.allergies.toList() }.distinctUntilChanged(),
        ) { duplicates, active, allergies ->
            MedicineWarnings(duplicates, allergyMatches(active, allergies))
        }

    private fun toUiState(
        overview: DoseOverview,
        lastChange: DoseChange?,
        nextVisit: NextVisit,
        firstName: String?,
        medicineWarnings: MedicineWarnings,
    ): HomeUiState {
        val doses = overview.todayDoses
        return HomeUiState(
            isLoading = false,
            hasNoMedications = overview.medications.isEmpty(),
            takenTodayCount = doses.count { it.state == DoseState.TAKEN },
            totalTodayCount = doses.size,
            nextDose = doses.firstOrNull { it.state in STATES_TO_LOG },
            weeklyAdherencePercent = overview.weeklyAdherencePercent,
            refillAlerts = refillAlerts(overview),
            medicineWarnings = medicineWarnings,
            lastChange = lastChange,
            nextVisitDate = nextVisit.plannedVisit?.date,
            readyQuestionCount = nextVisit.openQuestions.size,
            firstName = firstName,
        )
    }

    private fun refillAlerts(overview: DoseOverview): List<RefillAlert> =
        overview.medications.mapNotNull { medication ->
            val date = refillDate(medication, overview.today)
            if (date != null && needsRefillSoon(date, overview.today)) {
                RefillAlert(medication.name, date)
            } else {
                null
            }
        }

    companion object {
        /** How long the queries keep running after the screen stops collecting. */
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        /** Dose states that still need the patient to log something. */
        private val STATES_TO_LOG = setOf(DoseState.MISSED, DoseState.DUE, DoseState.UPCOMING)

        /** Creates this ViewModel with the shared repositories and clock from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                HomeViewModel(
                    container.doseRepository,
                    container.visitRepository,
                    container.profileRepository,
                    container.medicationRepository,
                    container.clock,
                )
            }
        }
    }
}
