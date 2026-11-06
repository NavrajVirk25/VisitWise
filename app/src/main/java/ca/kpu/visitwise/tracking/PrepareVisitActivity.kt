package ca.kpu.visitwise.tracking

import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.AllowedDays
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.fullDateText
import ca.kpu.visitwise.core.mediumDateText
import ca.kpu.visitwise.core.reattachDatePicker
import ca.kpu.visitwise.core.setTextIfDifferent
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.core.shortDateText
import ca.kpu.visitwise.core.showDatePicker
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.databinding.ActivityPrepareVisitBinding
import ca.kpu.visitwise.visits.ChecklistMenu
import ca.kpu.visitwise.visits.VisitField
import ca.kpu.visitwise.visits.VisitInputLimits
import ca.kpu.visitwise.visits.VisitItemAdapter
import ca.kpu.visitwise.visits.itemTextErrorMessage
import ca.kpu.visitwise.visits.reasonErrorMessage
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Helps the patient get ready for their next visit: plan it (or change or clear the plan),
 * write questions for the doctor and tick them off as asked, and see what has happened since
 * the last visit (medication doses taken, readings outside the usual range, open follow-ups).
 *
 * The typed plan and question live in [PrepareVisitViewModel], so they survive rotation and
 * the app being closed in the background.
 */
class PrepareVisitActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrepareVisitBinding

    private val viewModel: PrepareVisitViewModel by viewModels { PrepareVisitViewModel.Factory }

    private lateinit var questionAdapter: VisitItemAdapter

    /** The confirmation dialog on screen, if any, so it can be closed with the Activity. */
    private var confirmDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityPrepareVisitBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop(includeKeyboard = true)
        setUpToolbar(binding.appBar.toolbar, R.string.prepare_visit_title, showUpArrow = true)
        markHeadings()
        binding.layoutPlanReason.counterMaxLength = VisitInputLimits.REASON_MAX_LENGTH
        binding.layoutQuestion.counterMaxLength = VisitInputLimits.ITEM_TEXT_MAX_LENGTH
        questionAdapter = VisitItemAdapter(
            onCheckedChange = viewModel::setQuestionAsked,
            menu = ChecklistMenu(R.menu.menu_question_item, ::onQuestionMenuClick),
        )
        binding.listQuestions.adapter = questionAdapter
        listenForInput()
        reattachDatePicker(PLAN_DATE_PICKER_TAG, viewModel::onPlanDateChanged)
        observeState()
    }

    override fun onDestroy() {
        // Without this, a dialog left open during rotation would be "leaked": its window would
        // outlive the Activity it belongs to.
        confirmDialog?.dismiss()
        super.onDestroy()
    }

    /** Marks the card titles as headings so TalkBack users can jump between them. */
    private fun markHeadings() {
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        listOf(binding.textNextVisitTitle, binding.textQuestionsTitle, binding.textSinceTitle)
            .forEach { ViewCompat.setAccessibilityHeading(it, true) }
    }

    /** Sends every change the user makes to the ViewModel. */
    private fun listenForInput() {
        binding.inputPlanDate.setOnClickListener { showPlanDatePicker() }
        binding.inputPlanReason.doAfterTextChanged { viewModel.onPlanReasonChanged(it.toString()) }
        binding.buttonSavePlan.setOnClickListener { viewModel.savePlan() }
        binding.buttonCancelPlan.setOnClickListener { viewModel.cancelEditingPlan() }
        binding.buttonEditPlan.setOnClickListener { viewModel.editPlannedVisit() }
        binding.buttonClearPlan.setOnClickListener { confirmClearPlan() }
        binding.inputQuestion.doAfterTextChanged { viewModel.onQuestionTextChanged(it.toString()) }
        binding.buttonSaveQuestion.setOnClickListener { viewModel.saveQuestion() }
        binding.buttonCancelQuestion.setOnClickListener { viewModel.cancelEditingQuestion() }
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: PrepareVisitUiState) {
        renderNextVisit(state)
        renderPlanForm(state)
        renderQuestions(state)
        renderSinceLastVisit(state)
        state.deletedQuestion?.let(::confirmQuestionDeleted)
    }

    /** Shows the planned visit with Edit and Clear, unless the plan form is shown instead. */
    private fun renderNextVisit(state: PrepareVisitUiState) {
        val planned = state.plannedVisit
        binding.layoutPlanned.isVisible = !state.isLoading && planned != null && !state.planDraft.isEditing
        if (planned != null) {
            binding.textPlannedDate.text = fullDateText(planned.date)
            binding.textPlannedReason.text = planned.reason
        }
    }

    private fun renderPlanForm(state: PrepareVisitUiState) {
        val draft = state.planDraft
        binding.layoutPlanForm.isVisible = state.showPlanForm
        binding.textPlanHint.isVisible = !draft.isEditing
        binding.buttonCancelPlan.isVisible = draft.isEditing
        binding.inputPlanDate.setText(draft.date?.let(::mediumDateText).orEmpty())
        binding.inputPlanReason.setTextIfDifferent(draft.reason)
        binding.layoutPlanDate.error =
            if (VisitField.DATE in state.planErrors) getString(R.string.visit_error_plan_date) else null
        binding.layoutPlanReason.error =
            if (VisitField.REASON in state.planErrors) reasonErrorMessage(this, draft.reason) else null
    }

    /**
     * Shows the questions and the question field. While a question is being changed, the button
     * reads "Save changes" and a Cancel button appears.
     */
    private fun renderQuestions(state: PrepareVisitUiState) {
        binding.textQuestionsHint.isVisible = !state.isLoading && state.plannedVisit == null
        questionAdapter.submitList(state.questions)
        binding.textQuestionsEmpty.isVisible = !state.isLoading && state.questions.isEmpty()

        val draft = state.questionDraft
        val isEditing = draft.editingId != null
        binding.inputQuestion.setTextIfDifferent(draft.text)
        binding.buttonSaveQuestion.setText(
            if (isEditing) R.string.prepare_question_save_changes else R.string.prepare_question_add,
        )
        binding.buttonCancelQuestion.isVisible = isEditing
        binding.layoutQuestion.error = itemTextErrorMessage(this, state.questionError, R.string.prepare_question_error)
    }

    /**
     * Fills the "Since your last visit" card, hiding each line that has nothing to say. With no
     * visit recorded yet, the card is hidden and a short explanation is shown instead.
     */
    private fun renderSinceLastVisit(state: PrepareVisitUiState) {
        val summary = state.sinceLastVisit
        binding.cardSince.isVisible = summary != null
        binding.textSinceNoVisit.isVisible = !state.isLoading && summary == null
        if (summary == null) return

        binding.textSinceDays.text = daysSinceText(summary)
        val adherence = summary.adherencePercent
        binding.textSinceAdherence.isVisible = adherence != null
        if (adherence != null) {
            binding.textSinceAdherence.text = getString(R.string.prepare_since_adherence, adherence)
        }
        binding.layoutSinceReadings.isVisible = summary.outOfRangeCounts.isNotEmpty()
        binding.textSinceReadings.text = summary.outOfRangeCounts
            .map { (type, count) -> readingLine(type, count) }
            .joinToString(separator = "\n")
        renderOpenFollowUps(summary.openFollowUps)
    }

    /** "32 days since your visit on Oct 3", or "Your last visit was today". */
    private fun daysSinceText(summary: SinceLastVisitSummary): String {
        val days = summary.daysSinceLastVisit
        if (days == 0L) return getString(R.string.prepare_since_today)
        // A day count always fits in an Int; the plural rules only take an Int.
        return resources.getQuantityString(
            R.plurals.prepare_since_days,
            days.toInt(),
            days,
            shortDateText(summary.lastVisitDate),
        )
    }

    /** "Blood pressure: 3 outside the usual range", or "Symptoms: 1 rated severe". */
    private fun readingLine(type: HealthEntryType, count: Int): String {
        val countRes = if (type == HealthEntryType.SYMPTOM) {
            R.plurals.health_summary_severe
        } else {
            R.plurals.health_summary_out_of_range
        }
        val countText = resources.getQuantityString(countRes, count, count)
        return getString(R.string.prepare_since_reading_line, getString(textFor(type).label), countText)
    }

    /** "2 open follow-ups" followed by one line per follow-up; both hidden when there are none. */
    private fun renderOpenFollowUps(followUps: List<VisitItem>) {
        binding.textSinceFollowUps.isVisible = followUps.isNotEmpty()
        binding.textSinceFollowUpList.isVisible = followUps.isNotEmpty()
        binding.textSinceFollowUps.text =
            resources.getQuantityString(R.plurals.prepare_since_open_follow_ups, followUps.size, followUps.size)
        binding.textSinceFollowUpList.text = followUps.joinToString(separator = "\n") { followUp ->
            val dueDate = followUp.dueDate
            if (dueDate == null) {
                getString(R.string.prepare_since_follow_up_line, followUp.text)
            } else {
                getString(R.string.prepare_since_follow_up_line_due, followUp.text, shortDateText(dueDate))
            }
        }
    }

    /** Handles Edit and Delete in a question's menu. */
    private fun onQuestionMenuClick(menuItemId: Int, question: VisitItem) {
        when (menuItemId) {
            R.id.action_edit_question -> {
                viewModel.startEditingQuestion(question)
                binding.inputQuestion.requestFocus()
            }
            R.id.action_delete_question -> viewModel.deleteQuestion(question)
        }
    }

    /** Confirms a deleted question with Undo. */
    private fun confirmQuestionDeleted(question: VisitItem) {
        Snackbar.make(binding.root, R.string.prepare_question_deleted, Snackbar.LENGTH_LONG)
            .setAction(R.string.action_undo) { viewModel.undoDeleteQuestion(question) }
            .show()
        viewModel.deletionShown()
    }

    /** Asks before clearing the plan, explaining that the questions are kept. */
    private fun confirmClearPlan() {
        confirmDialog?.dismiss()
        confirmDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.prepare_clear_dialog_title)
            .setMessage(R.string.prepare_clear_dialog_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.prepare_clear_plan) { _, _ -> viewModel.clearPlannedVisit() }
            .show()
    }

    /** Days before today are greyed out, since a planned visit is still to come. */
    private fun showPlanDatePicker() {
        val state = viewModel.uiState.value
        showDatePicker(
            tag = PLAN_DATE_PICKER_TAG,
            titleRes = R.string.prepare_plan_date,
            selection = state.planDraft.date ?: state.today,
            today = state.today,
            allowedDays = AllowedDays.FROM_TODAY,
            onPicked = viewModel::onPlanDateChanged,
        )
    }

    private companion object {
        const val PLAN_DATE_PICKER_TAG = "plan_date_picker"
    }
}
