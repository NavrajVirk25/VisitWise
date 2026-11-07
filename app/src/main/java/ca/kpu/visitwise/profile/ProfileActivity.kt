package ca.kpu.visitwise.profile

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.inputmethod.EditorInfo
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.BuildConfig
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.MainTab
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setTextIfDifferent
import ca.kpu.visitwise.core.setUpBottomNavigation
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.databinding.ActivityProfileBinding
import ca.kpu.visitwise.databinding.ItemAllergyChipBinding
import ca.kpu.visitwise.settings.SettingsActivity
import ca.kpu.visitwise.visits.tooLongMessage
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * The Profile tab: one scrolling screen with the patient's details, allergies, Remove data and
 * app information. The gear icon in the toolbar opens Settings. VisitWise has no accounts, so
 * Remove data takes the place of logging out: after a confirmation it deletes everything
 * entered on this phone.
 *
 * The typed input lives in [ProfileViewModel], so it survives rotation and the app being closed
 * in the background. The inputs have saveEnabled="false" in the layout so the ViewModel is the
 * only place that input is kept and restored from.
 */
class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding

    private val viewModel: ProfileViewModel by viewModels { ProfileViewModel.Factory }

    /** The open confirmation dialog, kept so it can be closed with the screen. */
    private var confirmDialog: AlertDialog? = null

    /** The allergies the chips show, so they are only rebuilt when the list changes. */
    private var shownAllergies: List<String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop(includeKeyboard = true)
        // A main tab, so no up arrow: the bottom bar moves between tabs.
        setUpToolbar(binding.appBar.toolbar, R.string.profile_title, showUpArrow = false)
        setUpBottomNavigation(binding.bottomNav.root, MainTab.PROFILE, binding.scrollContent)
        markHeadings()
        binding.layoutFirstName.counterMaxLength = ProfileLimits.FIRST_NAME_MAX_LENGTH
        binding.layoutAllergy.counterMaxLength = ProfileLimits.ALLERGY_MAX_LENGTH
        binding.textVersion.text = getString(R.string.profile_version, BuildConfig.VERSION_NAME)
        listenForInput()
        setUpDataButtons()
        observeState()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_profile, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.action_settings -> {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            }
            else -> super.onOptionsItemSelected(item)
        }

    override fun onDestroy() {
        // Closed here because a dialog cannot outlive the Activity it was opened from.
        confirmDialog?.dismiss()
        super.onDestroy()
    }

    /** Marks the section titles as headings so TalkBack users can jump between them. */
    private fun markHeadings() {
        val headings = listOf(
            binding.textProfileTitle,
            binding.textAllergiesTitle,
            binding.textDataTitle,
            binding.textAboutTitle,
        )
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        headings.forEach { ViewCompat.setAccessibilityHeading(it, true) }
    }

    /** Sends every change the user makes to the ViewModel. */
    private fun listenForInput() {
        binding.inputFirstName.doAfterTextChanged { viewModel.onFirstNameChanged(it.toString()) }
        binding.inputBirthYear.doAfterTextChanged { viewModel.onBirthYearChanged(it.toString()) }
        binding.inputHeight.doAfterTextChanged { viewModel.onHeightChanged(it.toString()) }
        binding.inputAllergy.doAfterTextChanged { viewModel.onAllergyInputChanged(it.toString()) }
        binding.inputAllergy.setOnEditorActionListener { _, actionId, _ ->
            val isDone = actionId == EditorInfo.IME_ACTION_DONE
            if (isDone) viewModel.addAllergy()
            isDone
        }
        binding.buttonSaveProfile.setOnClickListener { viewModel.saveProfile() }
        binding.buttonAddAllergy.setOnClickListener { viewModel.addAllergy() }
    }

    private fun setUpDataButtons() {
        binding.buttonDeleteAllData.setOnClickListener {
            showConfirmDialog(
                titleRes = R.string.profile_remove_data_dialog_title,
                messageRes = R.string.profile_remove_data_dialog_message,
                confirmRes = R.string.profile_remove_data_dialog_confirm,
                onConfirm = viewModel::deleteAllData,
            )
        }
    }

    /** Asks the user to confirm an action; [onConfirm] runs only if they press [confirmRes]. */
    private fun showConfirmDialog(
        @StringRes titleRes: Int,
        @StringRes messageRes: Int,
        @StringRes confirmRes: Int,
        onConfirm: () -> Unit,
    ) {
        confirmDialog?.dismiss()
        confirmDialog = MaterialAlertDialogBuilder(this)
            .setTitle(titleRes)
            .setMessage(messageRes)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(confirmRes) { _, _ -> onConfirm() }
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

    private fun render(state: ProfileUiState) {
        binding.inputFirstName.setTextIfDifferent(state.draft.firstName)
        binding.inputBirthYear.setTextIfDifferent(state.draft.birthYear)
        binding.inputHeight.setTextIfDifferent(state.draft.height)
        binding.inputAllergy.setTextIfDifferent(state.allergyInput)
        binding.layoutBirthYear.helperText = state.approximateAge?.let { age ->
            resources.getQuantityString(R.plurals.profile_approximate_age, age, age)
        }
        renderErrors(state)
        renderAllergies(state.allergies)
        renderButtons(canAct = !state.isLoading && !state.isBusy)
        state.message?.let(::showMessage)
    }

    private fun renderErrors(state: ProfileUiState) {
        val invalid = state.invalidFields
        binding.layoutFirstName.error = if (ProfileField.FIRST_NAME in invalid) {
            tooLongMessage(this, ProfileLimits.FIRST_NAME_MAX_LENGTH)
        } else {
            null
        }
        binding.layoutBirthYear.error = if (ProfileField.BIRTH_YEAR in invalid) {
            getString(R.string.profile_error_birth_year, ProfileLimits.MIN_BIRTH_YEAR, state.currentYear)
        } else {
            null
        }
        binding.layoutHeight.error = if (ProfileField.HEIGHT in invalid) {
            getString(R.string.profile_error_height, ProfileLimits.HEIGHT_CM.first, ProfileLimits.HEIGHT_CM.last)
        } else {
            null
        }
        binding.layoutAllergy.error = state.allergyError?.let(::allergyErrorMessage)
    }

    private fun allergyErrorMessage(error: AllergyError): String = when (error) {
        AllergyError.BLANK -> getString(R.string.profile_error_allergy_blank)
        AllergyError.TOO_LONG -> tooLongMessage(this, ProfileLimits.ALLERGY_MAX_LENGTH)
        AllergyError.DUPLICATE -> getString(R.string.profile_error_allergy_duplicate)
        AllergyError.TOO_MANY -> resources.getQuantityString(
            R.plurals.profile_error_allergy_limit,
            ProfileLimits.MAX_ALLERGIES,
            ProfileLimits.MAX_ALLERGIES,
        )
    }

    /** Shows one chip per allergy, each with a remove icon. */
    private fun renderAllergies(allergies: List<String>) {
        if (allergies == shownAllergies) return
        shownAllergies = allergies

        val chipGroup = binding.chipGroupAllergies
        chipGroup.isVisible = allergies.isNotEmpty()
        chipGroup.removeAllViews()
        allergies.forEach { allergy ->
            val chip = ItemAllergyChipBinding.inflate(layoutInflater, chipGroup, false).root
            chip.text = allergy
            chip.closeIconContentDescription = getString(R.string.profile_remove_allergy, allergy)
            chip.setOnCloseIconClickListener { viewModel.removeAllergy(allergy) }
            chipGroup.addView(chip)
        }
    }

    private fun renderButtons(canAct: Boolean) {
        binding.buttonSaveProfile.isEnabled = canAct
        binding.buttonAddAllergy.isEnabled = canAct
        binding.buttonDeleteAllData.isEnabled = canAct
    }

    /** Shows [message], then tells the ViewModel it was shown. */
    private fun showMessage(message: ProfileMessage) {
        // Anchored so it appears above the bottom bar instead of behind it.
        Snackbar.make(binding.root, textFor(message), Snackbar.LENGTH_LONG)
            // While the keyboard hides the bar, the Snackbar sits above the keyboard instead.
            .apply { if (binding.bottomNav.root.isVisible) setAnchorView(binding.bottomNav.root) }
            .show()
        viewModel.messageShown()
    }

    @StringRes
    private fun textFor(message: ProfileMessage): Int = when (message) {
        ProfileMessage.PROFILE_SAVED -> R.string.profile_saved
        ProfileMessage.PROFILE_SAVE_FAILED -> R.string.profile_save_failed
        ProfileMessage.ALLERGY_SAVE_FAILED -> R.string.profile_allergy_save_failed
        ProfileMessage.DATA_DELETED -> R.string.profile_data_removed
        ProfileMessage.DELETE_FAILED -> R.string.profile_remove_data_failed
    }
}
