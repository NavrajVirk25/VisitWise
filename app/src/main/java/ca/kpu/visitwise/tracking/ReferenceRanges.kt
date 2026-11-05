package ca.kpu.visitwise.tracking

/**
 * Every threshold the health log uses to label a reading as above or below the usual range,
 * kept in one place so each value and its source can be checked.
 *
 * These are general adult reference values, shown for information only. They are not a
 * diagnosis: a doctor may set different targets for a particular patient.
 */
object ReferenceRanges {

    /**
     * Home blood pressure at or above 135 systolic is high.
     * Source: Hypertension Canada guidelines, home blood pressure threshold of 135/85 mmHg.
     */
    const val BLOOD_PRESSURE_HIGH_SYSTOLIC = 135.0

    /**
     * Home blood pressure at or above 85 diastolic is high.
     * Source: Hypertension Canada guidelines, home blood pressure threshold of 135/85 mmHg.
     */
    const val BLOOD_PRESSURE_HIGH_DIASTOLIC = 85.0

    /**
     * Systolic pressure below 90 is low.
     * Source: the widely used 90/60 mmHg cut-off for low blood pressure (hypotension), for
     * example in the American Heart Association's patient information.
     */
    const val BLOOD_PRESSURE_LOW_SYSTOLIC = 90.0

    /**
     * Diastolic pressure below 60 is low.
     * Source: the same 90/60 mmHg hypotension cut-off as [BLOOD_PRESSURE_LOW_SYSTOLIC].
     */
    const val BLOOD_PRESSURE_LOW_DIASTOLIC = 60.0

    /**
     * A resting heart rate below 60 beats per minute is low.
     * Source: American Heart Association, normal adult resting heart rate of 60 to 100 bpm.
     */
    const val HEART_RATE_LOW = 60.0

    /**
     * A resting heart rate above 100 beats per minute is high.
     * Source: American Heart Association, normal adult resting heart rate of 60 to 100 bpm.
     */
    const val HEART_RATE_HIGH = 100.0

    /**
     * Blood glucose below 4.0 mmol/L is low.
     * Source: Diabetes Canada Clinical Practice Guidelines; the before-meal target is 4.0 to 7.0
     * mmol/L and values under 4.0 count as low blood sugar.
     */
    const val BLOOD_GLUCOSE_LOW = 4.0

    /**
     * Blood glucose above 10.0 mmol/L is high.
     * Source: Diabetes Canada Clinical Practice Guidelines; the target two hours after a meal is
     * 5.0 to 10.0 mmol/L. The log does not know when the last meal was, so it uses the higher
     * after-meal limit to avoid labelling normal after-meal readings as high.
     */
    const val BLOOD_GLUCOSE_HIGH = 10.0

    /**
     * A temperature of 38.0 °C or more is a fever.
     * Source: Canadian Paediatric Society and public health guidance, fever at 38.0 °C or above.
     */
    const val TEMPERATURE_FEVER = 38.0

    /**
     * A temperature below 35.0 °C is low (hypothermia).
     * Source: the standard clinical definition of hypothermia as a core temperature below 35 °C.
     */
    const val TEMPERATURE_LOW = 35.0

    /**
     * A symptom rated 7 or higher out of 10 is severe.
     * Source: the common reading of the 0 to 10 numeric rating scale, where 1 to 3 is mild,
     * 4 to 6 moderate and 7 to 10 severe.
     */
    const val SYMPTOM_SEVERE = 7
}
