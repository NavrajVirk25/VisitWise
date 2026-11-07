package ca.kpu.visitwise.medications

import android.os.Bundle
import android.text.format.DateFormat
import android.view.inputmethod.EditorInfo
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.networkErrorText
import ca.kpu.visitwise.core.setTextIfDifferent
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.data.drugs.DrugInfo
import ca.kpu.visitwise.databinding.ActivityAddMedicationBinding
import ca.kpu.visitwise.databinding.ItemDoseTimeChipBinding
import ca.kpu.visitwise.databinding.ItemDrugResultBinding
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * Form for adding a medication: name, strength, dose, how often, dose times, quantity on hand
 * and start date. Closes itself once the medication is saved.
 *
 * At the top, the patient can find the medicine in Health Canada's drug list by name or DIN.
 * Picking it fills in the details and shows a warning when an ingredient matches an allergy or
 * is already in a medicine they take. The details can always be typed by hand instead.
 *
 * The typed input lives in [AddMedicationViewModel], so it survives rotation and the app being
 * closed in the background. The text fields have saveEnabled="false" in the layout so the
 * ViewModel is the only place that input is kept and restored from.
 */
class AddMedicationActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddMedicationBinding

    private val viewModel: AddMedicationViewModel by viewModels { AddMedicationViewModel.Factory }

    private lateinit var formatter: MedicationFormatter

    /** The results the rows show, so they are only rebuilt when the results change. */
    private var shownResults: List<DrugInfo>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityAddMedicationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop(includeKeyboard = true)
        setUpToolbar(binding.appBar.toolbar, R.string.add_medication_title, showUpArrow = true)
        // ViewCompat instead of android:accessibilityHeading, which only works on API 28+.
        ViewCompat.setAccessibilityHeading(binding.textDrugSearchTitle, true)
        formatter = MedicationFormatter(this)
        setUpDropdowns()
        // Filled before the listeners are added, so filling does not report "changes" back.
        fillForm(viewModel.uiState.value.draft)
        listenForInput()
        reattachPickerListeners()
        observeState()
    }

    private fun setUpDropdowns() {
        binding.inputDoseUnit.setSimpleItems(DoseUnit.entries.map { getString(it.labelRes) }.toTypedArray())
        binding.inputDosesPerDay.setSimpleItems(R.array.doses_per_day_options)
    }

    /** Puts the ViewModel's saved input back into the fields, for example after rotation. */
    private fun fillForm(draft: MedicationDraft) {
        binding.inputDrugSearch.setText(draft.drugSearch)
        binding.inputName.setText(draft.name)
        binding.inputStrength.setText(draft.strength)
        binding.inputDoseAmount.setText(draft.doseAmount)
        // false = do not filter the dropdown list down to the text being set.
        binding.inputDoseUnit.setText(getString(draft.doseUnit.labelRes), false)
        draft.dosesPerDay?.let { dosesPerDay ->
            val options = resources.getStringArray(R.array.doses_per_day_options)
            binding.inputDosesPerDay.setText(options[dosesPerDay - MIN_DOSES_PER_DAY], false)
        }
        binding.inputQuantity.setText(draft.quantityOnHand)
    }

    /** Sends every change the user makes to the ViewModel. */
    private fun listenForInput() {
        binding.inputDrugSearch.doAfterTextChanged { viewModel.onDrugSearchChanged(it.toString()) }
        binding.inputDrugSearch.setOnEditorActionListener { _, actionId, _ ->
            val isSearch = actionId == EditorInfo.IME_ACTION_SEARCH
            if (isSearch) searchDrugs()
            isSearch
        }
        binding.buttonDrugSearch.setOnClickListener { searchDrugs() }
        binding.buttonChangeDrug.setOnClickListener { viewModel.clearPickedDrug() }
        binding.inputName.doAfterTextChanged { viewModel.onNameChanged(it.toString()) }
        binding.inputStrength.doAfterTextChanged { viewModel.onStrengthChanged(it.toString()) }
        binding.inputDoseAmount.doAfterTextChanged { viewModel.onDoseAmountChanged(it.toString()) }
        binding.inputQuantity.doAfterTextChanged { viewModel.onQuantityOnHandChanged(it.toString()) }
        binding.inputDoseUnit.setOnItemClickListener { _, _, position, _ ->
            viewModel.onDoseUnitChanged(DoseUnit.entries[position])
        }
        binding.inputDosesPerDay.setOnItemClickListener { _, _, position, _ ->
            viewModel.onDosesPerDayChanged(position + MIN_DOSES_PER_DAY)
        }
        binding.inputStartDate.setOnClickListener { showDatePicker() }
        binding.buttonSave.setOnClickListener { viewModel.save() }
    }

    /**
     * Collects the state while the screen is visible. The dose-time chips are rebuilt only when
     * the times change, not on every key press in another field.
     */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState
                        .map { it.draft.doseTimes }
                        .distinctUntilChanged()
                        .collect(::renderDoseTimes)
                }
                launch { viewModel.uiState.collect(::render) }
            }
        }
    }

    private fun render(state: AddMedicationUiState) {
        if (state.isSaved) {
            finish()
            return
        }
        val draft = state.draft
        renderDrugSearch(state)
        renderWarnings(state)
        // Picking a Health Canada product changes these from the ViewModel, not by typing.
        binding.inputName.setTextIfDifferent(draft.name)
        binding.inputStrength.setTextIfDifferent(draft.strength)
        val unitText = getString(draft.doseUnit.labelRes)
        if (binding.inputDoseUnit.text.toString() != unitText) binding.inputDoseUnit.setText(unitText, false)
        renderErrors(state.invalidFields)
        binding.inputStartDate.setText(formatter.date(draft.startDate))
        binding.buttonSave.isEnabled = !state.isSaving
    }

    /** Closes the keyboard so the results are not hidden behind it, then searches. */
    private fun searchDrugs() {
        WindowCompat.getInsetsController(window, binding.inputDrugSearch).hide(WindowInsetsCompat.Type.ime())
        viewModel.searchDrugs()
    }

    /** The search field and its results, or the picked medicine once there is one. */
    private fun renderDrugSearch(state: AddMedicationUiState) {
        val picked = state.draft.pickedDrug
        binding.groupDrugSearch.isVisible = picked == null
        binding.groupPickedDrug.isVisible = picked != null
        if (picked != null) {
            binding.textPickedName.text = picked.brandName
            binding.textPickedDetails.text = detailsText(picked)
            renderResults(emptyList())
            return
        }

        val search = state.drugSearch
        binding.progressDrugSearch.isVisible = search is DrugSearchState.Searching
        binding.buttonDrugSearch.isEnabled = search !is DrugSearchState.Searching
        val status = when (search) {
            DrugSearchState.Idle, DrugSearchState.Searching -> null
            is DrugSearchState.Results -> {
                val count = search.drugs.size
                resources.getQuantityString(R.plurals.add_medication_search_results, count, count)
            }
            DrugSearchState.NothingFound -> getString(R.string.add_medication_search_none)
            is DrugSearchState.Failed ->
                getString(R.string.add_medication_search_failed, getString(networkErrorText(search.error)))
        }
        binding.textDrugSearchStatus.isVisible = status != null
        binding.textDrugSearchStatus.text = status
        renderResults((search as? DrugSearchState.Results)?.drugs.orEmpty())
    }

    /** One tappable row per result. */
    private fun renderResults(drugs: List<DrugInfo>) {
        if (drugs == shownResults) return
        shownResults = drugs
        binding.listDrugResults.removeAllViews()
        drugs.forEach { drug ->
            val row = ItemDrugResultBinding.inflate(layoutInflater, binding.listDrugResults, false)
            val details = detailsText(drug)
            row.textBrand.text = drug.brandName
            row.textDetails.text = details
            row.root.contentDescription = getString(R.string.add_medication_result_description, drug.brandName, details)
            row.root.setOnClickListener { viewModel.pickDrug(drug) }
            binding.listDrugResults.addView(row.root)
        }
    }

    /** "Amlodipine 5 MG" (one line per ingredient), then "DIN 00878928 · BGP PHARMA ULC". */
    private fun detailsText(drug: DrugInfo): String {
        val ingredients = drug.ingredients.map(::readableIngredient)
        val identity = listOfNotNull(getString(R.string.add_medication_din, drug.din), drug.company)
            .joinToString(getString(R.string.add_medication_separator))
        val source = getString(R.string.add_medication_found_online).takeIf { drug.fromLiveService }
        return (ingredients + identity + listOfNotNull(source)).joinToString("\n")
    }

    /**
     * Allergy and doubled-ingredient warnings for the picked medicine: allergies first, then one
     * line per shared ingredient naming every medicine that also has it.
     */
    private fun renderWarnings(state: AddMedicationUiState) {
        val lines = state.allergyWarnings.map { match ->
            getString(R.string.add_medication_warning_allergy, readableIngredientName(match.ingredient), match.allergy)
        } + state.sharedIngredients.groupBy { it.ingredient }.map { (ingredient, shared) ->
            val name = readableIngredientName(ingredient)
            val medicines = shared.map { it.otherMedication }.joinToString(getString(R.string.list_and))
            getString(R.string.add_medication_warning_shared, name, medicines, name.lowercase())
        }
        binding.cardMedicineWarnings.isVisible = lines.isNotEmpty()
        binding.textMedicineWarnings.text = lines.joinToString("\n\n")
    }

    private fun renderErrors(invalidFields: Set<MedicationField>) {
        showError(binding.layoutName, MedicationField.NAME in invalidFields, R.string.add_medication_error_name)
        showError(
            binding.layoutDoseAmount,
            MedicationField.DOSE_AMOUNT in invalidFields,
            R.string.add_medication_error_dose_amount,
        )
        showError(
            binding.layoutDosesPerDay,
            MedicationField.DOSES_PER_DAY in invalidFields,
            R.string.add_medication_error_doses_per_day,
        )
        showError(
            binding.layoutQuantity,
            MedicationField.QUANTITY_ON_HAND in invalidFields,
            R.string.add_medication_error_quantity,
        )
    }

    /** Shows [messageRes] under [layout] when [isInvalid], and clears it otherwise. */
    private fun showError(layout: TextInputLayout, isInvalid: Boolean, @StringRes messageRes: Int) {
        layout.error = if (isInvalid) getString(messageRes) else null
    }

    /** Shows one chip per dose time; tapping a chip opens a time picker for that dose. */
    private fun renderDoseTimes(doseTimes: List<LocalTime>) {
        binding.chipGroupDoseTimes.removeAllViews()
        doseTimes.forEachIndexed { index, time ->
            val chip = ItemDoseTimeChipBinding.inflate(layoutInflater, binding.chipGroupDoseTimes, false).root
            val timeText = formatter.doseTime(time)
            chip.text = timeText
            chip.contentDescription = getString(R.string.add_medication_dose_time_description, index + 1, timeText)
            chip.setOnClickListener { showTimePicker(index, time) }
            binding.chipGroupDoseTimes.addView(chip)
        }
        binding.textDoseTimesHint.isVisible = doseTimes.isEmpty()
    }

    private fun showTimePicker(index: Int, currentTime: LocalTime) {
        val tag = timePickerTag(index)
        // A fast double tap would otherwise open two pickers on top of each other.
        if (supportFragmentManager.findFragmentByTag(tag) != null) return
        val clockFormat = if (DateFormat.is24HourFormat(this)) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(clockFormat)
            .setHour(currentTime.hour)
            .setMinute(currentTime.minute)
            .setTitleText(getString(R.string.add_medication_time_picker_title, index + 1))
            .build()
        listenToTimePicker(picker, index)
        picker.show(supportFragmentManager, tag)
    }

    private fun listenToTimePicker(picker: MaterialTimePicker, index: Int) {
        picker.addOnPositiveButtonClickListener {
            viewModel.onDoseTimeChanged(index, LocalTime.of(picker.hour, picker.minute))
        }
    }

    private fun showDatePicker() {
        if (supportFragmentManager.findFragmentByTag(DATE_PICKER_TAG) != null) return
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.add_medication_start_date)
            .setSelection(toPickerMillis(viewModel.uiState.value.draft.startDate))
            .build()
        listenToDatePicker(picker)
        picker.show(supportFragmentManager, DATE_PICKER_TAG)
    }

    private fun listenToDatePicker(picker: MaterialDatePicker<Long>) {
        picker.addOnPositiveButtonClickListener { millis ->
            viewModel.onStartDateChanged(fromPickerMillis(millis))
        }
    }

    /**
     * After rotation Android re-creates any open picker by itself, but not the click listeners
     * this screen added to it, since those belonged to the old Activity. This adds them again.
     */
    private fun reattachPickerListeners() {
        for (index in 0 until MAX_DOSES_PER_DAY) {
            val timePicker = supportFragmentManager.findFragmentByTag(timePickerTag(index)) as? MaterialTimePicker
            timePicker?.let { listenToTimePicker(it, index) }
        }
        // The cast cannot be checked at run time (generics are erased), but this screen only
        // ever shows a MaterialDatePicker<Long> under this tag.
        @Suppress("UNCHECKED_CAST")
        val datePicker = supportFragmentManager.findFragmentByTag(DATE_PICKER_TAG) as? MaterialDatePicker<Long>
        datePicker?.let(::listenToDatePicker)
    }

    private fun timePickerTag(index: Int): String = "$TIME_PICKER_TAG_PREFIX$index"

    // MaterialDatePicker represents a day as midnight UTC in milliseconds, so the conversions
    // use UTC; using the phone's time zone could shift the date by one day.

    private fun toPickerMillis(date: LocalDate): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun fromPickerMillis(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

    private companion object {
        const val DATE_PICKER_TAG = "start_date_picker"

        /** Followed by the dose index, so each dose's picker can be found again after rotation. */
        const val TIME_PICKER_TAG_PREFIX = "dose_time_picker_"
    }
}
