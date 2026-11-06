package ca.kpu.visitwise.visits

import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.core.collectInBackground
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Checks the visit list: order, follow-up counts, and delete with Undo. */
class VisitSummaryViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tables = FakeVisitTables()
    private lateinit var viewModel: VisitSummaryViewModel

    @Before
    fun setUp() {
        viewModel = VisitSummaryViewModel(VisitRepository(tables.visitDao, tables.visitItemDao))
    }

    @Test
    fun beforeFirstLoad_isLoadingNotEmpty() {
        assertTrue(viewModel.uiState.value.isLoading)
        assertFalse(viewModel.uiState.value.isEmpty)
    }

    @Test
    fun noVisits_isEmpty() = runTest {
        collectInBackground(viewModel.uiState)

        assertTrue(viewModel.uiState.value.isEmpty)
    }

    @Test
    fun completedVisits_newestFirstWithFollowUpCounts() = runTest {
        val olderId = tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY.minusDays(30), reason = "Older"))
        val newerId = tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY.minusDays(1), reason = "Newer"))
        tables.visitDao.insert(plannedVisit(TEST_VISIT_TODAY.plusDays(5)))
        tables.visitItemDao.insert(followUp("Blood test", newerId, done = true))
        tables.visitItemDao.insert(followUp("Book specialist", newerId))
        tables.visitItemDao.insert(followUp("Pick up glasses", newerId, done = true))
        // Questions are not follow-ups, so they are not counted.
        tables.visitItemDao.insert(question("Is this normal?", visitId = newerId))
        collectInBackground(viewModel.uiState)

        val items = viewModel.uiState.value.items
        assertEquals(listOf(newerId, olderId), items.map { it.visit.id })
        assertEquals(2, items[0].followUpsDone)
        assertEquals(3, items[0].followUpsTotal)
        assertEquals(0, items[1].followUpsTotal)
    }

    @Test
    fun delete_thenUndo_restoresVisitWithItsItems() = runTest {
        val visitId = tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY))
        tables.visitItemDao.insert(followUp("Blood test", visitId))
        tables.visitItemDao.insert(question("Is this normal?", visitId = visitId))
        val visitsBefore = tables.allVisits
        val itemsBefore = tables.allItems
        collectInBackground(viewModel.uiState)

        viewModel.delete(visitId)

        assertTrue(viewModel.uiState.value.isEmpty)
        assertTrue(tables.allItems.isEmpty())
        val deleted = viewModel.uiState.value.deletedVisit!!

        viewModel.deletionShown()
        assertNull(viewModel.uiState.value.deletedVisit)

        viewModel.undoDelete(deleted)
        assertEquals(visitsBefore, tables.allVisits)
        assertEquals(itemsBefore.toSet(), tables.allItems.toSet())
    }
}
