package ca.kpu.visitwise.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Checks [bmi] and [bmiCategory], including each WHO cut-off, where a mistake would show up. */
class BmiTest {

    @Test
    fun bmi_isWeightOverHeightInMetresSquared() {
        assertEquals(25.0, bmi(weightKg = 100.0, heightCm = 200), 0.0)
    }

    @Test
    fun bmi_isRoundedToOneDecimal() {
        // 77.2 / 1.75² = 25.208...
        assertEquals(25.2, bmi(weightKg = 77.2, heightCm = 175), 0.0)
    }

    @Test
    fun bmi_roundsUpWhenTheNextDigitIs5OrMore() {
        // 73.8 / 1.75² = 24.097...
        assertEquals(24.1, bmi(weightKg = 73.8, heightCm = 175), 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun bmi_zeroHeight_isRejected() {
        bmi(weightKg = 70.0, heightCm = 0)
    }

    @Test
    fun category_justBelow18Point5_isUnderweight() {
        assertEquals(BmiCategory.UNDERWEIGHT, bmiCategory(18.4))
    }

    @Test
    fun category_at18Point5_isNormal() {
        assertEquals(BmiCategory.NORMAL, bmiCategory(18.5))
    }

    @Test
    fun category_at24Point9_isNormal() {
        assertEquals(BmiCategory.NORMAL, bmiCategory(24.9))
    }

    @Test
    fun category_at25_isOverweight() {
        assertEquals(BmiCategory.OVERWEIGHT, bmiCategory(25.0))
    }

    @Test
    fun category_at29Point9_isOverweight() {
        assertEquals(BmiCategory.OVERWEIGHT, bmiCategory(29.9))
    }

    @Test
    fun category_at30_isObese() {
        assertEquals(BmiCategory.OBESE, bmiCategory(30.0))
    }

    @Test
    fun adultRanges_doNotApplyToSomeoneTurning19ThisYear() {
        assertFalse(adultBmiApplies(birthYear = 2007, today = LocalDate.of(2026, 11, 5)))
    }

    @Test
    fun adultRanges_applyToSomeoneTurning20ThisYear() {
        assertTrue(adultBmiApplies(birthYear = 2006, today = LocalDate.of(2026, 11, 5)))
    }

    @Test
    fun adultRanges_applyWhenNoBirthYearIsSet() {
        assertTrue(adultBmiApplies(birthYear = null, today = LocalDate.of(2026, 11, 5)))
    }

    @Test
    fun reading_usesTheRoundedValueForItsCategory() {
        // 76.44 / 1.75² = 24.96, which shows as 25.0 and so must not be called normal.
        assertEquals(BmiReading(25.0, BmiCategory.OVERWEIGHT), bmiReading(weightKg = 76.44, heightCm = 175))
    }
}
