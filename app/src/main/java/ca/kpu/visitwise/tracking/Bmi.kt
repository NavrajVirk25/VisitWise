package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.settings.ageFrom
import java.time.LocalDate
import kotlin.math.roundToInt

/** Centimetres in a metre. */
private const val CM_PER_METRE = 100.0

/** Multiplying by this, rounding and dividing again keeps one decimal place. */
private const val ONE_DECIMAL = 10.0

/** The WHO adult BMI ranges; the limits are in [ReferenceRanges]. */
enum class BmiCategory {
    UNDERWEIGHT,
    NORMAL,
    OVERWEIGHT,
    OBESE,
}

/**
 * A body mass index with the range it falls in.
 *
 * @property value BMI rounded to 1 decimal place.
 */
data class BmiReading(
    val value: Double,
    val category: BmiCategory,
)

/**
 * Body mass index: weight in kilograms divided by height in metres squared, rounded to 1 decimal
 * place.
 *
 * @throws IllegalArgumentException if [heightCm] is not above zero.
 */
fun bmi(weightKg: Double, heightCm: Int): Double {
    require(heightCm > 0) { "heightCm must be above zero" }
    val heightMetres = heightCm / CM_PER_METRE
    val exactBmi = weightKg / (heightMetres * heightMetres)
    return (exactBmi * ONE_DECIMAL).roundToInt() / ONE_DECIMAL
}

/**
 * The WHO adult range for [bmi]: under 18.5 underweight, 18.5 to 24.9 normal, 25.0 to 29.9
 * overweight, 30.0 or more obese. See [ReferenceRanges] for the source.
 *
 * Pass the rounded value from [bmi], so the range always matches the number on screen: an exact
 * 24.96 shows as 25.0 and must not be called normal.
 */
fun bmiCategory(bmi: Double): BmiCategory = when {
    bmi < ReferenceRanges.BMI_NORMAL_MIN -> BmiCategory.UNDERWEIGHT
    bmi < ReferenceRanges.BMI_OVERWEIGHT_MIN -> BmiCategory.NORMAL
    bmi < ReferenceRanges.BMI_OBESE_MIN -> BmiCategory.OVERWEIGHT
    else -> BmiCategory.OBESE
}

/**
 * True when the WHO adult ranges can be used for someone born in [birthYear], meaning they turn
 * at least [ReferenceRanges.BMI_ADULT_MIN_AGE] in [today]'s year. When the birth year is not set
 * the patient is taken to be an adult.
 */
fun adultBmiApplies(birthYear: Int?, today: LocalDate): Boolean =
    birthYear == null || ageFrom(birthYear, today) >= ReferenceRanges.BMI_ADULT_MIN_AGE

/** The BMI and its range for someone of [weightKg] and [heightCm]. */
fun bmiReading(weightKg: Double, heightCm: Int): BmiReading {
    val value = bmi(weightKg, heightCm)
    return BmiReading(value, bmiCategory(value))
}
