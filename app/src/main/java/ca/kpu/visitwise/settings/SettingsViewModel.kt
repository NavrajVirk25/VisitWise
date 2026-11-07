package ca.kpu.visitwise.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.repository.AppDataRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A one-off confirmation or failure to show in a Snackbar. */
enum class SettingsMessage {
    DEMO_LOADED,
    DEMO_LOAD_FAILED,
}

/**
 * Everything the Settings tab shows that can change.
 *
 * @property isBusy True while the demo data is loading, so it cannot run twice.
 * @property message A Snackbar to show once, or null.
 */
data class SettingsUiState(
    val isBusy: Boolean = false,
    val message: SettingsMessage? = null,
)

/**
 * Holds the Settings tab. For now its only action is loading the demo patient, which the
 * screen offers in debug builds only. App lock and dose reminders will add their switches here.
 */
class SettingsViewModel(private val appDataRepository: AppDataRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())

    /** The screen's current state. */
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    /** Replaces all data with the demo patient. The screen asks the patient to confirm first. */
    fun loadDemoData() {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val message = try {
                appDataRepository.loadDemoData()
                SettingsMessage.DEMO_LOADED
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The exception's text is left out on purpose, since it could hold health details.
                SettingsMessage.DEMO_LOAD_FAILED
            }
            _uiState.update { it.copy(isBusy = false, message = message) }
        }
    }

    /** Called once the Snackbar for [SettingsUiState.message] is on screen, so it shows once. */
    fun messageShown() {
        _uiState.update { it.copy(message = null) }
    }

    companion object {
        /** Creates this ViewModel with the shared repository from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                SettingsViewModel(container.appDataRepository)
            }
        }
    }
}
