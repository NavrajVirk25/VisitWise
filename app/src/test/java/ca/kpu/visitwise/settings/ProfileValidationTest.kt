package ca.kpu.visitwise.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Checks [validateProfile], [validateAllergy] and [ageFrom] at each limit. */
class ProfileValidationTest {

    private val today = LocalDate.of(2026, 11, 5)

    @Test
    fun allEmpty_isValid() {
        assertTrue(validate().isEmpty())
    }

    @Test
    fun onlySpaces_countAsEmpty() {
        assertTrue(validate(firstName = "   ", birthYear = "  ", height = " ").isEmpty())
    }

    @Test
    fun fullProfile_isValid() {
        assertTrue(validate(firstName = "Jordan", birthYear = "1985", height = "175").isEmpty())
    }

    @Test
    fun firstName_of50Characters_isValid() {
        assertTrue(validate(firstName = "a".repeat(50)).isEmpty())
    }

    @Test
    fun firstName_of51Characters_isInvalid() {
        assertEquals(setOf(ProfileField.FIRST_NAME), validate(firstName = "a".repeat(51)))
    }

    @Test
    fun firstName_isMeasuredAfterTrimming() {
        assertTrue(validate(firstName = "  " + "a".repeat(50) + "  ").isEmpty())
    }

    @Test
    fun birthYear_1900_isValid() {
        assertTrue(validate(birthYear = "1900").isEmpty())
    }

    @Test
    fun birthYear_1899_isInvalid() {
        assertEquals(setOf(ProfileField.BIRTH_YEAR), validate(birthYear = "1899"))
    }

    @Test
    fun birthYear_thisYear_isValid() {
        assertTrue(validate(birthYear = "2026").isEmpty())
    }

    @Test
    fun birthYear_nextYear_isInvalid() {
        assertEquals(setOf(ProfileField.BIRTH_YEAR), validate(birthYear = "2027"))
    }

    @Test
    fun birthYear_thatIsNotANumber_isInvalid() {
        assertEquals(setOf(ProfileField.BIRTH_YEAR), validate(birthYear = "19x5"))
    }

    @Test
    fun birthYear_tooBigForAnInt_isInvalid() {
        assertEquals(setOf(ProfileField.BIRTH_YEAR), validate(birthYear = "99999999999"))
    }

    @Test
    fun height_50_isValid() {
        assertTrue(validate(height = "50").isEmpty())
    }

    @Test
    fun height_49_isInvalid() {
        assertEquals(setOf(ProfileField.HEIGHT), validate(height = "49"))
    }

    @Test
    fun height_250_isValid() {
        assertTrue(validate(height = "250").isEmpty())
    }

    @Test
    fun height_251_isInvalid() {
        assertEquals(setOf(ProfileField.HEIGHT), validate(height = "251"))
    }

    @Test
    fun height_withDecimals_isInvalid() {
        assertEquals(setOf(ProfileField.HEIGHT), validate(height = "175.5"))
    }

    @Test
    fun everyField_isReportedAtOnce() {
        assertEquals(
            setOf(ProfileField.FIRST_NAME, ProfileField.BIRTH_YEAR, ProfileField.HEIGHT),
            validate(firstName = "a".repeat(51), birthYear = "1", height = "1"),
        )
    }

    @Test
    fun allergy_ofOneCharacter_isValid() {
        assertNull(validateAllergy("a", emptyList()))
    }

    @Test
    fun allergy_ofOnlySpaces_isBlank() {
        assertEquals(AllergyError.BLANK, validateAllergy("   ", emptyList()))
    }

    @Test
    fun allergy_of60Characters_isValid() {
        assertNull(validateAllergy("a".repeat(60), emptyList()))
    }

    @Test
    fun allergy_of61Characters_isTooLong() {
        assertEquals(AllergyError.TOO_LONG, validateAllergy("a".repeat(61), emptyList()))
    }

    @Test
    fun allergy_inAnotherCase_isDuplicate() {
        assertEquals(AllergyError.DUPLICATE, validateAllergy("PENICILLIN", listOf("Penicillin")))
    }

    @Test
    fun allergy_withSpacesAround_isDuplicate() {
        assertEquals(AllergyError.DUPLICATE, validateAllergy("  penicillin ", listOf("Penicillin")))
    }

    @Test
    fun twentiethAllergy_isValid() {
        assertNull(validateAllergy("New", allergies(19)))
    }

    @Test
    fun twentyFirstAllergy_isTooMany() {
        assertEquals(AllergyError.TOO_MANY, validateAllergy("New", allergies(20)))
    }

    @Test
    fun fullList_stillReportsADuplicateFirst() {
        assertEquals(AllergyError.DUPLICATE, validateAllergy("Allergy 3", allergies(20)))
    }

    @Test
    fun age_isTheDifferenceInYears() {
        assertEquals(41, ageFrom(1985, today))
    }

    @Test
    fun age_doesNotDependOnTheDayOfTheYear() {
        assertEquals(41, ageFrom(1985, LocalDate.of(2026, 1, 1)))
        assertEquals(41, ageFrom(1985, LocalDate.of(2026, 12, 31)))
    }

    @Test
    fun age_ofABabyBornThisYear_isZero() {
        assertEquals(0, ageFrom(2026, today))
    }

    @Test
    fun age_isNeverNegative() {
        assertEquals(0, ageFrom(2027, today))
    }

    private fun validate(
        firstName: String = "",
        birthYear: String = "",
        height: String = "",
    ): Set<ProfileField> = validateProfile(firstName, birthYear, height, today)

    private fun allergies(count: Int): List<String> = List(count) { "Allergy $it" }
}
