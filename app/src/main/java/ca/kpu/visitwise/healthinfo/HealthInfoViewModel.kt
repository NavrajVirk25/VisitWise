package ca.kpu.visitwise.healthinfo

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.remote.HealthArticle
import ca.kpu.visitwise.data.remote.NetworkError
import ca.kpu.visitwise.data.repository.HealthInfoRepository
import ca.kpu.visitwise.data.repository.HealthInfoResult
import ca.kpu.visitwise.data.repository.MedicationRepository
import ca.kpu.visitwise.medications.readableIngredientName
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where a MedlinePlus lookup is up to. */
sealed interface HealthInfoLookup {
    /** Nothing asked yet (a word lookup before the first search). */
    data object Idle : HealthInfoLookup

    data object Loading : HealthInfoLookup

    data class Found(val articles: List<HealthArticle>) : HealthInfoLookup

    data object NothingFound : HealthInfoLookup

    data class Failed(val error: NetworkError) : HealthInfoLookup
}

/**
 * Everything the health information screen shows.
 *
 * @property medicationName The medicine being explained, or null when looking up a word.
 * @property word The text in the word field (word lookups only).
 */
data class HealthInfoUiState(
    val medicationName: String?,
    val word: String = "",
    val lookup: HealthInfoLookup = HealthInfoLookup.Idle,
) {
    /** True when explaining a saved medicine rather than a typed word. */
    val isMedicine: Boolean get() = medicationName != null
}

/**
 * Holds the health information screen, which explains in plain language either one of the
 * patient's medicines or a word they type, using MedlinePlus.
 *
 * Which one comes from the screen's Intent extras, which Android puts in [savedStateHandle]:
 * [HealthInfoActivity.EXTRA_MEDICATION_ID] and [HealthInfoActivity.EXTRA_MEDICATION_NAME] for a
 * medicine, nothing for a word.
 *
 * The answer itself is not saved (it can be a long list of articles), only what was asked. A
 * medicine is looked up again whenever the screen is created; a word is looked up again if it
 * had been looked up before Android closed the app in the background.
 */
class HealthInfoViewModel(
    private val healthInfoRepository: HealthInfoRepository,
    private val medicationRepository: MedicationRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val medicationId: Long? = savedStateHandle.get<Long>(HealthInfoActivity.EXTRA_MEDICATION_ID)

    private val _uiState = MutableStateFlow(
        HealthInfoUiState(
            medicationName = savedStateHandle.get<String>(HealthInfoActivity.EXTRA_MEDICATION_NAME)
                ?.takeIf { medicationId != null },
            word = savedStateHandle[KEY_WORD] ?: "",
        )
    )

    /** The screen's current state. */
    val uiState: StateFlow<HealthInfoUiState> = _uiState.asStateFlow()

    /** The running lookup, cancelled when a new one starts so an old answer cannot replace a newer one. */
    private var lookupJob: Job? = null

    init {
        // A medicine is explained straight away; a word waits until the patient searches, unless
        // this is the app coming back after being closed with an answer on screen.
        if (_uiState.value.isMedicine) {
            lookUp()
        } else {
            savedStateHandle.get<String>(KEY_LOOKED_UP_WORD)?.let(::lookUpWord)
        }
    }

    /** Records a change to the word field. */
    fun onWordChanged(word: String) {
        savedStateHandle[KEY_WORD] = word
        _uiState.update { it.copy(word = word) }
    }

    /** Looks up the medicine, or the typed word; also used by the Try again button. */
    fun lookUp() {
        val state = _uiState.value
        when {
            state.isMedicine -> startLookup {
                healthInfoRepository.aboutMedicine(ingredientNames(state.medicationName.orEmpty()))
            }
            state.word.isNotBlank() -> lookUpWord(state.word)
        }
    }

    /**
     * Looks up [word], and remembers it in [savedStateHandle] so the answer can be fetched again
     * after the app is closed. The word asked is kept apart from the field, because the patient
     * may change the field afterwards without searching again.
     */
    private fun lookUpWord(word: String) {
        savedStateHandle[KEY_LOOKED_UP_WORD] = word
        startLookup { healthInfoRepository.explainWord(word) }
    }

    /** Runs [fetch], replacing any lookup still running so an old answer cannot replace a newer one. */
    private fun startLookup(fetch: suspend () -> HealthInfoResult) {
        lookupJob?.cancel()
        _uiState.update { it.copy(lookup = HealthInfoLookup.Loading) }
        lookupJob = viewModelScope.launch {
            val result = fetch()
            _uiState.update { it.copy(lookup = result.toLookup()) }
        }
    }

    /**
     * The medicine's ingredients by their base names (MedlinePlus knows "Amlodipine", not
     * "NORVASC"). A medicine typed by hand has no saved ingredients, so its own name is tried.
     */
    private suspend fun ingredientNames(medicationName: String): List<String> {
        val ingredients = medicationId?.let { medicationRepository.getIngredients(it) }.orEmpty()
        return ingredients.map { readableIngredientName(it.fullName) }.ifEmpty { listOf(medicationName) }
    }

    private fun HealthInfoResult.toLookup(): HealthInfoLookup = when (this) {
        is HealthInfoResult.Found -> HealthInfoLookup.Found(articles)
        HealthInfoResult.NothingFound -> HealthInfoLookup.NothingFound
        is HealthInfoResult.Failed -> HealthInfoLookup.Failed(error)
    }

    companion object {
        /** SavedStateHandle key for the typed word. */
        private const val KEY_WORD = "word"

        /** SavedStateHandle key for the word last looked up, which may differ from the typed one. */
        private const val KEY_LOOKED_UP_WORD = "looked_up_word"

        /** Creates this ViewModel with the shared repositories from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                HealthInfoViewModel(
                    container.healthInfoRepository,
                    container.medicationRepository,
                    createSavedStateHandle(),
                )
            }
        }
    }
}
