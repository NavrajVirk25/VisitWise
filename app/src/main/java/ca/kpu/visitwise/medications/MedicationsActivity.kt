package ca.kpu.visitwise.medications

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.ConfirmDialogFragment
import ca.kpu.visitwise.core.MainTab
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpBottomNavigation
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.repository.DoseChange
import ca.kpu.visitwise.databinding.ActivityMedicationsBinding
import ca.kpu.visitwise.healthinfo.HealthInfoActivity
import kotlinx.coroutines.launch

/**
 * Lists the medications the user still takes, each with its dose, today's doses, weekly
 * adherence and refill date, and lets them log a dose and add, stop or delete a medication.
 */
class MedicationsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMedicationsBinding

    private val viewModel: MedicationsViewModel by viewModels { MedicationsViewModel.Factory }

    private lateinit var adapter: MedicationAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityMedicationsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        // A main tab, so no up arrow: the bottom bar moves between tabs.
        setUpToolbar(binding.appBar.toolbar, R.string.medications_title, showUpArrow = false)
        setUpBottomNavigation(binding.bottomNav.root, MainTab.MEDICATIONS, binding.layoutListArea)
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        ViewCompat.setAccessibilityHeading(binding.textEmptyTitle, true)
        setUpList()
        listenForConfirmations()
        binding.fabAddMedication.setOnClickListener {
            startActivity(Intent(this, AddMedicationActivity::class.java))
        }
        observeState()
    }

    /**
     * Sets up the RecyclerView. The column count comes from resources: one on phones, more on
     * wide screens such as tablets and landscape, so cards never stretch too wide.
     */
    private fun setUpList() {
        adapter = MedicationAdapter(
            formatter = MedicationFormatter(this),
            onAboutClick = { medication ->
                startActivity(HealthInfoActivity.medicineIntent(this, medication.id, medication.name))
            },
            onStopClick = ::confirmStopTaking,
            onDeleteClick = ::confirmDelete,
            onDoseClick = viewModel::onDoseClick,
        )
        binding.scrollContent.layoutManager =
            GridLayoutManager(this, resources.getInteger(R.integer.medication_list_columns))
        binding.scrollContent.adapter = adapter
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: MedicationsUiState) {
        adapter.submitList(state.items)
        binding.scrollContent.isVisible = state.items.isNotEmpty()
        binding.layoutEmpty.isVisible = state.isEmpty
        state.lastChange?.let(::confirmDoseChange)
    }

    /** Confirms a dose change with Undo, above the floating button so it never covers it. */
    private fun confirmDoseChange(change: DoseChange) {
        showDoseChangeSnackbar(binding.root, change, anchor = binding.fabAddMedication, onUndo = viewModel::undo)
        viewModel.changeShown()
    }

    /**
     * Acts on the Stop and Delete confirmations. Registered in onCreate, so a screen re-created
     * while a dialog is open still hears the answer. Each dialog hands back the medication's ID,
     * not the medication, which the ViewModel reads again.
     */
    private fun listenForConfirmations() {
        supportFragmentManager.setFragmentResultListener(STOP_REQUEST_KEY, this) { _, result ->
            ConfirmDialogFragment.payloadFrom(result)?.let(viewModel::stopTaking)
        }
        supportFragmentManager.setFragmentResultListener(DELETE_REQUEST_KEY, this) { _, result ->
            ConfirmDialogFragment.payloadFrom(result)?.let(viewModel::delete)
        }
    }

    private fun confirmStopTaking(medication: Medication) {
        ConfirmDialogFragment.newInstance(
            requestKey = STOP_REQUEST_KEY,
            titleRes = R.string.medication_stop_dialog_title,
            messageRes = R.string.medication_stop_dialog_message,
            confirmRes = R.string.medication_action_stop,
            titleArgument = medication.name,
            payload = medication.id,
        ).showOnce(supportFragmentManager)
    }

    private fun confirmDelete(medication: Medication) {
        ConfirmDialogFragment.newInstance(
            requestKey = DELETE_REQUEST_KEY,
            titleRes = R.string.medication_delete_dialog_title,
            messageRes = R.string.medication_delete_dialog_message,
            confirmRes = R.string.medication_action_delete,
            titleArgument = medication.name,
            payload = medication.id,
        ).showOnce(supportFragmentManager)
    }

    private companion object {
        /** Name the two confirmations: each one's tag and the key its answer comes back under. */
        const val STOP_REQUEST_KEY = "stop_medication"
        const val DELETE_REQUEST_KEY = "delete_medication"
    }
}
