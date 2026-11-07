package ca.kpu.visitwise.ai

import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.BuildConfig
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.LOCAL_NETWORK_PERMISSION
import ca.kpu.visitwise.core.MainTab
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.mediumDateText
import ca.kpu.visitwise.core.needsLocalNetworkPermission
import ca.kpu.visitwise.core.openAppSettings
import ca.kpu.visitwise.core.setUpBottomNavigation
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.data.local.VisitWithItems
import ca.kpu.visitwise.data.repository.AiProblem
import ca.kpu.visitwise.data.repository.AiServerStatus
import ca.kpu.visitwise.databinding.ActivityAiBinding
import ca.kpu.visitwise.databinding.ItemAiVisitBinding
import ca.kpu.visitwise.healthinfo.HealthInfoActivity
import ca.kpu.visitwise.visits.RecordVisitActivity
import ca.kpu.visitwise.visits.VisitDetailActivity
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * The AI tab: whether the local AI (Ollama on the user's computer) is ready, and every recorded
 * visit with where it stands: summarised (with a preview of the summary), ready to summarise
 * (with a Summarize button), or with nothing to summarise and why. Tapping a visit opens its
 * details, where the summary is written and checked. Look up a word, which explains medical
 * words with MedlinePlus, is here too.
 *
 * On Android 17 the phone may only reach the computer with the local network permission, so
 * the status card asks for it first and checks the AI once it is allowed.
 */
class AiActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAiBinding

    private val viewModel: AiViewModel by viewModels { AiViewModel.Factory }

    /** The visits the rows show, so they are only rebuilt when the list changes. */
    private var shownVisits: List<AiVisitItem>? = null

    /**
     * Opens a visit's details. A visit deleted there is deleted here, so the Snackbar's Undo can
     * follow it, the same as on the Visits tab.
     */
    private val openVisit = registerForActivityResult(VisitDetailActivity.OpenVisit()) { deletedVisitId ->
        deletedVisitId?.let(viewModel::delete)
    }

    /** Like [openVisit], but the details screen starts the AI summary as soon as it opens. */
    private val openVisitAndSummarize =
        registerForActivityResult(VisitDetailActivity.OpenVisit(summarize = true)) { deletedVisitId ->
            deletedVisitId?.let(viewModel::delete)
        }

    /** Asks for the local network permission; once allowed, checks the AI straight away. */
    private val localNetworkPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.checkServer() else onLocalNetworkRefused()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityAiBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        // A main tab, so no up arrow: the bottom bar moves between tabs.
        setUpToolbar(binding.appBar.toolbar, R.string.ai_title, showUpArrow = false)
        setUpBottomNavigation(binding.bottomNav.root, MainTab.AI, binding.scrollContent)
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        listOf(binding.textServerTitle, binding.textVisitsTitle)
            .forEach { ViewCompat.setAccessibilityHeading(it, true) }
        binding.buttonCheckAgain.setOnClickListener {
            if (needsPermission()) localNetworkPermission.launch(LOCAL_NETWORK_PERMISSION) else viewModel.checkServer()
        }
        binding.buttonRecordVisit.setOnClickListener {
            startActivity(Intent(this, RecordVisitActivity::class.java))
        }
        binding.buttonLookUpWord.setOnClickListener { startActivity(HealthInfoActivity.wordIntent(this)) }
        observeState()
    }

    /**
     * Checks the AI when the screen appears, if the phone may reach the computer. Also covers the
     * user coming back from Settings after turning the permission on there.
     */
    override fun onStart() {
        super.onStart()
        if (!needsPermission()) viewModel.checkServerIfNotChecked()
    }

    private fun needsPermission(): Boolean = needsLocalNetworkPermission(BuildConfig.OLLAMA_BASE_URL)

    /**
     * Explains what is lost. When Android will no longer ask (refused twice), only the app's
     * settings page can turn it on, so a Settings button is offered.
     */
    private fun onLocalNetworkRefused() {
        val snackbar = Snackbar.make(binding.root, R.string.ai_permission_denied, Snackbar.LENGTH_LONG)
            .setAnchorView(binding.bottomNav.root)
        if (!shouldShowRequestPermissionRationale(LOCAL_NETWORK_PERMISSION)) {
            snackbar.setAction(R.string.action_open_settings) { openAppSettings() }
        }
        snackbar.show()
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: AiUiState) {
        renderServer(state)
        renderVisits(state.visits)
        binding.textNoVisits.isVisible = !state.isLoading && state.visits.isEmpty()
        binding.textCounts.isVisible = state.visits.isNotEmpty()
        binding.textCounts.text = getString(
            R.string.ai_visit_counts,
            state.summarizedCount,
            state.readyCount,
            state.emptyCount,
        )
        state.deletedVisit?.let(::confirmDeleted)
    }

    /**
     * "Ready", what is missing, or "Checking…", with Check again when something is wrong. Before
     * any of that, the permission to reach the computer, with Allow access.
     */
    private fun renderServer(state: AiUiState) {
        if (needsPermission()) {
            binding.progressServer.isVisible = false
            binding.textServerStatus.setText(R.string.ai_permission_needed)
            binding.buttonCheckAgain.isVisible = true
            binding.buttonCheckAgain.setText(R.string.ai_allow_access)
            return
        }
        binding.buttonCheckAgain.setText(R.string.ai_check_again)
        val server = state.server
        binding.progressServer.isVisible = server == null
        binding.textServerStatus.text = when (server) {
            null -> getString(R.string.ai_server_checking)
            AiServerStatus.Ready -> getString(R.string.ai_server_ready, state.model)
            AiServerStatus.ModelMissing -> getString(R.string.ai_problem_model_missing, state.model)
            is AiServerStatus.NotReachable -> if (server.problem in UNREACHABLE) {
                getString(R.string.ai_server_not_reachable, BuildConfig.OLLAMA_BASE_URL)
            } else {
                getString(R.string.ai_problem_other)
            }
        }
        binding.buttonCheckAgain.isVisible = server != null && server != AiServerStatus.Ready
    }

    /**
     * One card per recorded visit: where it stands with its summary, a preview of a saved
     * summary or why there is nothing to summarise, and Summarize when it can be summarised.
     */
    private fun renderVisits(visits: List<AiVisitItem>) {
        if (visits == shownVisits) return
        shownVisits = visits
        binding.listVisits.removeAllViews()
        visits.forEach { visit ->
            val row = ItemAiVisitBinding.inflate(layoutInflater, binding.listVisits, false)
            row.textDate.text = mediumDateText(visit.date)
            row.textReason.text = visit.reason
            row.textStatus.showSummaryStatus(visit.status)
            val detail = when (visit.status) {
                SummaryStatus.SUMMARIZED -> visit.overview
                SummaryStatus.NOTHING_TO_SUMMARIZE -> getString(R.string.ai_visit_nothing_detail)
                else -> null
            }
            row.textDetail.isVisible = detail != null
            row.textDetail.text = detail
            val canSummarize = visit.status == SummaryStatus.READY_FROM_TRANSCRIPT ||
                visit.status == SummaryStatus.READY_FROM_NOTES
            row.buttonSummarize.isVisible = canSummarize
            row.buttonSummarize.contentDescription =
                getString(R.string.ai_summarize_visit_description, visit.reason)
            row.buttonSummarize.setOnClickListener { openVisitAndSummarize.launch(visit.visitId) }
            row.root.setOnClickListener { openVisit.launch(visit.visitId) }
            binding.listVisits.addView(row.root)
        }
    }

    private companion object {
        /** Problems that mean the computer did not answer at all, as opposed to answering wrongly. */
        val UNREACHABLE = setOf(AiProblem.NOT_RUNNING, AiProblem.TIMEOUT)
    }

    /** Confirms a deletion with an Undo button that puts the visit back with its items. */
    private fun confirmDeleted(saved: VisitWithItems) {
        Snackbar.make(binding.root, R.string.visit_deleted, Snackbar.LENGTH_LONG)
            .setAction(R.string.action_undo) { viewModel.undoDelete(saved) }
            // Anchored so it appears above the bottom bar instead of behind it.
            .setAnchorView(binding.bottomNav.root)
            .show()
        viewModel.deletionShown()
    }
}
