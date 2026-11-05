package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType

/** How a health log entry compares with the general reference ranges in [ReferenceRanges]. */
enum class HealthFlag {
    NORMAL,
    HIGH,
    LOW,

    /** A symptom rated [ReferenceRanges.SYMPTOM_SEVERE] or higher. */
    SEVERE,
}

/**
 * Labels [entry] as normal, high, low or severe using [ReferenceRanges].
 *
 * Weight has no reference range, so it is always [HealthFlag.NORMAL]. An entry missing the
 * number it needs is also [HealthFlag.NORMAL], since there is nothing to compare.
 */
fun flagFor(entry: HealthEntry): HealthFlag = when (entry.type) {
    HealthEntryType.BLOOD_PRESSURE -> bloodPressureFlag(entry.value, entry.secondaryValue)
    HealthEntryType.HEART_RATE ->
        rangeFlag(entry.value, ReferenceRanges.HEART_RATE_LOW, ReferenceRanges.HEART_RATE_HIGH)
    HealthEntryType.BLOOD_GLUCOSE ->
        rangeFlag(entry.value, ReferenceRanges.BLOOD_GLUCOSE_LOW, ReferenceRanges.BLOOD_GLUCOSE_HIGH)
    HealthEntryType.TEMPERATURE -> temperatureFlag(entry.value)
    HealthEntryType.WEIGHT -> HealthFlag.NORMAL
    HealthEntryType.SYMPTOM -> symptomFlag(entry.severity)
}

/**
 * High if either number is at or above its high threshold, low if either is below its low
 * threshold. High is checked first, so a mixed reading such as 140/55 counts as high: a high
 * reading is the one a doctor most needs to hear about.
 */
private fun bloodPressureFlag(systolic: Double?, diastolic: Double?): HealthFlag {
    if (systolic == null || diastolic == null) return HealthFlag.NORMAL
    return when {
        systolic >= ReferenceRanges.BLOOD_PRESSURE_HIGH_SYSTOLIC ||
            diastolic >= ReferenceRanges.BLOOD_PRESSURE_HIGH_DIASTOLIC -> HealthFlag.HIGH
        systolic < ReferenceRanges.BLOOD_PRESSURE_LOW_SYSTOLIC ||
            diastolic < ReferenceRanges.BLOOD_PRESSURE_LOW_DIASTOLIC -> HealthFlag.LOW
        else -> HealthFlag.NORMAL
    }
}

/** Low below [low], high above [high]; both limits themselves are normal. */
private fun rangeFlag(value: Double?, low: Double, high: Double): HealthFlag = when {
    value == null -> HealthFlag.NORMAL
    value < low -> HealthFlag.LOW
    value > high -> HealthFlag.HIGH
    else -> HealthFlag.NORMAL
}

/** Unlike [rangeFlag], the fever limit itself (38.0 °C) already counts as high. */
private fun temperatureFlag(celsius: Double?): HealthFlag = when {
    celsius == null -> HealthFlag.NORMAL
    celsius >= ReferenceRanges.TEMPERATURE_FEVER -> HealthFlag.HIGH
    celsius < ReferenceRanges.TEMPERATURE_LOW -> HealthFlag.LOW
    else -> HealthFlag.NORMAL
}

private fun symptomFlag(severity: Int?): HealthFlag =
    if (severity != null && severity >= ReferenceRanges.SYMPTOM_SEVERE) HealthFlag.SEVERE else HealthFlag.NORMAL
