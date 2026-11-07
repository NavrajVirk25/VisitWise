package ca.kpu.visitwise.visits

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.ai.SummaryField
import ca.kpu.visitwise.ai.VisitSummary
import ca.kpu.visitwise.core.FakePreferencesDataStore
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.core.collectInBackground
import ca.kpu.visitwise.data.remote.FakeOllamaApi
import ca.kpu.visitwise.data.repository.AiProblem
import ca.kpu.visitwise.data.repository.AiSummaryRepository
import ca.kpu.visitwise.data.repository.ProfileRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.net.ConnectException

/** Checks the visit detail screen: its sections, ticking an item done, and the AI summary. */
class VisitDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val tables = FakeVisitTables()
    private val repository = VisitRepository(tables.visitDao, tables.visitItemDao)
    private val ollama = FakeOllamaApi()
    private val profileRepository = ProfileRepository(FakePreferencesDataStore())
    private val savedStateHandle = SavedStateHandle()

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

    @Test
    fun noTranscriptOrNotes_cannotSummarize() = runTest {
        val viewModel = createViewModel(tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY)))
        collectInBackground(viewModel.uiState)

        viewModel.summarize()

        assertFalse(viewModel.uiState.value.canSummarize)
        assertTrue(ollama.chatRequests.isEmpty())
        assertEquals(AiSummaryStep.Idle, viewModel.uiState.value.aiStep)
    }

    @Test
    fun notesOnly_areSummarizedInstead() = runTest {
        val visitId = tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY).copy(notes = "Rest the knee for a week."))
        val viewModel = createViewModel(visitId)
        collectInBackground(viewModel.uiState)

        viewModel.summarize()

        assertTrue(viewModel.uiState.value.summarizesNotes)
        val sent = ollama.chatRequests.single()
        assertTrue(sent.contains("notes from the visit") && sent.contains("Rest the knee for a week."))
        assertEquals("You had a check-up.", viewModel.uiState.value.summaryDraft?.overview)
    }

    @Test
    fun summarize_worksBeforeTheScreenHasLoaded() = runTest {
        // The AI tab's Summarize button starts the summary as the details screen opens.
        val viewModel = createViewModel(insertVisitWithTranscript())

        viewModel.summarize()
        collectInBackground(viewModel.uiState)

        assertEquals("You had a check-up.", viewModel.uiState.value.summaryDraft?.overview)
    }

    @Test
    fun summarize_sendsTheScrubbedTranscript_andOpensADraft() = runTest {
        profileRepository.saveDetails(firstName = "Jordan", birthYear = null, heightCm = null)
        val viewModel = createViewModel(insertVisitWithTranscript())
        collectInBackground(viewModel.uiState)

        viewModel.summarize()

        val sent = ollama.chatRequests.single()
        assertFalse(sent.contains("Jordan"))
        assertFalse(sent.contains("Morgan"))
        assertTrue(sent.contains("[Patient]") && sent.contains("[Doctor]"))
        val state = viewModel.uiState.value
        assertEquals("You had a check-up.", state.summaryDraft?.overview)
        assertNull(state.summary)
        assertEquals(AiSummaryStep.Idle, state.aiStep)
    }

    @Test
    fun checkedDraft_isSavedWithTheVisit() = runTest {
        val visitId = insertVisitWithTranscript()
        val viewModel = createViewModel(visitId)
        collectInBackground(viewModel.uiState)
        viewModel.summarize()

        viewModel.onDraftChanged(SummaryField.FOLLOW_UPS, "Blood test\nCome back in 4 weeks")
        viewModel.saveSummary()

        val saved = VisitSummary.fromJson(tables.allVisits.single().summaryJson!!)
        assertEquals(listOf("Blood test", "Come back in 4 weeks"), saved?.followUps)
        assertNull(viewModel.uiState.value.summaryDraft)
        assertEquals(saved, viewModel.uiState.value.summary)
    }

    @Test
    fun discard_keepsNothing() = runTest {
        val viewModel = createViewModel(insertVisitWithTranscript())
        collectInBackground(viewModel.uiState)
        viewModel.summarize()

        viewModel.discardDraft()

        assertNull(viewModel.uiState.value.summaryDraft)
        assertNull(tables.allVisits.single().summaryJson)
    }

    @Test
    fun draft_survivesTheScreenBeingRecreated() = runTest {
        val visitId = insertVisitWithTranscript()
        val viewModel = createViewModel(visitId)
        collectInBackground(viewModel.uiState)
        viewModel.summarize()
        viewModel.onDraftChanged(SummaryField.OVERVIEW, "My own words.")

        // A new ViewModel with the same SavedStateHandle is what Android builds after it closed the app.
        val restored = createViewModel(visitId)
        collectInBackground(restored.uiState)

        assertEquals("My own words.", restored.uiState.value.summaryDraft?.overview)
    }

    @Test
    fun aiNotRunning_saysSo() = runTest {
        ollama.error = ConnectException()
        val viewModel = createViewModel(insertVisitWithTranscript())
        collectInBackground(viewModel.uiState)

        viewModel.summarize()

        assertEquals(AiSummaryStep.Failed(AiProblem.NOT_RUNNING), viewModel.uiState.value.aiStep)
        assertNull(viewModel.uiState.value.summaryDraft)
    }

    @Test
    fun editSavedSummary_opensItAsADraft() = runTest {
        val saved = VisitSummary(overview = "Saved before.", instructions = listOf("Rest"))
        val visitId = tables.visitDao.insert(
            completedVisit(TEST_VISIT_TODAY).copy(transcript = TRANSCRIPT, summaryJson = saved.toJson()),
        )
        val viewModel = createViewModel(visitId)
        collectInBackground(viewModel.uiState)

        viewModel.editSummary()

        assertEquals(saved, viewModel.uiState.value.summaryDraft?.toSummary())
    }

    private suspend fun insertVisitWithTranscript(): Long =
        tables.visitDao.insert(
            completedVisit(TEST_VISIT_TODAY).copy(transcript = TRANSCRIPT, doctorName = "Dr. Morgan"),
        )

    private fun createViewModel(visitId: Long): VisitDetailViewModel {
        savedStateHandle[VisitDetailViewModel.KEY_VISIT_ID] = visitId
        return VisitDetailViewModel(
            repository,
            AiSummaryRepository(ollama, "qwen2.5:7b"),
            profileRepository,
            savedStateHandle,
        )
    }

    private companion object {
        const val TRANSCRIPT = "Doctor: Hi Jordan, I'm Dr. Morgan.\nPatient: Hi."
    }
}
