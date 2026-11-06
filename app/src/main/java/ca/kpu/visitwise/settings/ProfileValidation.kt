package ca.kpu.visitwise.settings

import java.time.LocalDate

/** The profile form fields that [validateProfile] can reject. */
enum class ProfileField {
    FIRST_NAME,
    BIRTH_YEAR,
    HEIGHT,
}

/** Why a new allergy was rejected. */
enum class AllergyError {
    /** Nothing but spaces was typed. */
    BLANK,

    /** Longer than [ProfileLimits.ALLERGY_MAX_LENGTH] characters. */
    TOO_LONG,

    /** Already in the list, ignoring upper and lower case. */
    DUPLICATE,

    /** The list already holds [ProfileLimits.MAX_ALLERGIES] allergies. */
    TOO_MANY,
}

/** The limits on what the profile accepts. */
object ProfileLimits {
    /** Longest first name. */
    const val FIRST_NAME_MAX_LENGTH = 50

    /** Earliest birth year; the latest is the current year. */
    const val MIN_BIRTH_YEAR = 1900

    /** Height in centimetres. A sanity limit to catch typing mistakes, not a health target. */
    val HEIGHT_CM = 50..250

    /** Longest allergy name. */
    const val ALLERGY_MAX_LENGTH = 60

    /** Most allergies the list holds. */
    const val MAX_ALLERGIES = 20
}

/**
 * Checks the profile form and returns the fields that are not valid. An empty set means the
 * input can be saved. Text is checked after trimming spaces from both ends.
 *
 * Every field is optional, so an empty field is valid and means "not set". A first name must fit
 * [ProfileLimits.FIRST_NAME_MAX_LENGTH], a birth year must be from
 * [ProfileLimits.MIN_BIRTH_YEAR] to the year of [today], and a height must be a whole number
 * inside [ProfileLimits.HEIGHT_CM].
 */
fun validateProfile(
    firstName: String,
    birthYearText: String,
    heightText: String,
    today: LocalDate,
): Set<ProfileField> {
    val invalid = mutableSetOf<ProfileField>()
    if (firstName.trim().length > ProfileLimits.FIRST_NAME_MAX_LENGTH) {
        invalid += ProfileField.FIRST_NAME
    }
    if (birthYearText.isNotBlank() && parseBirthYear(birthYearText, today) == null) {
        invalid += ProfileField.BIRTH_YEAR
    }
    val height = heightText.trim().toIntOrNull()
    if (heightText.isNotBlank() && (height == null || height !in ProfileLimits.HEIGHT_CM)) {
        invalid += ProfileField.HEIGHT
    }
    return invalid
}

/** The year in [text], or null when it is not a whole number from 1900 to the year of [today]. */
fun parseBirthYear(text: String, today: LocalDate): Int? =
    text.trim().toIntOrNull()?.takeIf { it in ProfileLimits.MIN_BIRTH_YEAR..today.year }

/**
 * Checks a new [allergy] against the [existing] list, or returns null when it can be added.
 * Text is checked after trimming spaces from both ends.
 *
 * A duplicate is reported before a full list, because "already in your list" tells the patient
 * more than "the list is full" when both are true.
 */
fun validateAllergy(allergy: String, existing: Collection<String>): AllergyError? {
    val trimmed = allergy.trim()
    return when {
        trimmed.isEmpty() -> AllergyError.BLANK
        trimmed.length > ProfileLimits.ALLERGY_MAX_LENGTH -> AllergyError.TOO_LONG
        existing.any { it.equals(trimmed, ignoreCase = true) } -> AllergyError.DUPLICATE
        existing.size >= ProfileLimits.MAX_ALLERGIES -> AllergyError.TOO_MANY
        else -> null
    }
}

/**
 * The patient's approximate age in [today]'s year, shown as "about 34".
 *
 * Only the birth year is stored, so this is one too high until the birthday has passed.
 */
fun ageFrom(birthYear: Int, today: LocalDate): Int = (today.year - birthYear).coerceAtLeast(0)
