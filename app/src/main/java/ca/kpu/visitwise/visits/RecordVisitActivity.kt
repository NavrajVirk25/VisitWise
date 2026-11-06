package ca.kpu.visitwise.visits

import android.annotation.SuppressLint
import android.os.Bundle
import androidx.activity.viewModels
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
import ca.kpu.visitwise.core.mediumDateText
import ca.kpu.visitwise.core.reattachDatePicker
import ca.kpu.visitwise.core.setTextIfDifferent
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.core.shortDateText
import ca.kpu.visitwise.core.showDatePicker
import ca.kpu.visitwise.databinding.ActivityRecordVisitBinding
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

/**
 * Form for recording a visit with typed notes: date, reason, optional doctor's name, notes and
 * a list of follow-ups. If a planned visit is due today or earlier, it asks whether this is that
 * visit, and saving then completes it, keeping the questions written for it.
 * Closes itself once the visit is saved.
 *
 * The typed input lives in [RecordVisitViewModel], so it survives rotation and the app being
 * closed in the background. The doctor's name is stored on this phone only and is never sent
 * to the AI.
 */
class RecordVisitActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRecordVisitBinding

    private val viewModel: RecordVisitViewModel by viewModels { RecordVisitViewModel.Factory }

    private lateinit var followUpAdapter: FollowUpDraftAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityRecordVisitBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop(includeKeyboard = true)
        setUpToolbar(binding.appBar.toolbar, R.string.record_visit_title, showUpArrow = true)
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        ViewCompat.setAccessibilityHeading(binding.textFollowUpsTitle, true)
        setCounterLimits()
        followUpAdapter = FollowUpDraftAdapter(onRemoveClick = viewModel::removeFollowUp)
        binding.listFollowUps.adapter = followUpAdapter
        listenForInput()
        letNotesScrollInsidePage()
        reattachDatePicker(VISIT_DATE_PICKER_TAG, viewModel::onDateChanged)
        reattachDatePicker(DUE_DATE_PICKER_TAG, viewModel::onNewFollowUpDueDateChanged)
        observeState()
    }

    /** Sets each counter's limit from [VisitInputLimits], so the limits are defined in one place. */
    private fun setCounterLimits() {
        binding.layoutReason.counterMaxLength = VisitInputLimits.REASON_MAX_LENGTH
        binding.layoutDoctor.counterMaxLength = VisitInputLimits.DOCTOR_NAME_MAX_LENGTH
        binding.layoutNewFollowUp.counterMaxLength = VisitInputLimits.ITEM_TEXT_MAX_LENGTH
    }

    /** Sends every change the user makes to the ViewModel. */
    private fun listenForInput() {
        binding.inputReason.doAfterTextChanged { viewModel.onReasonChanged(it.toString()) }
        binding.inputDoctor.doAfterTextChanged { viewModel.onDoctorNameChanged(it.toString()) }
        binding.inputNotes.doAfterTextChanged { viewModel.onNotesChanged(it.toString()) }
        binding.inputNewFollowUp.doAfterTextChanged { viewModel.onNewFollowUpTextChanged(it.toString()) }
        binding.inputDate.setOnClickListener { showVisitDatePicker() }
        binding.inputNewFollowUpDue.setOnClickListener { showDueDatePicker() }
        binding.layoutNewFollowUpDue.setEndIconOnClickListener { viewModel.onNewFollowUpDueDateChanged(null) }
        binding.buttonAddFollowUp.setOnClickListener { viewModel.addFollowUp() }
        binding.buttonPlannedYes.setOnClickListener { viewModel.confirmPlannedVisit() }
        binding.buttonPlannedNo.setOnClickListener { viewModel.dismissPlannedVisit() }
        binding.buttonSave.setOnClickListener { viewModel.save() }
    }

    /**
     * Lets the notes field scroll its own lines. Without this, the page around it takes every
     * up or down drag, so notes longer than 5 lines could not be scrolled by touch.
     *
     * The listener returns false, so the field still handles the touch normally (including the
     * tap that places the cursor); that is why lint's warning about clicks does not apply.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun letNotesScrollInsidePage() {
        binding.inputNotes.setOnTouchListener { view, _ ->
            if (view.canScrollVertically(SCROLL_UP) || view.canScrollVertically(SCROLL_DOWN)) {
                view.parent.requestDisallowInterceptTouchEvent(true)
            }
            false
        }
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: RecordVisitUiState) {
        if (state.isSaved) {
            finish()
            return
        }
        val draft = state.draft
        renderPlannedCard(state)
        binding.inputDate.setText(mediumDateText(draft.date))
        binding.inputReason.setTextIfDifferent(draft.reason)
        binding.inputDoctor.setTextIfDifferent(draft.doctorName)
        binding.inputNotes.setTextIfDifferent(draft.notes)
        binding.inputNewFollowUp.setTextIfDifferent(draft.newFollowUpText)
        binding.inputNewFollowUpDue.setText(draft.newFollowUpDueDate?.let(::mediumDateText).orEmpty())
        binding.layoutNewFollowUpDue.isEndIconVisible = draft.newFollowUpDueDate != null
        followUpAdapter.submitList(draft.followUps)
        renderErrors(state)
        binding.buttonSave.isEnabled = !state.isSaving
    }

    /**
     * Before an answer: "Is this your visit planned for Nov 22?" with No and Yes. After Yes: that
     * saving will complete it, with a button to undo the choice. Hidden otherwise.
     */
    private fun renderPlannedCard(state: RecordVisitUiState) {
        val linked = state.linkedPlannedVisit
        val shown = linked ?: state.plannedVisit?.takeIf { state.showPlannedPrompt }
        binding.cardPlanned.isVisible = shown != null
        if (shown == null) return

        val date = shortDateText(shown.date)
        binding.textPlannedReason.text = shown.reason
        binding.buttonPlannedYes.isVisible = linked == null
        if (linked == null) {
            binding.textPlannedTitle.text = getString(R.string.record_visit_planned_question, date)
            binding.buttonPlannedNo.setText(R.string.record_visit_planned_no)
        } else {
            binding.textPlannedTitle.text = getString(R.string.record_visit_planned_linked, date)
            binding.buttonPlannedNo.setText(R.string.record_visit_planned_unlink)
        }
    }

    /** Shows an error under each invalid field, and clears the others. */
    private fun renderErrors(state: RecordVisitUiState) {
        val invalid = state.invalidFields
        showError(binding.layoutDate, VisitField.DATE in invalid) { getString(R.string.visit_error_future_date) }
        showError(binding.layoutReason, VisitField.REASON in invalid) {
            reasonErrorMessage(this, state.draft.reason)
        }
        showError(binding.layoutDoctor, VisitField.DOCTOR_NAME in invalid) {
            tooLongMessage(this, VisitInputLimits.DOCTOR_NAME_MAX_LENGTH)
        }
        showError(binding.layoutNotes, VisitField.NOTES in invalid) {
            tooLongMessage(this, VisitInputLimits.NOTES_MAX_LENGTH)
        }
        binding.layoutNewFollowUp.error =
            itemTextErrorMessage(this, state.followUpError, R.string.record_visit_error_follow_up)
    }

    /** Shows the text from [message] under [layout] when [isInvalid], and clears it otherwise. */
    private fun showError(layout: TextInputLayout, isInvalid: Boolean, message: () -> String) {
        layout.error = if (isInvalid) message() else null
    }

    /** Days after today are greyed out, since a recorded visit has already happened. */
    private fun showVisitDatePicker() {
        val state = viewModel.uiState.value
        showDatePicker(
            tag = VISIT_DATE_PICKER_TAG,
            titleRes = R.string.visit_field_date,
            selection = state.draft.date,
            today = state.today,
            allowedDays = AllowedDays.UP_TO_TODAY,
            onPicked = viewModel::onDateChanged,
        )
    }

    private fun showDueDatePicker() {
        val state = viewModel.uiState.value
        showDatePicker(
            tag = DUE_DATE_PICKER_TAG,
            titleRes = R.string.record_visit_due_date,
            selection = state.draft.newFollowUpDueDate ?: state.today,
            today = state.today,
            allowedDays = AllowedDays.ANY,
            onPicked = viewModel::onNewFollowUpDueDateChanged,
        )
    }

    private companion object {
        const val VISIT_DATE_PICKER_TAG = "visit_date_picker"
        const val DUE_DATE_PICKER_TAG = "follow_up_due_date_picker"

        /** Direction values for View.canScrollVertically. */
        const val SCROLL_UP = -1
        const val SCROLL_DOWN = 1
    }
}
