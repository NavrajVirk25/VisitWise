package ca.kpu.visitwise.ai

import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.core.collectInBackground
import ca.kpu.visitwise.data.remote.FakeOllamaApi
import ca.kpu.visitwise.data.repository.AiProblem
import ca.kpu.visitwise.data.repository.AiServerStatus
import ca.kpu.visitwise.data.repository.AiSummaryRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import ca.kpu.visitwise.visits.FakeVisitTables
import ca.kpu.visitwise.visits.TEST_VISIT_TODAY
import ca.kpu.visitwise.visits.completedVisit
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.net.ConnectException

/** Checks the AI tab: the server status, and the recorded visits still waiting for a summary. */
class AiViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tables = FakeVisitTables()
    private val ollama = FakeOllamaApi()

    @Test
    fun listsOnlyVisitsWaitingForASummary_newestFirst() = runTest {
        // An empty visit is what a recording looks like when the microphone heard nothing.
        tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY, reason = "Empty"))
        tables.visitDao.insert(
            completedVisit(TEST_VISIT_TODAY.minusDays(7), reason = "Notes").copy(notes = "Rest the knee."),
        )
        tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY, reason = "Recorded").copy(transcript = "Hi."))
        tables.visitDao.insert(
            completedVisit(TEST_VISIT_TODAY, reason = "Summarized")
                .copy(transcript = "Hi.", summaryJson = VisitSummary("You had a check-up.").toJson()),
        )
        val viewModel = createViewModel()
        collectInBackground(viewModel.uiState)

        val state = viewModel.uiState.value
        assertEquals(listOf("Recorded", "Notes"), state.toSummarize.map { it.reason })
        assertTrue(state.hasVisits)
    }

    @Test
    fun noVisitsAtAll_isNotTheSameAsAllSummarized() = runTest {
        val viewModel = createViewModel()
        collectInBackground(viewModel.uiState)
        assertTrue(viewModel.uiState.value.toSummarize.isEmpty())
        assertFalse(viewModel.uiState.value.hasVisits)

        tables.visitDao.insert(
            completedVisit(TEST_VISIT_TODAY).copy(transcript = "Hi.", summaryJson = VisitSummary("Done.").toJson()),
        )

        assertTrue(viewModel.uiState.value.toSummarize.isEmpty())
        assertTrue(viewModel.uiState.value.hasVisits)
    }

    @Test
    fun noCheck_untilTheScreenAsks() = runTest {
        // The screen only checks once the phone may reach the computer (Android 17 permission).
        val viewModel = createViewModel()
        collectInBackground(viewModel.uiState)

        assertNull(viewModel.uiState.value.server)
    }

    @Test
    fun serverReady_isShown() = runTest {
        val viewModel = createViewModel()
        collectInBackground(viewModel.uiState)

        viewModel.checkServerIfNotChecked()

        assertEquals(AiServerStatus.Ready, viewModel.uiState.value.server)
    }

    @Test
    fun serverDown_thenStarted_checkAgainUpdates() = runTest {
        ollama.error = ConnectException()
        val viewModel = createViewModel()
        collectInBackground(viewModel.uiState)
        viewModel.checkServerIfNotChecked()
        assertEquals(AiServerStatus.NotReachable(AiProblem.NOT_RUNNING), viewModel.uiState.value.server)

        // Already checked: coming back to the screen does not ask again.
        viewModel.checkServerIfNotChecked()
        assertEquals(AiServerStatus.NotReachable(AiProblem.NOT_RUNNING), viewModel.uiState.value.server)

        ollama.error = null
        viewModel.checkServer()

        assertEquals(AiServerStatus.Ready, viewModel.uiState.value.server)
    }

    @Test
    fun deleteFromDetails_canBeUndone() = runTest {
        val visitId = tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY).copy(transcript = "Hi."))
        val viewModel = createViewModel()
        collectInBackground(viewModel.uiState)

        viewModel.delete(visitId)
        assertTrue(tables.allVisits.isEmpty())
        val deleted = viewModel.uiState.value.deletedVisit!!

        viewModel.undoDelete(deleted)
        viewModel.deletionShown()

        assertEquals(visitId, tables.allVisits.single().id)
        assertNull(viewModel.uiState.value.deletedVisit)
    }

    private fun createViewModel() = AiViewModel(
        AiSummaryRepository(ollama, "qwen2.5:7b"),
        VisitRepository(tables.visitDao, tables.visitItemDao),
    )
}
