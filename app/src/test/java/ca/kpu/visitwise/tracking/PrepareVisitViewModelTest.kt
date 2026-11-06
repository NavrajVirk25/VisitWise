package ca.kpu.visitwise.tracking

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.repository.DoseRepository
import ca.kpu.visitwise.data.repository.HealthRepository
import ca.kpu.visitwise.data.repository.VisitRepository
import ca.kpu.visitwise.medications.FakeDoseLogDao
import ca.kpu.visitwise.medications.FakeMedicationDao
import ca.kpu.visitwise.visits.FakeVisitTables
import ca.kpu.visitwise.visits.ItemTextError
import ca.kpu.visitwise.visits.TEST_VISIT_NOW
import ca.kpu.visitwise.visits.TEST_VISIT_TODAY
import ca.kpu.visitwise.visits.VisitField
import ca.kpu.visitwise.visits.completedVisit
import ca.kpu.visitwise.visits.followUp
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/** Checks planning the next visit, its questions, and the "Since your last visit" summary. */
class PrepareVisitViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = Clock.fixed(TEST_VISIT_NOW, ZoneOffset.UTC)
    private val tables = FakeVisitTables()
    private val healthEntryDao = FakeHealthEntryDao()
    private val visitRepository = VisitRepository(tables.visitDao, tables.visitItemDao)
    private val savedStateHandle = SavedStateHandle()
    private lateinit var viewModel: PrepareVisitViewModel

    // Created here, not as a field initializer, so the rule has already swapped the main
    // dispatcher that viewModelScope uses.
    @Before
    fun setUp() {
        viewModel = createViewModel()
    }

    @Test
    fun nothingPlannedOrRecorded_showsPlanFormAndNoSummary() {
        val state = viewModel.uiState.value

        assertFalse(state.isLoading)
        assertNull(state.plannedVisit)
        assertTrue(state.showPlanForm)
        assertNull(state.sinceLastVisit)
    }

    @Test
    fun savePlan_withoutDateOrReason_marksBoth() {
        viewModel.savePlan()

        assertEquals(setOf(VisitField.DATE, VisitField.REASON), viewModel.uiState.value.planErrors)
        assertTrue(tables.allVisits.isEmpty())
    }

    @Test
    fun savePlan_pastDate_marksDate() {
        viewModel.onPlanDateChanged(TEST_VISIT_TODAY.minusDays(1))
        viewModel.onPlanReasonChanged("Check-up")

        viewModel.savePlan()

        assertEquals(setOf(VisitField.DATE), viewModel.uiState.value.planErrors)
    }

    @Test
    fun questionWithoutPlan_isUnattached_andPlanningAttachesIt() {
        addQuestion("Can I lower my dose?")
        assertNull(tables.allItems.single().visitId)

        planVisit(TEST_VISIT_TODAY.plusDays(18), "Diabetes review")

        val state = viewModel.uiState.value
        val planned = state.plannedVisit!!
        assertEquals(VisitStatus.PLANNED, planned.status)
        assertEquals("Diabetes review", planned.reason)
        assertFalse(state.showPlanForm)
        assertEquals(planned.id, tables.allItems.single().visitId)
        assertEquals(listOf("Can I lower my dose?"), state.questions.map { it.text })
    }

    @Test
    fun questionWithPlan_isAttachedToIt() {
        planVisit(TEST_VISIT_TODAY, "Check-up")

        addQuestion("Is my blood pressure OK?")

        assertEquals(viewModel.uiState.value.plannedVisit!!.id, tables.allItems.single().visitId)
    }

    @Test
    fun editPlannedVisit_thenSave_changesTheSameVisit() {
        planVisit(TEST_VISIT_TODAY.plusDays(3), "Check-up")
        viewModel.editPlannedVisit()
        assertTrue(viewModel.uiState.value.showPlanForm)
        assertEquals("Check-up", viewModel.uiState.value.planDraft.reason)

        viewModel.onPlanDateChanged(TEST_VISIT_TODAY.plusDays(10))
        viewModel.savePlan()

        val visit = tables.allVisits.single()
        assertEquals(TEST_VISIT_TODAY.plusDays(10), visit.date)
        assertFalse(viewModel.uiState.value.showPlanForm)
    }

    @Test
    fun clearPlannedVisit_keepsItsQuestionsUnattached() {
        planVisit(TEST_VISIT_TODAY.plusDays(3), "Check-up")
        addQuestion("Is my blood pressure OK?")

        viewModel.clearPlannedVisit()

        assertTrue(tables.allVisits.isEmpty())
        assertNull(tables.allItems.single().visitId)
        assertEquals(listOf("Is my blood pressure OK?"), viewModel.uiState.value.questions.map { it.text })
    }

    @Test
    fun saveQuestion_blank_showsErrorAndSavesNothing() {
        viewModel.onQuestionTextChanged("  ")

        viewModel.saveQuestion()

        assertEquals(ItemTextError.BLANK, viewModel.uiState.value.questionError)
        assertTrue(tables.allItems.isEmpty())
    }

    @Test
    fun saveQuestion_tooLong_showsError() {
        viewModel.onQuestionTextChanged("a".repeat(501))

        viewModel.saveQuestion()

        assertEquals(ItemTextError.TOO_LONG, viewModel.uiState.value.questionError)
    }

    @Test
    fun editQuestion_changesItsText() {
        addQuestion("Old text")
        val saved = viewModel.uiState.value.questions.single()

        viewModel.startEditingQuestion(saved)
        assertEquals("Old text", viewModel.uiState.value.questionDraft.text)
        viewModel.onQuestionTextChanged("New text")
        viewModel.saveQuestion()

        assertEquals(listOf("New text"), tables.allItems.map { it.text })
        assertNull(viewModel.uiState.value.questionDraft.editingId)
        assertEquals("", viewModel.uiState.value.questionDraft.text)
    }

    @Test
    fun setQuestionAsked_savesTheTick() {
        addQuestion("Is this normal?")

        viewModel.setQuestionAsked(viewModel.uiState.value.questions.single(), asked = true)

        assertTrue(tables.allItems.single().done)
    }

    @Test
    fun deleteQuestion_thenUndo_restoresIt() {
        addQuestion("Is this normal?")
        val saved = viewModel.uiState.value.questions.single()

        viewModel.deleteQuestion(saved)
        assertTrue(viewModel.uiState.value.questions.isEmpty())
        assertEquals(saved, viewModel.uiState.value.deletedQuestion)

        viewModel.deletionShown()
        viewModel.undoDeleteQuestion(saved)

        assertNull(viewModel.uiState.value.deletedQuestion)
        assertEquals(listOf(saved), viewModel.uiState.value.questions)
    }

    @Test
    fun completedVisit_showsSinceLastVisitSummary() = runTest {
        val visitId = tables.visitDao.insert(completedVisit(TEST_VISIT_TODAY.minusDays(10)))
        tables.visitItemDao.insert(followUp("Book a blood test", visitId))
        tables.visitItemDao.insert(followUp("Already done", visitId, done = true))
        healthEntryDao.insert(bloodPressure(150.0, 95.0, at = TEST_VISIT_NOW))

        val summary = viewModel.uiState.value.sinceLastVisit!!

        assertEquals(10L, summary.daysSinceLastVisit)
        assertNull(summary.adherencePercent)
        assertEquals(1, summary.outOfRangeCounts.values.single())
        assertEquals(listOf("Book a blood test"), summary.openFollowUps.map { it.text })
    }

    @Test
    fun drafts_areRestoredFromSavedState() {
        viewModel.onPlanReasonChanged("Check-up")
        viewModel.onQuestionTextChanged("Half-typed question")

        // A new ViewModel with the same SavedStateHandle is what Android builds after rotation
        // or after it closed the app in the background and the user came back.
        val restored = createViewModel().uiState.value

        assertEquals("Check-up", restored.planDraft.reason)
        assertEquals("Half-typed question", restored.questionDraft.text)
    }

    private fun planVisit(date: LocalDate, reason: String) {
        viewModel.onPlanDateChanged(date)
        viewModel.onPlanReasonChanged(reason)
        viewModel.savePlan()
    }

    private fun addQuestion(text: String) {
        viewModel.onQuestionTextChanged(text)
        viewModel.saveQuestion()
    }

    private fun createViewModel() = PrepareVisitViewModel(
        visitRepository = visitRepository,
        doseRepository = DoseRepository(FakeMedicationDao(), FakeDoseLogDao(), clock),
        healthRepository = HealthRepository(healthEntryDao),
        savedStateHandle = savedStateHandle,
        clock = clock,
    )
}
