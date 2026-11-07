package ca.kpu.visitwise.medications

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.core.parseDecimalInput
import ca.kpu.visitwise.data.drugs.DrugInfo
import ca.kpu.visitwise.data.local.ActiveIngredient
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.remote.NetworkError
import ca.kpu.visitwise.data.repository.DrugRepository
import ca.kpu.visitwise.data.repository.DrugSearchResult
import ca.kpu.visitwise.data.repository.MedicationRepository
import ca.kpu.visitwise.data.repository.ProfileRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.Serializable
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime

/**
 * What the user has entered in the add-medication form so far, kept as typed (text, not yet
 * numbers) so a half-finished value such as "2." is not lost.
 *
 * Serializable so the whole draft can be stored in a [SavedStateHandle] and survive the
 * system closing the app in the background. Every field type (String, Int, enum, LocalTime,
 * LocalDate, List) is itself Serializable.
 *
 * @property dosesPerDay Null until the user picks a value.
 * @property doseTimes One time per dose; filled with [defaultDoseTimes] when [dosesPerDay] is picked.
 * @property drugSearch Text in the Health Canada search field.
 * @property pickedDrug The Health Canada product the user picked, or null when the medicine is
 * entered by hand. Its DIN and ingredients are saved with the medication.
 */
data class MedicationDraft(
    val name: String = "",
    val strength: String = "",
    val doseAmount: String = "",
    val doseUnit: DoseUnit = DoseUnit.TABLET,
    val dosesPerDay: Int? = null,
    val doseTimes: List<LocalTime> = emptyList(),
    val quantityOnHand: String = "",
    val startDate: LocalDate,
    val drugSearch: String = "",
    val pickedDrug: DrugInfo? = null,
) : Serializable {

    companion object {
        /** Version of this class's saved form; raise it if fields change incompatibly. */
        private const val serialVersionUID = 1L
    }
}

/** Where the Health Canada search is up to. Kept in memory only; a new search is cheap. */
sealed interface DrugSearchState {
    /** No search yet, or the results were closed by picking one. */
    data object Idle : DrugSearchState

    data object Searching : DrugSearchState

    data class Results(val drugs: List<DrugInfo>) : DrugSearchState

    data object NothingFound : DrugSearchState

    data class Failed(val error: NetworkError) : DrugSearchState
}

/**
 * Everything the add-medication screen shows.
 *
 * @property drugSearch The Health Canada search's progress and results.
 * @property allergyWarnings Ingredients of the picked medicine that match the patient's allergies.
 * @property sharedIngredients Ingredients of the picked medicine that a medicine the patient
 * already takes also contains.
 * @property invalidFields Fields to show an error on, filled when Save is pressed.
 * @property isSaving True while the medication is being written, so Save cannot be pressed twice.
 * @property isSaved True once the medication is stored; the screen then closes.
 */
data class AddMedicationUiState(
    val draft: MedicationDraft,
    val drugSearch: DrugSearchState = DrugSearchState.Idle,
    val allergyWarnings: List<AllergyMatch> = emptyList(),
    val sharedIngredients: List<SharedIngredient> = emptyList(),
    val invalidFields: Set<MedicationField> = emptySet(),
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
)

/**
 * Holds the add-medication form: keeps the typed input (also in [savedStateHandle]), searches
 * Health Canada's drug list, warns about allergies and doubled ingredients, checks the input on
 * Save, and stores the new medication with its ingredients through [repository].
 *
 * The warnings inform; they never stop the patient from saving.
 *
 * @param clock Source of "today", the default start date, and of the time the medication is
 * added; tests pass a fixed clock.
 */
