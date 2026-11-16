package ca.kpu.visitwise.visits

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.MainTab
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpBottomNavigation
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.data.local.VisitWithItems
import ca.kpu.visitwise.databinding.ActivityVisitSummaryBinding
import ca.kpu.visitwise.healthinfo.HealthInfoActivity
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Lists the completed visits, newest first, each with its date, reason and follow-up progress.
 * Tapping a visit opens [VisitDetailActivity]. A visit deleted there is removed here, so this
 * screen can offer Undo. The search icon in the top bar opens Look up a word, for a medical word
 * heard at a visit.
 */
class VisitSummaryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVisitSummaryBinding

    private val viewModel: VisitSummaryViewModel by viewModels { VisitSummaryViewModel.Factory }

    private lateinit var adapter: VisitAdapter

    /**
     * Opens a visit's details. When the user deletes the visit there, the details screen closes
     * and hands back its ID, and the delete is done here so the Snackbar's Undo can follow it.
     */
    private val openVisitDetail = registerForActivityResult(VisitDetailActivity.OpenVisit()) { deletedVisitId ->
        deletedVisitId?.let(viewModel::delete)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityVisitSummaryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        // A main tab, so no up arrow: the bottom bar moves between tabs.
        setUpToolbar(binding.appBar.toolbar, R.string.visit_summary_title, showUpArrow = false)
        setUpBottomNavigation(binding.bottomNav.root, MainTab.VISITS, binding.layoutListArea)
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        ViewCompat.setAccessibilityHeading(binding.textEmptyTitle, true)
        adapter = VisitAdapter(onVisitClick = { visit -> openVisitDetail.launch(visit.id) })
        binding.scrollContent.adapter = adapter
        binding.buttonRecordVisit.setOnClickListener {
            startActivity(Intent(this, RecordVisitActivity::class.java))
        }
        observeState()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_visit_summary, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.action_look_up_word -> {
                startActivity(HealthInfoActivity.wordIntent(this))
                true
            }
            else -> super.onOptionsItemSelected(item)
        }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: VisitSummaryUiState) {
        adapter.submitList(state.items)
        binding.scrollContent.isVisible = state.items.isNotEmpty()
        binding.layoutEmpty.isVisible = state.isEmpty
        state.deletedVisit?.let(::confirmDeleted)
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
