package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.core.parseDecimalInput
import ca.kpu.visitwise.data.local.HealthEntryType
import java.time.Instant

/** The add-health-entry form fields that [validateHealthEntry] can reject. */
enum class HealthField {
    /** The main number: systolic for blood pressure, otherwise the only number. */
    VALUE,

    /** Diastolic, the second blood pressure number. */
    SECONDARY_VALUE,
    SYMPTOM_TEXT,
    SEVERITY,
    RECORDED_AT,
}

/**
 * The widest values the form accepts. Anything outside these is almost certainly a typing
 * mistake (for example 1200 instead of 120), not a real reading, so it is rejected.
 * These are sanity limits, not health targets; the targets are in [ReferenceRanges].
 */
object HealthInputLimits {
    /** Systolic blood pressure in mmHg. */
    val SYSTOLIC = 50.0..260.0

    /** Diastolic blood pressure in mmHg. */
    val DIASTOLIC = 30.0..160.0

    /** Heart rate in beats per minute. */
    val HEART_RATE = 25.0..250.0

    /** Body weight in kilograms. */
    val WEIGHT_KG = 2.0..400.0

    /** Blood glucose in mmol/L. */
    val BLOOD_GLUCOSE = 1.0..40.0

    /** Body temperature in °C. */
    val TEMPERATURE_C = 30.0..45.0

    /** Symptom severity, 1 (mild) to 10 (worst). */
    val SEVERITY = 1..10
}

/**
 * The accepted range for the main number of [type] (systolic for blood pressure), or null for
 * a symptom, which has no main number.
 */
fun valueLimitsFor(type: HealthEntryType): ClosedFloatingPointRange<Double>? = when (type) {
    HealthEntryType.BLOOD_PRESSURE -> HealthInputLimits.SYSTOLIC
    HealthEntryType.HEART_RATE -> HealthInputLimits.HEART_RATE
    HealthEntryType.WEIGHT -> HealthInputLimits.WEIGHT_KG
    HealthEntryType.BLOOD_GLUCOSE -> HealthInputLimits.BLOOD_GLUCOSE
    HealthEntryType.TEMPERATURE -> HealthInputLimits.TEMPERATURE_C
    HealthEntryType.SYMPTOM -> null
}

/**
 * Checks the add-health-entry form for an entry of [type] and returns the fields that are not
 * valid. An empty set means the input can be saved. Only the fields [type] uses are checked.
 *
 * Rules: each number must be inside its [HealthInputLimits] range; for blood pressure the
 * systolic number must also be higher than the diastolic one (otherwise the diastolic field is
 * marked); a symptom needs a description and a severity from 1 to 10; and [recordedAt] may not
 * be later than [now].
 */
fun validateHealthEntry(
    type: HealthEntryType,
    valueText: String,
    secondaryValueText: String,
    symptomText: String,
    severity: Int?,
    recordedAt: Instant,
    now: Instant,
): Set<HealthField> {
    val invalid = mutableSetOf<HealthField>()
    when (type) {
        HealthEntryType.BLOOD_PRESSURE -> invalid += bloodPressureErrors(valueText, secondaryValueText)
        HealthEntryType.SYMPTOM -> invalid += symptomErrors(symptomText, severity)
        else -> if (!isInRange(valueText, valueLimitsFor(type))) invalid += HealthField.VALUE
    }
    if (recordedAt.isAfter(now)) {
        invalid += HealthField.RECORDED_AT
    }
    return invalid
}

private fun bloodPressureErrors(systolicText: String, diastolicText: String): Set<HealthField> {
    val invalid = mutableSetOf<HealthField>()
    if (!isInRange(systolicText, HealthInputLimits.SYSTOLIC)) {
        invalid += HealthField.VALUE
    }
    if (!isInRange(diastolicText, HealthInputLimits.DIASTOLIC)) {
        invalid += HealthField.SECONDARY_VALUE
    }
    // Only compared when both numbers are valid on their own; otherwise they are already marked.
    if (invalid.isEmpty()) {
        val systolic = requireNotNull(parseDecimalInput(systolicText))
        val diastolic = requireNotNull(parseDecimalInput(diastolicText))
        if (systolic <= diastolic) invalid += HealthField.SECONDARY_VALUE
    }
    return invalid
}

private fun symptomErrors(text: String, severity: Int?): Set<HealthField> {
    val invalid = mutableSetOf<HealthField>()
    if (text.isBlank()) {
        invalid += HealthField.SYMPTOM_TEXT
    }
    if (severity == null || severity !in HealthInputLimits.SEVERITY) {
        invalid += HealthField.SEVERITY
    }
    return invalid
}

/** True when [text] is a number inside [limits]. */
private fun isInRange(text: String, limits: ClosedFloatingPointRange<Double>?): Boolean {
    val number = parseDecimalInput(text) ?: return false
    return limits != null && number in limits
}
