package ca.kpu.visitwise.ai

import android.content.res.ColorStateList
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.AttrRes
import androidx.annotation.StringRes
import androidx.appcompat.R as AppCompatR
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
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
import ca.kpu.visitwise.data.repository.AiServerStatus
import ca.kpu.visitwise.databinding.ActivityAiBinding
import ca.kpu.visitwise.databinding.ItemAiVisitBinding
import ca.kpu.visitwise.visits.VisitDetailActivity
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * The AI tab: whether the local AI (Ollama on the user's computer) is ready, shown as a dot and
 * a word, and the recorded visits still waiting for a summary, each with a Summarize button.
 * Tapping a visit opens its details; Summarize opens them and starts the summary there, so the
 * summary is written and checked in one place.
 *
 * On Android 17 the phone may only reach the computer with the local network permission, so
 * the status asks for it first and checks the AI once it is allowed.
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
        ViewCompat.setAccessibilityHeading(binding.textVisitsTitle, true)
        binding.buttonServerAction.setOnClickListener {
            if (needsPermission()) localNetworkPermission.launch(LOCAL_NETWORK_PERMISSION) else viewModel.checkServer()
        }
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
        renderServer(statusOf(state.server))
        renderVisits(state.toSummarize)
        binding.textVisitsTitle.isVisible = state.toSummarize.isNotEmpty()
        binding.textEmpty.isVisible = !state.isLoading && state.toSummarize.isEmpty()
        binding.textEmpty.setText(if (state.hasVisits) R.string.ai_all_summarized else R.string.ai_no_visits)
        state.deletedVisit?.let(::confirmDeleted)
    }

    /** The dot's colour, the word, and the hint and button that go with the AI's status. */
    private fun statusOf(server: AiServerCheck): ServerStatusLook = when {
        needsPermission() -> ServerStatusLook(
            word = R.string.ai_status_needs_permission,
            dotColor = MaterialR.attr.colorOutline,
            hint = R.string.ai_permission_needed,
            action = R.string.ai_allow_access,
        )
        server == null -> ServerStatusLook(R.string.ai_status_checking, MaterialR.attr.colorOutline)
        server == AiServerStatus.Ready -> ServerStatusLook(R.string.ai_status_ready, AppCompatR.attr.colorPrimary)
        server == AiServerStatus.ModelMissing -> ServerStatusLook(
            word = R.string.ai_status_not_ready,
            dotColor = AppCompatR.attr.colorError,
            hint = R.string.ai_hint_model_missing,
            action = R.string.ai_try_again,
        )
        else -> ServerStatusLook(
            word = R.string.ai_status_not_running,
            dotColor = AppCompatR.attr.colorError,
            hint = R.string.ai_hint_start_ollama,
            action = R.string.ai_try_again,
        )
    }

    /** Shows [look]: the dot in its colour with the word next to it, then any hint and button. */
    private fun renderServer(look: ServerStatusLook) {
        val dotColor = MaterialColors.getColor(binding.imageServerDot, look.dotColor)
        ImageViewCompat.setImageTintList(binding.imageServerDot, ColorStateList.valueOf(dotColor))
        binding.textServerStatus.setText(look.word)
        binding.textServerHint.isVisible = look.hint != null
        look.hint?.let(binding.textServerHint::setText)
        binding.buttonServerAction.isVisible = look.action != null
        look.action?.let(binding.buttonServerAction::setText)
    }

    /** One card per visit waiting for a summary: its date and reason, and Summarize. */
    private fun renderVisits(visits: List<AiVisitItem>) {
        if (visits == shownVisits) return
        shownVisits = visits
        binding.listVisits.removeAllViews()
        visits.forEach { visit ->
            val row = ItemAiVisitBinding.inflate(layoutInflater, binding.listVisits, false)
            row.textDate.text = mediumDateText(visit.date)
            row.textReason.text = visit.reason
            row.buttonSummarize.contentDescription = getString(R.string.ai_summarize_visit_description, visit.reason)
            row.buttonSummarize.setOnClickListener { openVisitAndSummarize.launch(visit.visitId) }
            row.root.setOnClickListener { openVisit.launch(visit.visitId) }
            binding.listVisits.addView(row.root)
        }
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

    /**
     * How the AI's status looks. The [word] always carries the meaning; the dot's colour only
     * repeats it.
     *
     * @property dotColor A theme colour attribute, such as colorPrimary for Ready.
     * @property hint What to do about it, or null when nothing needs doing.
     * @property action The button's label (Try again or Allow access), or null for no button.
     */
    private data class ServerStatusLook(
        @param:StringRes val word: Int,
        @param:AttrRes val dotColor: Int,
        @param:StringRes val hint: Int? = null,
        @param:StringRes val action: Int? = null,
    )
}
