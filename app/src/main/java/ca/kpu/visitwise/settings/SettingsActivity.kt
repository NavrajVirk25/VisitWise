package ca.kpu.visitwise.settings

import android.os.Bundle
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.BuildConfig
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivitySettingsBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Settings, opened from the gear icon on the Profile tab: how the app treats the patient's data,
 * the features still to come (app lock and dose reminders), and, in debug builds only, a
 * Developer section that loads the demo data.
 *
 * The patient's own details and Remove data are on the Profile tab itself. Its up arrow returns
 * to Profile.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    private val viewModel: SettingsViewModel by viewModels { SettingsViewModel.Factory }

    /** The open confirmation dialog, kept so it can be closed with the screen. */
    private var confirmDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.settings_title, showUpArrow = true)
        markHeadings()
        // A release build never shows the demo button, so a patient cannot replace their data by accident.
        binding.cardDeveloper.isVisible = BuildConfig.DEBUG
        binding.buttonLoadDemoData.setOnClickListener { confirmLoadDemoData() }
        observeState()
    }

    override fun onDestroy() {
        // Closed here because a dialog cannot outlive the Activity it was opened from.
        confirmDialog?.dismiss()
        super.onDestroy()
    }

    /** Marks the section titles as headings so TalkBack users can jump between them. */
    private fun markHeadings() {
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        listOf(binding.textPrivacyTitle, binding.textComingTitle, binding.textDeveloperTitle)
            .forEach { ViewCompat.setAccessibilityHeading(it, true) }
    }

    /** Asks first, because loading the demo replaces everything the patient entered. */
    private fun confirmLoadDemoData() {
        confirmDialog?.dismiss()
        confirmDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_demo_dialog_title)
            .setMessage(R.string.settings_demo_dialog_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.settings_demo_dialog_confirm) { _, _ -> viewModel.loadDemoData() }
            .show()
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: SettingsUiState) {
        binding.buttonLoadDemoData.isEnabled = !state.isBusy
        state.message?.let(::showMessage)
    }

    /** Shows [message], then tells the ViewModel it was shown. */
    private fun showMessage(message: SettingsMessage) {
        Snackbar.make(binding.root, textFor(message), Snackbar.LENGTH_LONG)
            .show()
        viewModel.messageShown()
    }

    @StringRes
    private fun textFor(message: SettingsMessage): Int = when (message) {
        SettingsMessage.DEMO_LOADED -> R.string.settings_demo_loaded
        SettingsMessage.DEMO_LOAD_FAILED -> R.string.settings_demo_load_failed
    }
}
