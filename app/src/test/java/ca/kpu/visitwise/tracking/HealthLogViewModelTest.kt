package ca.kpu.visitwise.tracking

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.core.collectInBackground
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.repository.HealthRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.ZoneOffset

/** Checks the type filter, flags, summary, and delete with Undo. */
class HealthLogViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC)
    private val dao = FakeHealthEntryDao()
    private val savedStateHandle = SavedStateHandle()
    private lateinit var viewModel: HealthLogViewModel

    // Created here, not as a field initializer, so the rule has already swapped the main
    // dispatcher that viewModelScope uses.
    @Before
    fun setUp() {
        viewModel = createViewModel()
    }

    @Test
    fun beforeFirstLoad_isLoadingOnBloodPressure() {
        val state = viewModel.uiState.value

        assertEquals(HealthEntryType.BLOOD_PRESSURE, state.selectedType)
        assertTrue(state.isLoading)
        assertFalse(state.isEmpty)
    }

    @Test
    fun noEntries_isEmptyWithEmptySummary() = runTest {
        collectInBackground(viewModel.uiState)

        val state = viewModel.uiState.value
        assertTrue(state.isEmpty)
        assertNull(state.summary!!.latest)
    }

    @Test
    fun entries_areNewestFirstWithFlagsAndSummary() = runTest {
        dao.insert(bloodPressure(120.0, 80.0, at = TEST_NOW.minus(Duration.ofDays(2))))
        dao.insert(bloodPressure(150.0, 95.0, at = TEST_NOW.minus(Duration.ofHours(1))))
        dao.insert(reading(HealthEntryType.HEART_RATE, 72.0))
        collectInBackground(viewModel.uiState)

        val state = viewModel.uiState.value
        assertEquals(listOf(150.0, 120.0), state.items.map { it.entry.value })
        assertEquals(listOf(HealthFlag.HIGH, HealthFlag.NORMAL), state.items.map { it.flag })
        val summary = state.summary!!
        assertEquals(150.0, summary.latest!!.value!!, 0.0)
        assertEquals(HealthAverage(135.0, 87.5), summary.average)
        assertEquals(2, summary.countLast7Days)
        assertEquals(1, summary.flaggedLast7Days)
    }

    @Test
    fun selectType_showsOnlyThatType() = runTest {
        dao.insert(bloodPressure(120.0, 80.0))
        dao.insert(reading(HealthEntryType.HEART_RATE, 72.0))
        collectInBackground(viewModel.uiState)

        viewModel.selectType(HealthEntryType.HEART_RATE)

        val state = viewModel.uiState.value
        assertEquals(HealthEntryType.HEART_RATE, state.selectedType)
        assertEquals(listOf(HealthEntryType.HEART_RATE), state.items.map { it.entry.type })
    }

    @Test
    fun selectedType_isRestoredFromSavedState() {
        viewModel.selectType(HealthEntryType.SYMPTOM)

        // A new ViewModel with the same SavedStateHandle is what Android builds after it
        // closed the app in the background and the user came back.
        assertEquals(HealthEntryType.SYMPTOM, createViewModel().uiState.value.selectedType)
    }

    @Test
    fun delete_removesEntryAndOffersUndo() = runTest {
        dao.insert(bloodPressure(120.0, 80.0))
        collectInBackground(viewModel.uiState)
        val entry = viewModel.uiState.value.items.single().entry

        viewModel.delete(entry)

        assertTrue(viewModel.uiState.value.isEmpty)
        assertEquals(entry, viewModel.uiState.value.deletedEntry)

        viewModel.deletionShown()
        assertNull(viewModel.uiState.value.deletedEntry)

        viewModel.undoDelete(entry)
        assertEquals(listOf(entry), viewModel.uiState.value.items.map { it.entry })
    }

    private fun createViewModel() = HealthLogViewModel(HealthRepository(dao), savedStateHandle, clock)
}
