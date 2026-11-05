package ca.kpu.visitwise.medications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks each rule of [validateMedicationInput] on its own, plus [parseDecimalInput]. */
class MedicationInputValidationTest {

    @Test
    fun validInput_hasNoErrors() {
        assertTrue(validate().isEmpty())
    }

    @Test
    fun blankName_isInvalid() {
        assertEquals(setOf(MedicationField.NAME), validate(name = "   "))
    }

    @Test
    fun emptyDoseAmount_isInvalid() {
        assertEquals(setOf(MedicationField.DOSE_AMOUNT), validate(doseAmount = ""))
    }

    @Test
    fun zeroDoseAmount_isInvalid() {
        assertEquals(setOf(MedicationField.DOSE_AMOUNT), validate(doseAmount = "0"))
    }

    @Test
    fun nonNumericDoseAmount_isInvalid() {
        assertEquals(setOf(MedicationField.DOSE_AMOUNT), validate(doseAmount = "two"))
    }

    @Test
    fun fractionalDoseAmount_isValid() {
        assertTrue(validate(doseAmount = "0.5").isEmpty())
    }

    @Test
    fun missingDosesPerDay_isInvalid() {
        assertEquals(setOf(MedicationField.DOSES_PER_DAY), validate(dosesPerDay = null))
    }

    @Test
    fun dosesPerDayOutsideOneToSix_isInvalid() {
        assertEquals(setOf(MedicationField.DOSES_PER_DAY), validate(dosesPerDay = 0))
        assertEquals(setOf(MedicationField.DOSES_PER_DAY), validate(dosesPerDay = 7))
    }

    @Test
    fun dosesPerDayLimits_areValid() {
        assertTrue(validate(dosesPerDay = 1).isEmpty())
        assertTrue(validate(dosesPerDay = 6).isEmpty())
    }

    @Test
    fun emptyQuantity_isValidBecauseOptional() {
        assertTrue(validate(quantity = "").isEmpty())
    }

    @Test
    fun zeroQuantity_isValid() {
        assertTrue(validate(quantity = "0").isEmpty())
    }

    @Test
    fun negativeQuantity_isInvalid() {
        assertEquals(setOf(MedicationField.QUANTITY_ON_HAND), validate(quantity = "-1"))
    }

    @Test
    fun everyFieldWrong_reportsAllFields() {
        assertEquals(
            MedicationField.entries.toSet(),
            validate(name = "", doseAmount = "", dosesPerDay = null, quantity = "abc"),
        )
    }

    @Test
    fun commaDecimalSeparator_isAccepted() {
        assertEquals(2.5, parseDecimalInput(" 2,5 ")!!, 0.0)
    }

    @Test
    fun infinity_isNotANumberInput() {
        assertNull(parseDecimalInput("Infinity"))
    }

    /** Calls [validateMedicationInput] with valid values except the ones a test changes. */
    private fun validate(
        name: String = "Metformin",
        doseAmount: String = "2",
        dosesPerDay: Int? = 2,
        quantity: String = "60",
    ): Set<MedicationField> = validateMedicationInput(name, doseAmount, dosesPerDay, quantity)
}