class AddMedicationViewModel(
    private val repository: MedicationRepository,
    private val drugRepository: DrugRepository,
    profileRepository: ProfileRepository,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AddMedicationUiState(
            draft = savedStateHandle[KEY_DRAFT] ?: MedicationDraft(startDate = LocalDate.now(clock)),
        )
    )

    /** The form's current state. */
    val uiState: StateFlow<AddMedicationUiState> = _uiState.asStateFlow()

    /** The patient's allergies and current medicines' ingredients, kept up to date for the warnings. */
    private var checkAgainst = SafetyContext()

    /** The running search, cancelled when a new one starts so an old answer cannot replace a newer one. */
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            combine(profileRepository.observeProfile(), repository.observeActiveIngredients()) { profile, active ->
                SafetyContext(profile.allergies.toList(), active)
            }.collect { context ->
                checkAgainst = context
                refreshWarnings()
            }
        }
    }

    /** Records a change to the Health Canada search field. */
    fun onDrugSearchChanged(text: String) = updateDraft { it.copy(drugSearch = text) }

    /** Searches Health Canada's drug list for the text in the search field. */
    fun searchDrugs() {
        val query = _uiState.value.draft.drugSearch.trim()
        if (query.isEmpty()) return
        searchJob?.cancel()
        _uiState.update { it.copy(drugSearch = DrugSearchState.Searching) }
        searchJob = viewModelScope.launch {
            val state = when (val result = drugRepository.search(query)) {
                is DrugSearchResult.Found -> DrugSearchState.Results(result.drugs)
                DrugSearchResult.NothingFound -> DrugSearchState.NothingFound
                is DrugSearchResult.Failed -> DrugSearchState.Failed(result.error)
            }
            _uiState.update { it.copy(drugSearch = state) }
        }
    }

    /**
     * Uses [drug] for this medication: fills in its name, its strength when it has one
     * ingredient, and the dose unit that suits its form, then closes the results. The fields can
     * still be changed by hand afterwards.
     */
    fun pickDrug(drug: DrugInfo) {
        updateDraft(MedicationField.NAME) { draft ->
            draft.copy(
                pickedDrug = drug,
                name = drug.brandName,
                strength = strengthFor(drug).ifEmpty { draft.strength },
                doseUnit = doseUnitFor(drug.form) ?: draft.doseUnit,
            )
        }
        _uiState.update { it.copy(drugSearch = DrugSearchState.Idle) }
        refreshWarnings()
    }

    /** Stops using the picked Health Canada product; the typed fields are kept. */
    fun clearPickedDrug() {
        updateDraft { it.copy(pickedDrug = null) }
        refreshWarnings()
    }

    /** Records a change to the name field. */
    fun onNameChanged(name: String) = updateDraft(MedicationField.NAME) { it.copy(name = name) }

    /** Records a change to the optional strength field. */
    fun onStrengthChanged(strength: String) = updateDraft { it.copy(strength = strength) }

    /** Records a change to the dose amount field. */
    fun onDoseAmountChanged(doseAmount: String) =
        updateDraft(MedicationField.DOSE_AMOUNT) { it.copy(doseAmount = doseAmount) }

    /** Records the unit picked in the dose unit dropdown. */
    fun onDoseUnitChanged(doseUnit: DoseUnit) = updateDraft { it.copy(doseUnit = doseUnit) }

    /**
     * Records the doses-per-day choice and resets the dose times to the default schedule for
     * that many doses, since the old times no longer match in number.
     */
    fun onDosesPerDayChanged(dosesPerDay: Int) =
        updateDraft(MedicationField.DOSES_PER_DAY) {
            it.copy(dosesPerDay = dosesPerDay, doseTimes = defaultDoseTimes(dosesPerDay))
        }

    /** Replaces the time of the dose at [index] (0 is the first dose of the day). */
    fun onDoseTimeChanged(index: Int, time: LocalTime) = updateDraft { draft ->
        draft.copy(doseTimes = draft.doseTimes.mapIndexed { i, old -> if (i == index) time else old })
    }

    /** Records a change to the optional quantity-on-hand field. */
    fun onQuantityOnHandChanged(quantity: String) =
        updateDraft(MedicationField.QUANTITY_ON_HAND) { it.copy(quantityOnHand = quantity) }

    /** Records the date picked as the start date. */
    fun onStartDateChanged(startDate: LocalDate) = updateDraft { it.copy(startDate = startDate) }

    /**
     * Checks the form. If anything is invalid, marks those fields so the screen shows errors;
     * otherwise saves the medication and sets [AddMedicationUiState.isSaved].
     */
    fun save() {
        val state = _uiState.value
        if (state.isSaving || state.isSaved) return

        val draft = state.draft
        val invalid = validateMedicationInput(
            name = draft.name,
            doseAmountText = draft.doseAmount,
            dosesPerDay = draft.dosesPerDay,
            quantityOnHandText = draft.quantityOnHand,
        )
        if (invalid.isNotEmpty()) {
            _uiState.update { it.copy(invalidFields = invalid) }
            return
        }

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val ingredients = draft.pickedDrug?.toMedicationIngredients().orEmpty()
            repository.add(draft.toMedication(), ingredients)
            _uiState.update { it.copy(isSaving = false, isSaved = true) }
        }
    }

    /**
     * Applies [transform] to the draft, stores the result in [savedStateHandle], and clears
     * the error on [editedField], since the user is now fixing it.
     */
    private fun updateDraft(
        editedField: MedicationField? = null,
        transform: (MedicationDraft) -> MedicationDraft,
    ) {
        val draft = transform(_uiState.value.draft)
        savedStateHandle[KEY_DRAFT] = draft
        _uiState.update { it.copy(draft = draft, invalidFields = it.invalidFields - setOfNotNull(editedField)) }
    }

    /** Recomputes the allergy and doubled-ingredient warnings for the picked medicine. */
    private fun refreshWarnings() {
        val drug = _uiState.value.draft.pickedDrug
        val allergyWarnings = drug?.let { picked ->
            allergyMatches(picked.brandName, picked.ingredients.map { it.name }, checkAgainst.allergies)
        }.orEmpty()
        val shared = drug?.let { sharedIngredients(it, checkAgainst.activeIngredients) }.orEmpty()
        _uiState.update { it.copy(allergyWarnings = allergyWarnings, sharedIngredients = shared) }
    }

    /**
     * Builds the row to store. Only called after [validateMedicationInput] passed, so the
     * required numbers are known to parse.
     */
    private fun MedicationDraft.toMedication(): Medication =
        Medication(
            name = name.trim(),
            strength = strength.trim().ifEmpty { null },
            doseAmount = requireNotNull(parseDecimalInput(doseAmount)),
            doseUnit = doseUnit.storageKey,
            dosesPerDay = requireNotNull(dosesPerDay),
            doseTimes = doseTimes,
            quantityOnHand = parseDecimalInput(quantityOnHand),
            startDate = startDate,
            din = pickedDrug?.din,
            createdAt = clock.instant(),
        )

    /** What the picked medicine is checked against: the patient's allergies and current medicines. */
    private data class SafetyContext(
        val allergies: List<String> = emptyList(),
        val activeIngredients: List<ActiveIngredient> = emptyList(),
    )

    companion object {
        /** SavedStateHandle key for the [MedicationDraft]. */
        private const val KEY_DRAFT = "draft"

        /**
         * Creates this ViewModel with the shared repository and clock from [VisitWiseApp]'s
         * container and a SavedStateHandle tied to the Activity's saved state.
         */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                AddMedicationViewModel(
                    container.medicationRepository,
                    container.drugRepository,
                    container.profileRepository,
                    createSavedStateHandle(),
                    container.clock,
                )
            }
        }
    }
}
