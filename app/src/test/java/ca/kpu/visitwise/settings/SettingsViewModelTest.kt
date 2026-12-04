package ca.kpu.visitwise.settings

import ca.kpu.visitwise.core.FakePreferencesDataStore
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.repository.ProfileRepository
import ca.kpu.visitwise.data.repository.SettingsRepository
import ca.kpu.visitwise.profile.FakeAppDataRepository
import ca.kpu.visitwise.reminders.FakeDoseReminderScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** Checks the Settings screen's reminders and app lock switches and demo data action. */
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val profileRepository = ProfileRepository(FakePreferencesDataStore())
    private val appDataRepository = FakeAppDataRepository(profileRepository)
    private val settingsDataStore = FakePreferencesDataStore()
    private val settingsRepository = SettingsRepository(settingsDataStore)
    private val reminderScheduler = FakeDoseReminderScheduler()

    /** Whether the fake phone has a PIN, pattern or password. */
    private var hasScreenLock = true
    private lateinit var viewModel: SettingsViewModel

    // Created here, not as a field initializer, so the rule has already swapped the main
    // dispatcher that viewModelScope uses.
    @Before
    fun setUp() {
        viewModel = SettingsViewModel(appDataRepository, settingsRepository, reminderScheduler) { hasScreenLock }
    }

    @Test
    fun reminders_areOffAtFirst() {
        assertFalse(viewModel.uiState.value.remindersEnabled)
    }

    @Test
    fun turningRemindersOn_savesAndPlansThem() = runTest {
        viewModel.setRemindersEnabled(true)

        assertTrue(viewModel.uiState.value.remindersEnabled)
        assertTrue(settingsRepository.observeRemindersEnabled().first())
        assertEquals(1, reminderScheduler.refreshCount)
        assertEquals(0, reminderScheduler.cancelCount)
    }

    @Test
    fun turningRemindersOff_savesAndCancelsThem() = runTest {
        viewModel.setRemindersEnabled(true)

        viewModel.setRemindersEnabled(false)

        assertFalse(viewModel.uiState.value.remindersEnabled)
        assertFalse(settingsRepository.observeRemindersEnabled().first())
        assertEquals(1, reminderScheduler.cancelCount)
    }

    @Test
    fun remindersSaveFailure_keepsThemOffAndReportsIt() {
        settingsDataStore.writeError = IOException("disk full")

        viewModel.setRemindersEnabled(true)

        val state = viewModel.uiState.value
        assertFalse(state.remindersEnabled)
        assertEquals(SettingsMessage.REMINDERS_SAVE_FAILED, state.message)
        // Nothing is planned for a switch that did not save.
        assertEquals(0, reminderScheduler.refreshCount)
    }

    @Test
    fun remindersSetElsewhere_showOnTheSwitch() = runTest {
        // For example, Remove data or the demo data resetting the settings.
        settingsRepository.setRemindersEnabled(true)
        assertTrue(viewModel.uiState.value.remindersEnabled)

        settingsRepository.clear()

        assertFalse(viewModel.uiState.value.remindersEnabled)
    }

    @Test
    fun appLock_isOffAtFirst() {
        val state = viewModel.uiState.value

        assertFalse(state.isAppLockSwitchOn)
        assertTrue(state.canUseAppLock)
    }

    @Test
    fun setAppLockEnabled_savesItAndShowsIt() = runTest {
        viewModel.setAppLockEnabled(true)

        assertTrue(settingsRepository.observeAppLockEnabled().first())
        assertTrue(viewModel.uiState.value.isAppLockSwitchOn)

        viewModel.setAppLockEnabled(false)

        assertFalse(settingsRepository.observeAppLockEnabled().first())
        assertFalse(viewModel.uiState.value.isAppLockSwitchOn)
    }

    @Test
    fun setAppLockEnabled_sameAsShown_writesNothing() {
        viewModel.setAppLockEnabled(false)

        assertEquals(0, settingsDataStore.writeCount)
    }

    @Test
    fun noScreenLock_switchIsOffAndCannotBeTurnedOn() {
        hasScreenLock = false
        viewModel.refreshScreenLock()

        viewModel.setAppLockEnabled(true)

        val state = viewModel.uiState.value
        assertFalse(state.canUseAppLock)
        assertFalse(state.isAppLockSwitchOn)
        assertEquals(0, settingsDataStore.writeCount)
    }

    @Test
    fun screenLockRemoved_switchShowsOffButSettingIsKept() = runTest {
        viewModel.setAppLockEnabled(true)

        hasScreenLock = false
        viewModel.refreshScreenLock()

        assertFalse(viewModel.uiState.value.isAppLockSwitchOn)
        assertTrue(settingsRepository.observeAppLockEnabled().first())
    }

    @Test
    fun screenLockSetLater_switchCanBeTurnedOn() {
        hasScreenLock = false
        viewModel.refreshScreenLock()

        hasScreenLock = true
        viewModel.refreshScreenLock()
        viewModel.setAppLockEnabled(true)

        assertTrue(viewModel.uiState.value.isAppLockSwitchOn)
    }

    @Test
    fun setAppLockEnabled_failure_reportsItAndKeepsTheSwitchOff() {
        settingsDataStore.writeError = IOException("disk full")

        viewModel.setAppLockEnabled(true)

        val state = viewModel.uiState.value
        assertEquals(SettingsMessage.APP_LOCK_SAVE_FAILED, state.message)
        assertFalse(state.isAppLockSwitchOn)
    }

    @Test
    fun loadDemoData_replacesTheDataAndConfirms() = runTest {
        viewModel.loadDemoData()

        val state = viewModel.uiState.value
        assertEquals(1, appDataRepository.demoLoadCount)
        assertEquals(FakeAppDataRepository.DEMO_FIRST_NAME, profileRepository.observeProfile().first().firstName)
        assertEquals(SettingsMessage.DEMO_LOADED, state.message)
        assertFalse(state.isBusy)
    }

    @Test
    fun loadDemoData_failure_reportsIt() {
        appDataRepository.error = IOException("disk error")

        viewModel.loadDemoData()

        assertEquals(SettingsMessage.DEMO_LOAD_FAILED, viewModel.uiState.value.message)
        assertFalse(viewModel.uiState.value.isBusy)
    }

    @Test
    fun messageShown_clearsTheMessage() {
        viewModel.loadDemoData()

        viewModel.messageShown()

        assertNull(viewModel.uiState.value.message)
    }
}
