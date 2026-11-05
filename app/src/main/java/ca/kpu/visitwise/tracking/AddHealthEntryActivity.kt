package ca.kpu.visitwise.tracking

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.text.format.DateFormat
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.kpu.visitwise.R
import ca.kpu.visitwise.core.applySystemBarInsetsExceptTop
import ca.kpu.visitwise.core.enableLightEdgeToEdge
import ca.kpu.visitwise.core.setUpToolbar
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.databinding.ActivityAddHealthEntryBinding
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * Form for adding one health log entry of the type picked on the list screen. Blood pressure
 * asks for two numbers, other readings for one, and a symptom for a description and a severity.
 * The date and time start at now and can be changed. Closes itself once the entry is saved.
 *
 * The typed input lives in [AddHealthEntryViewModel], so it survives rotation and the app being
 * closed in the background. The inputs have saveEnabled="false" in the layout so the ViewModel
 * is the only place that input is kept and restored from.
 */
class AddHealthEntryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddHealthEntryBinding

    private val viewModel: AddHealthEntryViewModel by viewModels { AddHealthEntryViewModel.Factory }

    private lateinit var formatter: HealthFormatter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLightEdgeToEdge()
        binding = ActivityAddHealthEntryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsetsExceptTop(includeKeyboard = true)
        formatter = HealthFormatter(this)
        val state = viewModel.uiState.value
        setUpToolbar(binding.appBar.toolbar, textFor(state.type).addTitle, showUpArrow = true)
        showFieldsFor(state.type)
        // Filled before the listeners are added, so filling does not report "changes" back.
        fillForm(state.draft)
        listenForInput()
        reattachPickerListeners()
        observeState()
    }

    /** Shows only the fields [type] uses, with the right label, unit and keyboard. */
    private fun showFieldsFor(type: HealthEntryType) {
        val isSymptom = type == HealthEntryType.SYMPTOM
        binding.layoutValue.isVisible = !isSymptom
        binding.layoutSecondaryValue.isVisible = type == HealthEntryType.BLOOD_PRESSURE
        binding.layoutSymptom.isVisible = isSymptom
        binding.layoutSeverity.isVisible = isSymptom

        val text = textFor(type)
        binding.layoutValue.hint = getString(text.valueHint)
        binding.layoutValue.suffixText = text.unit?.let(::getString)
        // Whole-number readings get a keyboard without a decimal key.
        binding.inputValue.inputType = if (text.acceptsDecimals) {
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        } else {
            InputType.TYPE_CLASS_NUMBER
        }

        // valueTo is set before valueFrom so the range is never empty while it changes.
        binding.sliderSeverity.valueTo = HealthInputLimits.SEVERITY.last.toFloat()
        binding.sliderSeverity.valueFrom = HealthInputLimits.SEVERITY.first.toFloat()
        // Shows "7" in the bubble above the thumb instead of "7.0".
        binding.sliderSeverity.setLabelFormatter { value -> value.toInt().toString() }
    }

    /** Puts the ViewModel's saved input back into the fields, for example after rotation. */
    private fun fillForm(draft: HealthEntryDraft) {
        binding.inputValue.setText(draft.value)
        binding.inputSecondaryValue.setText(draft.secondaryValue)
        binding.inputSymptom.setText(draft.symptomText)
        binding.sliderSeverity.value = draft.severity.toFloat()
    }

    /** Sends every change the user makes to the ViewModel. */
    private fun listenForInput() {
        binding.inputValue.doAfterTextChanged { viewModel.onValueChanged(it.toString()) }
        binding.inputSecondaryValue.doAfterTextChanged { viewModel.onSecondaryValueChanged(it.toString()) }
        binding.inputSymptom.doAfterTextChanged { viewModel.onSymptomTextChanged(it.toString()) }
        binding.sliderSeverity.addOnChangeListener { _, value, fromUser ->
            if (fromUser) viewModel.onSeverityChanged(value.toInt())
        }
        binding.inputDate.setOnClickListener { showDatePicker() }
        binding.inputTime.setOnClickListener { showTimePicker() }
        binding.buttonSave.setOnClickListener { viewModel.save() }
    }

    /** Redraws the screen each time the state changes, but only while the screen is visible. */
    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect(::render)
            }
        }
    }

    private fun render(state: AddHealthEntryUiState) {
        if (state.isSaved) {
            finish()
            return
        }
        renderErrors(state)
        binding.textSeverityLabel.text = getString(R.string.health_add_severity_label, state.draft.severity)
        binding.inputDate.setText(formatter.date(state.draft.date))
        binding.inputTime.setText(formatter.time(state.draft.time))
        binding.buttonSave.isEnabled = !state.isSaving
    }

    /**
     * Shows an error under each invalid field. The severity slider only offers valid values, so
     * it never needs one. A date or time in the future is shown on the time field, because the
     * date picker already blocks future days.
     */
    private fun renderErrors(state: AddHealthEntryUiState) {
        val invalid = state.invalidFields
        showError(binding.layoutValue, HealthField.VALUE in invalid) {
            valueLimitsFor(state.type)?.let { rangeMessage(R.string.health_error_range, it) }
        }
        showError(binding.layoutSecondaryValue, HealthField.SECONDARY_VALUE in invalid) {
            rangeMessage(R.string.health_error_diastolic, HealthInputLimits.DIASTOLIC)
        }
        showError(binding.layoutSymptom, HealthField.SYMPTOM_TEXT in invalid) {
            getString(R.string.health_error_symptom)
        }
        showError(binding.layoutTime, HealthField.RECORDED_AT in invalid) {
            getString(R.string.health_error_future)
        }
    }

    /** Shows the text from [message] under [layout] when [isInvalid], and clears it otherwise. */
    private fun showError(layout: TextInputLayout, isInvalid: Boolean, message: () -> String?) {
        layout.error = if (isInvalid) message() else null
    }

    /** "Enter a number from 50 to 260", with the limits in the device's number format. */
    private fun rangeMessage(messageRes: Int, limits: ClosedFloatingPointRange<Double>): String =
        getString(messageRes, formatter.limit(limits.start), formatter.limit(limits.endInclusive))

    private fun showDatePicker() {
        // A fast double tap would otherwise open two pickers on top of each other.
        if (supportFragmentManager.findFragmentByTag(DATE_PICKER_TAG) != null) return
        val state = viewModel.uiState.value
        // Days after today are greyed out, since a reading cannot be taken in the future.
        val constraints = CalendarConstraints.Builder()
            .setEnd(toPickerMillis(state.today))
            .setValidator(DateValidatorPointBackward.before(toPickerMillis(state.today)))
            .build()
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.health_add_date)
            .setSelection(toPickerMillis(state.draft.date))
            .setCalendarConstraints(constraints)
            .build()
        listenToDatePicker(picker)
        picker.show(supportFragmentManager, DATE_PICKER_TAG)
    }

    private fun listenToDatePicker(picker: MaterialDatePicker<Long>) {
        picker.addOnPositiveButtonClickListener { millis -> viewModel.onDateChanged(fromPickerMillis(millis)) }
    }

    private fun showTimePicker() {
        if (supportFragmentManager.findFragmentByTag(TIME_PICKER_TAG) != null) return
        val time = viewModel.uiState.value.draft.time
        val clockFormat = if (DateFormat.is24HourFormat(this)) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(clockFormat)
            .setHour(time.hour)
            .setMinute(time.minute)
            .setTitleText(R.string.health_add_time)
            .build()
        listenToTimePicker(picker)
        picker.show(supportFragmentManager, TIME_PICKER_TAG)
    }

    private fun listenToTimePicker(picker: MaterialTimePicker) {
        picker.addOnPositiveButtonClickListener {
            viewModel.onTimeChanged(LocalTime.of(picker.hour, picker.minute))
        }
    }

    /**
     * After rotation Android re-creates any open picker by itself, but not the click listeners
     * this screen added to it, since those belonged to the old Activity. This adds them again.
     */
    private fun reattachPickerListeners() {
        // The cast cannot be checked at run time (generics are erased), but this screen only
        // ever shows a MaterialDatePicker<Long> under this tag.
        @Suppress("UNCHECKED_CAST")
        val datePicker = supportFragmentManager.findFragmentByTag(DATE_PICKER_TAG) as? MaterialDatePicker<Long>
        datePicker?.let(::listenToDatePicker)
        val timePicker = supportFragmentManager.findFragmentByTag(TIME_PICKER_TAG) as? MaterialTimePicker
        timePicker?.let(::listenToTimePicker)
    }

    // MaterialDatePicker represents a day as midnight UTC in milliseconds, so the conversions
    // use UTC; using the phone's time zone could shift the date by one day.

    private fun toPickerMillis(date: LocalDate): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun fromPickerMillis(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

    companion object {
        private const val DATE_PICKER_TAG = "entry_date_picker"
        private const val TIME_PICKER_TAG = "entry_time_picker"

        /** Builds the Intent that opens this form for an entry of [type]. */
        fun newIntent(context: Context, type: HealthEntryType): Intent =
            Intent(context, AddHealthEntryActivity::class.java)
                // The name, not the enum itself, so the extra is a plain String.
                .putExtra(AddHealthEntryViewModel.KEY_TYPE, type.name)
    }
}
