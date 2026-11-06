package ca.kpu.visitwise.visits

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.fullDateText
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.databinding.ActivityVisitDetailBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * One completed visit: date, reason, doctor, notes, its follow-ups as a checklist (a tick is
 * saved straight away) and the questions that were planned for it. A hidden section is kept
 * for the AI summary that a later feature adds.
 *
 * The overflow menu deletes the visit after a confirmation. The delete itself is done by
 * [VisitSummaryActivity], which this screen returns to, so that screen can offer Undo.
 */
class VisitDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVisitDetailBinding

    private val viewModel: VisitDetailViewModel by viewModels { VisitDetailViewModel.Factory }

    private lateinit var followUpAdapter: VisitItemAdapter

    private lateinit var questionAdapter: VisitItemAdapter

    /** The confirmation dialog on screen, if any, so it can be closed with the Activity. */
    private var confirmDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityVisitDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.visit_detail_title, showUpArrow = true)
        markHeadings()
        followUpAdapter = VisitItemAdapter(onCheckedChange = viewModel::setDone)
        questionAdapter = VisitItemAdapter(onCheckedChange = viewModel::setDone)
        binding.listFollowUps.adapter = followUpAdapter
        binding.listQuestions.adapter = questionAdapter
        observeState()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_visit_detail, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.action_delete_visit -> {
                viewModel.uiState.value.visit?.let(::confirmDelete)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }

    override fun onDestroy() {
        // Without this, a dialog left open during rotation would be "leaked": its window would
        // outlive the Activity it belongs to.
        confirmDialog?.dismiss()
        super.onDestroy()
    }

    /** Marks the section titles as headings so TalkBack users can jump between them. */
    private fun markHeadings() {
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        listOf(
            binding.textDate,
            binding.textAiSummaryTitle,
            binding.textNotesTitle,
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
        followUpAdapter.submitList(state.followUps)
        binding.textNoFollowUps.isVisible = state.followUps.isEmpty()
        questionAdapter.submitList(state.questions)
        binding.cardQuestions.isVisible = state.questions.isNotEmpty()
    }

    /** Shows the doctor's name and the notes, hiding each one the visit does not have. */
    private fun renderOptionalText(visit: Visit) {
        val doctorName = visit.doctorName
        binding.textDoctor.isVisible = doctorName != null
        if (doctorName != null) {
            binding.textDoctor.text = getString(R.string.visit_detail_doctor, doctorName)
        }
        binding.cardNotes.isVisible = !visit.notes.isNullOrBlank()
        binding.textNotes.text = visit.notes
    }

    /** Asks before deleting; on Delete, closes and hands the visit's ID back to the list. */
    private fun confirmDelete(visit: Visit) {
        confirmDialog?.dismiss()
        confirmDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.visit_delete_dialog_title)
            .setMessage(R.string.visit_delete_dialog_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                setResult(RESULT_OK, Intent().putExtra(EXTRA_DELETED_VISIT_ID, visit.id))
                finish()
            }
            .show()
    }

    /**
     * Opens this screen for a visit's ID and reads what it hands back: the visit's ID when the
     * user chose to delete it, or null when they just went back.
     */
    class OpenVisit : ActivityResultContract<Long, Long?>() {

        override fun createIntent(context: Context, input: Long): Intent =
            Intent(context, VisitDetailActivity::class.java).putExtra(VisitDetailViewModel.KEY_VISIT_ID, input)

        override fun parseResult(resultCode: Int, intent: Intent?): Long? {
            if (resultCode != Activity.RESULT_OK || intent?.hasExtra(EXTRA_DELETED_VISIT_ID) != true) return null
            return intent.getLongExtra(EXTRA_DELETED_VISIT_ID, NO_VISIT_ID)
        }
    }

    private companion object {
        /** Result extra holding the ID of the visit the user chose to delete. */
        const val EXTRA_DELETED_VISIT_ID = "deleted_visit_id"

        /** Default for the extra above; never used, since the extra is checked first. */
        const val NO_VISIT_ID = 0L
    }
}
