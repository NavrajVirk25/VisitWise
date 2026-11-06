package ca.kpu.visitwise.visits

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.core.collectInBackground
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Checks the visit detail screen: its sections and ticking an item done. */
class VisitDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tables = FakeVisitTables()
    private val repository = VisitRepository(tables.visitDao, tables.visitItemDao)

    @Test
    fun showsVisitWithFollowUpsAndQuestionsSeparately() = runTest {
        val visitId = tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY, reason = "Check-up"))
        tables.visitItemDao.insert(followUp("Blood test", visitId))
        tables.visitItemDao.insert(question("Is this normal?", visitId = visitId))
        val viewModel = createViewModel(visitId)
        collectInBackground(viewModel.uiState)

        val state = viewModel.uiState.value
        assertEquals("Check-up", state.visit?.reason)
        assertEquals(listOf("Blood test"), state.followUps.map { it.text })
        assertEquals(listOf("Is this normal?"), state.questions.map { it.text })
    }

    @Test
    fun setDone_savesTheTick() = runTest {
        val visitId = tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY))
        tables.visitItemDao.insert(followUp("Blood test", visitId))
        val viewModel = createViewModel(visitId)
        collectInBackground(viewModel.uiState)

        viewModel.setDone(viewModel.uiState.value.followUps.single(), done = true)

        assertTrue(tables.allItems.single().done)
        assertTrue(viewModel.uiState.value.followUps.single().done)
    }

    @Test
    fun unknownVisit_isMissing() = runTest {
        val viewModel = createViewModel(visitId = 42)
        collectInBackground(viewModel.uiState)

        assertTrue(viewModel.uiState.value.isMissing)
    }

    private fun createViewModel(visitId: Long) =
        VisitDetailViewModel(repository, SavedStateHandle(mapOf(VisitDetailViewModel.KEY_VISIT_ID to visitId)))
}
