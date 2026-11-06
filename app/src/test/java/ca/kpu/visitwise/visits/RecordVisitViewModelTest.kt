package ca.kpu.visitwise.visits

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.repository.VisitRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.ZoneOffset

/** Checks the record-visit form: defaults, validation, follow-ups, planned visits and saving. */
class RecordVisitViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = Clock.fixed(TEST_VISIT_NOW, ZoneOffset.UTC)
    private val tables = FakeVisitTables()
    private val repository = VisitRepository(tables.visitDao, tables.visitItemDao)
    private val savedStateHandle = SavedStateHandle()
    private lateinit var viewModel: RecordVisitViewModel

    // Created here, not as a field initializer, so the rule has already swapped the main
    // dispatcher that viewModelScope uses.
    @Before
    fun setUp() {
        viewModel = createViewModel()
    }

    @Test
    fun newForm_isDatedTodayAndEmpty() {
        val state = viewModel.uiState.value

        assertEquals(TEST_VISIT_TODAY, state.draft.date)
        assertEquals("", state.draft.reason)
        assertTrue(state.draft.followUps.isEmpty())
        assertFalse(state.showPlannedPrompt)
    }

    @Test
    fun save_withoutReason_marksReasonAndSavesNothing() {
        viewModel.save()

        assertEquals(setOf(VisitField.REASON), viewModel.uiState.value.invalidFields)
        assertTrue(tables.allVisits.isEmpty())
    }

    @Test
    fun save_futureDate_marksDate() {
        viewModel.onReasonChanged("Check-up")
        viewModel.onDateChanged(TEST_VISIT_TODAY.plusDays(1))

        viewModel.save()

        assertEquals(setOf(VisitField.DATE), viewModel.uiState.value.invalidFields)
    }

    @Test
    fun editingField_clearsItsError() {
        viewModel.save()

        viewModel.onReasonChanged("C")

        assertTrue(viewModel.uiState.value.invalidFields.isEmpty())
    }

    @Test
    fun addFollowUp_blank_showsError() {
        viewModel.onNewFollowUpTextChanged("   ")

        viewModel.addFollowUp()

        assertEquals(ItemTextError.BLANK, viewModel.uiState.value.followUpError)
        assertTrue(viewModel.uiState.value.draft.followUps.isEmpty())
    }

    @Test
    fun addFollowUp_addsItAndEmptiesTheFields() {
        val due = TEST_VISIT_TODAY.plusDays(7)
        viewModel.onNewFollowUpTextChanged(" Book a blood test ")
        viewModel.onNewFollowUpDueDateChanged(due)

        viewModel.addFollowUp()

        val draft = viewModel.uiState.value.draft
        assertEquals(listOf(FollowUpDraft("Book a blood test", due)), draft.followUps)
        assertEquals("", draft.newFollowUpText)
        assertNull(draft.newFollowUpDueDate)
    }

    @Test
    fun removeFollowUp_removesOnlyThatOne() {
        addFollowUp("First")
        addFollowUp("Second")
        addFollowUp("Third")

        viewModel.removeFollowUp(1)

        assertEquals(listOf("First", "Third"), viewModel.uiState.value.draft.followUps.map { it.text })
    }

    @Test
    fun save_storesCompletedVisitWithFollowUps() {
        viewModel.onDateChanged(TEST_VISIT_TODAY.minusDays(1))
        viewModel.onReasonChanged("  Blood pressure check ")
        viewModel.onDoctorNameChanged("   ")
        viewModel.onNotesChanged("Keep the same dose.")
        addFollowUp("Book a blood test")
        // Typed but Add was not pressed: still saved.
        viewModel.onNewFollowUpTextChanged("Buy a home monitor")

        viewModel.save()

        val visit = tables.allVisits.single()
        assertEquals(VisitStatus.COMPLETED, visit.status)
        assertEquals(TEST_VISIT_TODAY.minusDays(1), visit.date)
        assertEquals("Blood pressure check", visit.reason)
        assertNull(visit.doctorName)
        assertEquals("Keep the same dose.", visit.notes)
        assertEquals(listOf("Book a blood test", "Buy a home monitor"), tables.allItems.map { it.text })
        assertTrue(tables.allItems.all { it.visitId == visit.id && it.type == VisitItemType.FOLLOW_UP })
        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun plannedVisitDueToday_isOffered() = runTest {
        tables.visitDao.insert(plannedVisit(TEST_VISIT_TODAY))

        assertTrue(viewModel.uiState.value.showPlannedPrompt)
    }

    @Test
    fun plannedVisitInFuture_isNotOffered() = runTest {
        tables.visitDao.insert(plannedVisit(TEST_VISIT_TODAY.plusDays(1)))

        assertFalse(viewModel.uiState.value.showPlannedPrompt)
    }

    @Test
    fun confirmPlannedVisit_thenSave_completesItAndKeepsItsQuestions() = runTest {
        val plannedDate = TEST_VISIT_TODAY.minusDays(2)
        val plannedId = tables.visitDao.insert(plannedVisit(plannedDate, reason = "Diabetes review"))
        tables.visitItemDao.insert(question("Can I lower my dose?", visitId = plannedId))

        viewModel.confirmPlannedVisit()

        val draft = viewModel.uiState.value.draft
        assertEquals(plannedDate, draft.date)
        assertEquals("Diabetes review", draft.reason)
        assertFalse(viewModel.uiState.value.showPlannedPrompt)

        addFollowUp("Book a blood test")
        viewModel.save()

        val visit = tables.allVisits.single()
        assertEquals(plannedId, visit.id)
        assertEquals(VisitStatus.COMPLETED, visit.status)
        assertEquals(
            setOf(VisitItemType.QUESTION, VisitItemType.FOLLOW_UP),
            tables.allItems.filter { it.visitId == plannedId }.map { it.type }.toSet(),
        )
    }

    @Test
    fun confirmPlannedVisit_keepsReasonAlreadyTyped() = runTest {
        tables.visitDao.insert(plannedVisit(TEST_VISIT_TODAY, reason = "Planned reason"))
        viewModel.onReasonChanged("My own reason")

        viewModel.confirmPlannedVisit()

        assertEquals("My own reason", viewModel.uiState.value.draft.reason)
    }

    @Test
    fun dismissPlannedVisit_savesANewVisit() = runTest {
        tables.visitDao.insert(plannedVisit(TEST_VISIT_TODAY))
        viewModel.dismissPlannedVisit()
        viewModel.onReasonChanged("Walk-in clinic")

        viewModel.save()

        assertFalse(viewModel.uiState.value.showPlannedPrompt)
        assertEquals(
            listOf(VisitStatus.PLANNED, VisitStatus.COMPLETED),
            tables.allVisits.map { it.status },
        )
    }

    @Test
    fun draft_isRestoredFromSavedState() {
        viewModel.onReasonChanged("Check-up")
        addFollowUp("Book a blood test")

        // A new ViewModel with the same SavedStateHandle is what Android builds after rotation
        // or after it closed the app in the background and the user came back.
        val restored = createViewModel().uiState.value.draft

        assertEquals("Check-up", restored.reason)
        assertEquals(listOf("Book a blood test"), restored.followUps.map { it.text })
    }

    private fun addFollowUp(text: String) {
        viewModel.onNewFollowUpTextChanged(text)
        viewModel.addFollowUp()
    }

    private fun createViewModel() = RecordVisitViewModel(repository, savedStateHandle, clock)
}
