package ca.kpu.visitwise.settings

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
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
import ca.kpu.visitwise.core.openAppSettings
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivitySettingsBinding
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Settings, opened from the gear icon on the Profile tab: how the app treats the patient's data,
 * the dose reminders and app lock switches, and, in debug builds only, a Developer section that
 * loads the demo data.
 *
 * The patient's own details and Remove data are on the Profile tab itself. Its up arrow returns
 * to Profile.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding

    private val viewModel: SettingsViewModel by viewModels { SettingsViewModel.Factory }

    /** Asks for the notification permission; once allowed, turns reminders on. */
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) viewModel.setRemindersEnabled(true) else onNotificationsRefused()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop()
        setUpToolbar(binding.appBar.toolbar, R.string.settings_title, showUpArrow = true)
        markHeadings()
        // A click, not a checked-change listener, so render() setting the switch from the saved
        // value is not mistaken for the patient flipping it.
        binding.switchReminders.setOnClickListener { onRemindersSwitchClicked() }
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
        listOf(binding.textPrivacyTitle, binding.textRemindersTitle, binding.textAppLockTitle, binding.textDeveloperTitle)
            .forEach { ViewCompat.setAccessibilityHeading(it, true) }
    }

    /**
     * Turning reminders on first asks for the notification permission when Android 13 or newer
     * needs it; the text under the switch has already said why. Turning them off never asks.
     */
    private fun onRemindersSwitchClicked() {
        val turnOn = binding.switchReminders.isChecked
        when {
            !turnOn -> viewModel.setRemindersEnabled(false)
            needsNotificationPermission() -> notificationPermission.launch(NOTIFICATION_PERMISSION)
            else -> viewModel.setRemindersEnabled(true)
        }
    }

    /** Only Android 13 and newer ask; older versions allow notifications unless turned off. */
    private fun needsNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, NOTIFICATION_PERMISSION) != PackageManager.PERMISSION_GRANTED

    /**
     * Puts the switch back to off and explains why. When Android will no longer ask (refused
     * twice), only the app's settings page can allow notifications, so a Settings button is
     * offered.
     */
    private fun onNotificationsRefused() {
        binding.switchReminders.isChecked = viewModel.uiState.value.remindersEnabled
        val snackbar = Snackbar.make(binding.root, R.string.settings_reminders_permission_denied, Snackbar.LENGTH_LONG)
        if (!shouldShowRequestPermissionRationale(NOTIFICATION_PERMISSION)) {
            snackbar.setAction(R.string.action_open_settings) { openAppSettings() }
        }
        snackbar.show()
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
        binding.switchReminders.isChecked = state.remindersEnabled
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
        SettingsMessage.REMINDERS_SAVE_FAILED -> R.string.settings_reminders_save_failed
        SettingsMessage.APP_LOCK_SAVE_FAILED -> R.string.settings_app_lock_save_failed
    }

    private companion object {
        /** Names the load-demo confirmation: its tag and the key its answer comes back under. */
        const val LOAD_DEMO_REQUEST_KEY = "load_demo_data"

        /**
         * Android 13's permission to show notifications. The constant comes from Android 13's
         * SDK, but it is only a text name copied into the app, and it is only ever requested on
         * Android 13 or later ([needsNotificationPermission]).
         */
        @SuppressLint("InlinedApi")
        const val NOTIFICATION_PERMISSION = Manifest.permission.POST_NOTIFICATIONS
    }
}
