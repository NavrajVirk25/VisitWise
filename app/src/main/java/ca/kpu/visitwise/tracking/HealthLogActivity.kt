package ca.kpu.visitwise.tracking

import android.os.Bundle
import androidx.activity.viewModels
import androidx.annotation.IdRes
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.databinding.ActivityHealthLogBinding
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * The health log: filter chips for each type of entry, a summary of the selected type (latest
 * value, 7-day average and how many readings were outside the usual range), a chart of its last
 * 30 days (not for symptoms), and its entries, newest first. Entries can be added with the
 * floating button and deleted with Undo.
 */
class HealthLogActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHealthLogBinding

    private val viewModel: HealthLogViewModel by viewModels { HealthLogViewModel.Factory }

    private lateinit var summaryAdapter: HealthSummaryAdapter

    private lateinit var entryAdapter: HealthEntryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityHealthLogBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.health_log_title, showUpArrow = true)
        setUpTypeChips()
        setUpList()
        binding.fabAddEntry.setOnClickListener {
            startActivity(AddHealthEntryActivity.newIntent(this, viewModel.uiState.value.selectedType))
        }
        observeState()
    }

    /**
     * Checks the chip of the type the ViewModel holds, then reports each new pick to it.
     * The chip is only checked here, not on every state change, so the screen never fights the
     * user's tap while the new type's entries load.
     */
    private fun setUpTypeChips() {
        binding.chipGroupTypes.check(chipIdFor(viewModel.uiState.value.selectedType))
        binding.chipGroupTypes.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            HealthEntryType.entries.find { chipIdFor(it) == checkedId }?.let(viewModel::selectType)
        }
    }

    /**
     * Joins the summary and the entries in one RecyclerView with a ConcatAdapter, so the
     * summary scrolls away with the list instead of taking space on short screens.
     */
    private fun setUpList() {
        val formatter = HealthFormatter(this)
        summaryAdapter = HealthSummaryAdapter(formatter)
        entryAdapter = HealthEntryAdapter(formatter, onDeleteClick = viewModel::delete)
        binding.scrollContent.adapter = ConcatAdapter(summaryAdapter, entryAdapter)
        ItemTouchHelper(SwipeToDelete()).attachToRecyclerView(binding.scrollContent)
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: HealthLogUiState) {
        val summary = state.summary
        val header = if (state.isLoading || summary == null) {
            null
        } else {
            HealthLogHeader(state.selectedType, summary, state.bmi, state.chart)
        }
        summaryAdapter.submitList(listOfNotNull(header))
        entryAdapter.submitList(state.items)
        binding.fabAddEntry.setText(textFor(state.selectedType).addButton)
        state.deletedEntry?.let(::confirmDeleted)
    }

    /** Confirms a deletion with Undo, above the floating button so it never covers it. */
    private fun confirmDeleted(entry: HealthEntry) {
        Snackbar.make(binding.root, R.string.health_entry_deleted, Snackbar.LENGTH_LONG)
            .setAction(R.string.action_undo) { viewModel.undoDelete(entry) }
            .setAnchorView(binding.fabAddEntry)
            .show()
        viewModel.deletionShown()
    }

    @IdRes
    private fun chipIdFor(type: HealthEntryType): Int = when (type) {
        HealthEntryType.BLOOD_PRESSURE -> R.id.chip_blood_pressure
        HealthEntryType.HEART_RATE -> R.id.chip_heart_rate
        HealthEntryType.WEIGHT -> R.id.chip_weight
        HealthEntryType.BLOOD_GLUCOSE -> R.id.chip_blood_glucose
        HealthEntryType.TEMPERATURE -> R.id.chip_temperature
        HealthEntryType.SYMPTOM -> R.id.chip_symptom
    }

    /**
     * Deletes an entry when its row is swiped left or right. The summary item cannot be swiped.
     * Screen-reader users delete through the row's menu instead, since a swipe is hard to find.
     */
    private inner class SwipeToDelete :
        ItemTouchHelper.SimpleCallback(NO_DRAG, ItemTouchHelper.START or ItemTouchHelper.END) {

        override fun getSwipeDirs(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int =
            if (viewHolder is HealthEntryAdapter.EntryViewHolder) super.getSwipeDirs(recyclerView, viewHolder) else 0

        override fun onMove(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder,
        ): Boolean = false

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
            // The position inside the entry adapter, not the whole list with the summary item.
            val position = viewHolder.bindingAdapterPosition
            if (position == RecyclerView.NO_POSITION) return
            viewModel.delete(entryAdapter.currentList[position].entry)
        }
    }

    private companion object {
        /** Rows cannot be dragged to reorder; they are always sorted by time. */
        const val NO_DRAG = 0
    }
}
