package ca.kpu.visitwise.visits

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.BuildConfig
import ca.kpu.visitwise.R
import ca.kpu.visitwise.ai.SummaryDraft
import ca.kpu.visitwise.ai.SummaryField
import ca.kpu.visitwise.ai.VisitSummary
import ca.kpu.visitwise.core.ConfirmDialogFragment
import ca.kpu.visitwise.core.LOCAL_NETWORK_PERMISSION
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.fullDateText
import ca.kpu.visitwise.core.needsLocalNetworkPermission
import ca.kpu.visitwise.core.openAppSettings
import ca.kpu.visitwise.core.setTextIfDifferent
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.repository.AiProblem
import ca.kpu.visitwise.databinding.ActivityVisitDetailBinding
import ca.kpu.visitwise.healthinfo.HealthInfoActivity
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch

/**
 * One completed visit: date, reason, doctor, its plain-language AI summary, notes, transcript,
 * its follow-ups as a checklist (a tick is saved straight away) and the questions that were
 * planned for it.
 *
 * The summary card asks the local AI to summarise the transcript (or the patient's notes), lets
 * the patient check and correct the result, and saves it with the visit.
 *
 * The overflow menu deletes the visit after a confirmation. The delete itself is done by
 * [VisitSummaryActivity], which this screen returns to, so that screen can offer Undo.
 */
class VisitDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVisitDetailBinding

    private val viewModel: VisitDetailViewModel by viewModels { VisitDetailViewModel.Factory }

    private lateinit var followUpAdapter: VisitItemAdapter

    private lateinit var questionAdapter: VisitItemAdapter

    /**
     * Asks for Android 17's permission to reach the computer that runs the AI; once allowed,
     * the summary starts straight away.
     */
    private val localNetworkPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.summarize() else onLocalNetworkRefused()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityVisitDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // The keyboard is included because the summary draft has text fields.
        binding.root.applySystemBarInsetsExceptTop(includeKeyboard = true)
        setUpToolbar(binding.appBar.toolbar, R.string.visit_detail_title, showUpArrow = true)
        markHeadings()
        followUpAdapter = VisitItemAdapter(onCheckedChange = viewModel::setDone)
        questionAdapter = VisitItemAdapter(onCheckedChange = viewModel::setDone)
        binding.listFollowUps.adapter = followUpAdapter
        listenToSummaryCard()
        binding.listQuestions.adapter = questionAdapter
        listenForDeleteConfirmation()
        observeState()
        // Opened from the AI tab's Summarize button: start straight away, but only once, not
        // again when the screen is recreated after rotation.
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_SUMMARIZE, false)) startSummarizing()
    }

    /**
     * Starts the AI summary, first asking for Android 17's permission to reach the computer
     * that runs the AI if the phone does not have it yet.
     */
    private fun startSummarizing() {
        if (needsLocalNetworkPermission(BuildConfig.OLLAMA_BASE_URL)) {
            localNetworkPermission.launch(LOCAL_NETWORK_PERMISSION)
        } else {
            viewModel.summarize()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_visit_detail, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.action_look_up_word -> {
                startActivity(HealthInfoActivity.wordIntent(this))
                true
            }
            R.id.action_delete_visit -> {
                viewModel.uiState.value.visit?.let(::confirmDelete)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }

    /** Marks the section titles as headings so TalkBack users can jump between them. */
    private fun markHeadings() {
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        listOf(
            binding.textDate,
            binding.textAiSummaryTitle,
            binding.textNotesTitle,
            binding.textTranscriptTitle,
            binding.textFollowUpsTitle,
            binding.textQuestionsTitle,
        ).forEach { ViewCompat.setAccessibilityHeading(it, true) }
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: VisitDetailUiState) {
        if (state.isMissing) {
            finish()
            return
        }
        val visit = state.visit ?: return
        binding.layoutContent.isVisible = true
        binding.textDate.text = fullDateText(visit.date)
        binding.textReason.text = visit.reason
        renderOptionalText(visit)
        renderSummary(state)
        followUpAdapter.submitList(state.followUps)
        binding.textNoFollowUps.isVisible = state.followUps.isEmpty()
        questionAdapter.submitList(state.questions)
        binding.cardQuestions.isVisible = state.questions.isNotEmpty()
    }

    /** The summary card's buttons, and each draft field reporting the patient's corrections. */
    private fun listenToSummaryCard() {
        binding.buttonSummarize.setOnClickListener { startSummarizing() }
        binding.buttonEditSummary.setOnClickListener { viewModel.editSummary() }
        binding.buttonSaveSummary.setOnClickListener { viewModel.saveSummary() }
        binding.buttonDiscardSummary.setOnClickListener { viewModel.discardDraft() }
        draftFields().forEach { (field, input) ->
            input.doAfterTextChanged { viewModel.onDraftChanged(field, it.toString()) }
        }
    }

    /** Explains what is lost, with a way to Settings when Android will no longer ask. */
    private fun onLocalNetworkRefused() {
        val snackbar = Snackbar.make(binding.root, R.string.ai_permission_denied, Snackbar.LENGTH_LONG)
        if (!shouldShowRequestPermissionRationale(LOCAL_NETWORK_PERMISSION)) {
            snackbar.setAction(R.string.action_open_settings) { openAppSettings() }
        }
        snackbar.show()
    }

    private fun draftFields(): List<Pair<SummaryField, TextInputEditText>> = listOf(
        SummaryField.OVERVIEW to binding.inputDraftOverview,
        SummaryField.DISCUSSED to binding.inputDraftDiscussed,
        SummaryField.PRESCRIBED to binding.inputDraftPrescribed,
        SummaryField.SUGGESTED to binding.inputDraftSuggested,
        SummaryField.INSTRUCTIONS to binding.inputDraftInstructions,
        SummaryField.FOLLOW_UPS to binding.inputDraftFollowUps,
    )

    /**
     * The summary card: the saved summary, the draft being checked, progress, or the button
     * that starts the AI. A visit with nothing to summarise says so, and why, instead.
     */
    private fun renderSummary(state: VisitDetailUiState) {
        val summary = state.summary
        val draft = state.summaryDraft
        val step = state.aiStep
        val working = step == AiSummaryStep.Working
        binding.cardAiSummary.isVisible = state.visit != null

        binding.textAiSummary.isVisible = summary != null && draft == null
        if (summary != null) binding.textAiSummary.text = summaryText(summary)
        binding.textAiNote.setText(
            when {
                draft != null -> R.string.visit_detail_ai_check
                summary != null -> R.string.visit_detail_ai_saved_note
                !state.canSummarize -> R.string.visit_detail_ai_nothing
                state.summarizesNotes -> R.string.visit_detail_ai_intro_notes
                else -> R.string.visit_detail_ai_intro
            },
        )

        binding.progressAi.isVisible = working
        val status = when (step) {
            AiSummaryStep.Idle -> null
            AiSummaryStep.Working -> getString(R.string.visit_detail_ai_working)
            is AiSummaryStep.Failed -> aiProblemText(step.problem, state.aiModel)
        }
        binding.textAiStatus.isVisible = status != null
        binding.textAiStatus.text = status

        binding.groupAiDraft.isVisible = draft != null
        draft?.let(::fillDraft)

        binding.groupAiActions.isVisible = draft == null
        binding.buttonEditSummary.isVisible = summary != null && !working
        binding.buttonSummarize.isVisible = state.canSummarize
        binding.buttonSummarize.isEnabled = !working
        binding.buttonSummarize.setText(
            when {
                step is AiSummaryStep.Failed -> R.string.visit_detail_ai_try_again
                summary != null -> R.string.visit_detail_ai_summarize_again
                else -> R.string.visit_detail_ai_summarize
            },
        )
    }

    private fun fillDraft(draft: SummaryDraft) {
        binding.inputDraftOverview.setTextIfDifferent(draft.overview)
        binding.inputDraftDiscussed.setTextIfDifferent(draft.discussed)
        binding.inputDraftPrescribed.setTextIfDifferent(draft.prescribed)
        binding.inputDraftSuggested.setTextIfDifferent(draft.suggested)
        binding.inputDraftInstructions.setTextIfDifferent(draft.instructions)
        binding.inputDraftFollowUps.setTextIfDifferent(draft.followUps)
    }

    /** The overview, then each part that has something in it, as a bold heading over bullet points. */
    private fun summaryText(summary: VisitSummary): CharSequence = buildSpannedString {
        append(summary.overview)
        listOf(
            R.string.ai_section_discussed to summary.discussed,
            R.string.ai_section_prescribed to summary.prescribed,
            R.string.ai_section_suggested to summary.suggested,
            R.string.ai_section_instructions to summary.instructions,
            R.string.ai_section_follow_ups to summary.followUps,
        ).filter { (_, items) -> items.isNotEmpty() }.forEach { (headingRes, items) ->
            if (isNotEmpty()) append("\n\n")
            bold { append(getString(headingRes)) }
            items.forEach { append("\n").append(getString(R.string.ai_bullet, it)) }
        }
    }

    /** What went wrong with the AI, with what to do about it. */
    private fun aiProblemText(problem: AiProblem, model: String): String = when (problem) {
        AiProblem.NOT_RUNNING -> getString(R.string.ai_problem_not_running)
        AiProblem.MODEL_MISSING -> getString(R.string.ai_problem_model_missing, model)
        AiProblem.TIMEOUT -> getString(R.string.ai_problem_timeout)
        AiProblem.BAD_ANSWER -> getString(R.string.ai_problem_bad_answer)
        AiProblem.OTHER -> getString(R.string.ai_problem_other)
    }

    /** Shows the doctor's name, the notes and the transcript, hiding each one the visit does not have. */
    private fun renderOptionalText(visit: Visit) {
        val doctorName = visit.doctorName
        binding.textDoctor.isVisible = doctorName != null
        if (doctorName != null) {
            binding.textDoctor.text = getString(R.string.visit_detail_doctor, doctorName)
        }
        binding.cardNotes.isVisible = !visit.notes.isNullOrBlank()
        binding.textNotes.text = visit.notes
        binding.cardTranscript.isVisible = !visit.transcript.isNullOrBlank()
        binding.textTranscript.text = visit.transcript
    }

    /** Asks before deleting, in a dialog that stays open through rotation and the app being closed. */
    private fun confirmDelete(visit: Visit) {
        ConfirmDialogFragment.newInstance(
            requestKey = DELETE_REQUEST_KEY,
            titleRes = R.string.visit_delete_dialog_title,
            messageRes = R.string.visit_delete_dialog_message,
            confirmRes = R.string.action_delete,
            payload = visit.id,
        ).showOnce(supportFragmentManager)
    }

    /**
     * On Delete, closes and hands the visit's ID back to the list, which does the delete.
     * Registered in onCreate, so a screen re-created while the dialog is open still hears it.
     */
    private fun listenForDeleteConfirmation() {
        supportFragmentManager.setFragmentResultListener(DELETE_REQUEST_KEY, this) { _, result ->
            val visitId = ConfirmDialogFragment.payloadFrom(result) ?: return@setFragmentResultListener
            setResult(RESULT_OK, Intent().putExtra(EXTRA_DELETED_VISIT_ID, visitId))
            finish()
        }
    }

    /**
     * Opens this screen for a visit's ID and reads what it hands back: the visit's ID when the
     * user chose to delete it, or null when they just went back.
     *
     * @param summarize Start the AI summary as soon as the screen opens (the AI tab's button).
     */
    class OpenVisit(private val summarize: Boolean = false) : ActivityResultContract<Long, Long?>() {

        override fun createIntent(context: Context, input: Long): Intent =
            Intent(context, VisitDetailActivity::class.java)
                .putExtra(VisitDetailViewModel.KEY_VISIT_ID, input)
                .putExtra(EXTRA_SUMMARIZE, summarize)

        override fun parseResult(resultCode: Int, intent: Intent?): Long? {
            if (resultCode != Activity.RESULT_OK || intent?.hasExtra(EXTRA_DELETED_VISIT_ID) != true) return null
            return intent.getLongExtra(EXTRA_DELETED_VISIT_ID, NO_VISIT_ID)
        }
    }

    private companion object {
        /** Result extra holding the ID of the visit the user chose to delete. */
        const val EXTRA_DELETED_VISIT_ID = "deleted_visit_id"

        /** Intent extra: start the AI summary as soon as the screen opens. */
        const val EXTRA_SUMMARIZE = "summarize"

        /** Default for the extra above; never used, since the extra is checked first. */
        const val NO_VISIT_ID = 0L

        /** Names the delete confirmation: its tag and the key its answer comes back under. */
        const val DELETE_REQUEST_KEY = "delete_visit"
    }
}
