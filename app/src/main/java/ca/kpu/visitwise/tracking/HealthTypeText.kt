package ca.kpu.visitwise.tracking

import androidx.annotation.StringRes
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.local.HealthEntryType

/**
 * The strings and number format the health log screens use for one [HealthEntryType], kept
 * together so adding a type means filling in one more entry in [textFor].
 *
 * @property label Name on the filter chip, for example "Blood pressure".
 * @property addTitle Title of the add form, for example "Add blood pressure".
 * @property addButton Text of the list screen's floating button.
 * @property emptyTitle Heading shown when there are no entries of this type yet.
 * @property emptyMessage Line under [emptyTitle] that says how to add one.
 * @property valueHint Label of the main number field in the add form.
 * @property unit Unit after each number, such as "mmHg", or null for a symptom.
 * @property decimals How many decimal places to show; 0 also means the form only takes whole numbers.
 */
data class HealthTypeText(
    @get:StringRes val label: Int,
    @get:StringRes val addTitle: Int,
    @get:StringRes val addButton: Int,
    @get:StringRes val emptyTitle: Int,
    @get:StringRes val emptyMessage: Int,
    @get:StringRes val valueHint: Int,
    @get:StringRes val unit: Int?,
    val decimals: Int,
) {
    /** True when the form should offer a decimal key for this type's numbers. */
    val acceptsDecimals: Boolean get() = decimals > 0
}

/** Blood pressure and heart rate are read as whole numbers. */
private const val WHOLE_NUMBER = 0

/** Weight, glucose and temperature are read to one decimal place, for example 37.2 °C. */
private const val ONE_DECIMAL = 1

/** The [HealthTypeText] for [type]. */
fun textFor(type: HealthEntryType): HealthTypeText = when (type) {
    HealthEntryType.BLOOD_PRESSURE -> reading(
        label = R.string.health_type_blood_pressure,
        addTitle = R.string.health_add_blood_pressure_title,
        emptyTitle = R.string.health_empty_blood_pressure,
        valueHint = R.string.health_add_systolic,
        unit = R.string.health_unit_mmhg,
        decimals = WHOLE_NUMBER,
    )
    HealthEntryType.HEART_RATE -> reading(
        label = R.string.health_type_heart_rate,
        addTitle = R.string.health_add_heart_rate_title,
        emptyTitle = R.string.health_empty_heart_rate,
        unit = R.string.health_unit_bpm,
        decimals = WHOLE_NUMBER,
    )
    HealthEntryType.WEIGHT -> reading(
        label = R.string.health_type_weight,
        addTitle = R.string.health_add_weight_title,
        emptyTitle = R.string.health_empty_weight,
        unit = R.string.health_unit_kg,
        decimals = ONE_DECIMAL,
    )
    HealthEntryType.BLOOD_GLUCOSE -> reading(
        label = R.string.health_type_blood_glucose,
        addTitle = R.string.health_add_blood_glucose_title,
        emptyTitle = R.string.health_empty_blood_glucose,
        unit = R.string.health_unit_mmol_l,
        decimals = ONE_DECIMAL,
    )
    HealthEntryType.TEMPERATURE -> reading(
        label = R.string.health_type_temperature,
        addTitle = R.string.health_add_temperature_title,
        emptyTitle = R.string.health_empty_temperature,
        unit = R.string.health_unit_celsius,
        decimals = ONE_DECIMAL,
    )
    HealthEntryType.SYMPTOM -> HealthTypeText(
        label = R.string.health_type_symptom,
        addTitle = R.string.health_add_symptom,
        addButton = R.string.health_add_symptom,
        emptyTitle = R.string.health_empty_symptom,
        emptyMessage = R.string.health_empty_symptom_message,
        valueHint = R.string.health_add_symptom_text,
        unit = null,
        decimals = ONE_DECIMAL,
    )
}

/**
 * Text for a measured reading. Every reading type shares the "Add reading" button and its empty
 * message, and its field is named after the type unless [valueHint] says otherwise.
 */
private fun reading(
    @StringRes label: Int,
    @StringRes addTitle: Int,
    @StringRes emptyTitle: Int,
    @StringRes unit: Int,
    decimals: Int,
    @StringRes valueHint: Int = label,
) = HealthTypeText(
    label = label,
    addTitle = addTitle,
    addButton = R.string.health_add_reading,
    emptyTitle = emptyTitle,
    emptyMessage = R.string.health_empty_reading_message,
    valueHint = valueHint,
    unit = unit,
    decimals = decimals,
)
