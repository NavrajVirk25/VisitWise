package ca.kpu.visitwise.settings

import android.os.Bundle
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.BuildConfig
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.ConfirmDialogFragment
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivitySettingsBinding
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Settings, opened from the gear icon on the Profile tab: how the app treats the patient's data,
 * the app lock switch, the features still to come (dose reminders), and, in debug builds only, a
 * Developer section that loads the demo data.
 *
 * The patient's own details and Remove data are on the Profile tab itself. Its up arrow returns
 * to Profile.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    private val viewModel: SettingsViewModel by viewModels { SettingsViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.settings_title, showUpArrow = true)
        markHeadings()
        binding.switchAppLock.setOnCheckedChangeListener { _, isChecked -> viewModel.setAppLockEnabled(isChecked) }
        // A release build never shows the demo button, so a patient cannot replace their data by accident.
        binding.cardDeveloper.isVisible = BuildConfig.DEBUG
        binding.buttonLoadDemoData.setOnClickListener { confirmLoadDemoData() }
        // Heard here in onCreate, so a screen re-created while the dialog is open still hears it.
        supportFragmentManager.setFragmentResultListener(LOAD_DEMO_REQUEST_KEY, this) { _, _ ->
            viewModel.loadDemoData()
        }
        observeState()
    }

    override fun onStart() {
        super.onStart()
        // The patient may be back from the phone's Settings, having set or removed a screen lock.
        viewModel.refreshScreenLock()
    }

    /** Marks the section titles as headings so TalkBack users can jump between them. */
    private fun markHeadings() {
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        listOf(binding.textPrivacyTitle, binding.textAppLockTitle, binding.textComingTitle, binding.textDeveloperTitle)
            .forEach { ViewCompat.setAccessibilityHeading(it, true) }
    }

    /** Asks first, because loading the demo replaces everything the patient entered. */
    private fun confirmLoadDemoData() {
        ConfirmDialogFragment.newInstance(
            requestKey = LOAD_DEMO_REQUEST_KEY,
            titleRes = R.string.settings_demo_dialog_title,
            messageRes = R.string.settings_demo_dialog_message,
            confirmRes = R.string.settings_demo_dialog_confirm,
        ).showOnce(supportFragmentManager)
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
        // Setting the switch also calls its listener; the ViewModel ignores a value it already has.
        binding.switchAppLock.isChecked = state.isAppLockSwitchOn
        binding.switchAppLock.isEnabled = state.canUseAppLock
        binding.textAppLockUnavailable.isVisible = !state.canUseAppLock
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
        SettingsMessage.APP_LOCK_SAVE_FAILED -> R.string.settings_app_lock_save_failed
    }

    private companion object {
        /** Names the load-demo confirmation: its tag and the key its answer comes back under. */
        const val LOAD_DEMO_REQUEST_KEY = "load_demo_data"
    }
}
