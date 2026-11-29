package ca.kpu.visitwise.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ca.kpu.visitwise.VisitWiseApp
import ca.kpu.visitwise.data.repository.AppDataRepository
import ca.kpu.visitwise.data.repository.SettingsRepository
import ca.kpu.visitwise.reminders.DoseReminderScheduler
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
    REMINDERS_SAVE_FAILED,
}

/**
 * Everything the Settings tab shows that can change.
 *
 * @property remindersEnabled Whether dose reminders are on, as saved.
 * @property isBusy True while the demo data is loading, so it cannot run twice.
 * @property message A Snackbar to show once, or null.
 */
data class SettingsUiState(
    val remindersEnabled: Boolean = false,
    val isBusy: Boolean = false,
    val message: SettingsMessage? = null,
)

/**
 * Holds the Settings tab: the dose reminders switch, and loading the demo patient, which the
 * screen offers in debug builds only. App lock will add its switch here.
 */
class SettingsViewModel(
    private val appDataRepository: AppDataRepository,
    private val settingsRepository: SettingsRepository,
    private val reminderScheduler: DoseReminderScheduler,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())

    /** The screen's current state. */
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        // Followed, not read once, so the switch also turns off when loading the demo data
        // resets the settings.
        viewModelScope.launch {
            settingsRepository.observeRemindersEnabled().collect { enabled ->
                _uiState.update { it.copy(remindersEnabled = enabled) }
            }
        }
    }

    /**
     * Saves the reminders switch, then plans the next reminder or cancels them all. The screen
     * asks for the notification permission before turning them on, since that needs an Activity.
     */
    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            try {
                settingsRepository.setRemindersEnabled(enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The saved value did not change, so the screen puts the switch back to it.
                _uiState.update { it.copy(message = SettingsMessage.REMINDERS_SAVE_FAILED) }
                return@launch
            }
            if (enabled) reminderScheduler.refresh() else reminderScheduler.cancelAll()
        }
    }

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
        /** Creates this ViewModel with the shared repositories from [VisitWiseApp]'s container. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VisitWiseApp).container
                SettingsViewModel(
                    container.appDataRepository,
                    container.settingsRepository,
                    container.doseReminderScheduler,
                )
            }
        }
    }
}
