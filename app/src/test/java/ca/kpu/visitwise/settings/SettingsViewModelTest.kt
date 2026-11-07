package ca.kpu.visitwise.settings

import ca.kpu.visitwise.core.FakePreferencesDataStore
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.repository.ProfileRepository
import ca.kpu.visitwise.profile.FakeAppDataRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** Checks the Settings tab's demo data action. */
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val profileRepository = ProfileRepository(FakePreferencesDataStore())
    private val appDataRepository = FakeAppDataRepository(profileRepository)
    private lateinit var viewModel: SettingsViewModel

    // Created here, not as a field initializer, so the rule has already swapped the main
    // dispatcher that viewModelScope uses.
    @Before
    fun setUp() {
        viewModel = SettingsViewModel(appDataRepository)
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
