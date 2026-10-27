package ca.kpu.visitwise.data.local

/**
 * An ingredient found in more than one active medication, which could mean the patient is
 * taking a double dose of it. Returned by [MedicationIngredientDao.observeDuplicateIngredients].
 *
 * @property baseName The shared ingredient, for example "ACETAMINOPHEN".
 * @property medicationNames Names of the medications that contain it, joined with
 * [MEDICATION_NAME_SEPARATOR], for example "NIGHTTIME COLD & FLU; TYLENOL EXTRA STRENGTH".
 */
data class DuplicateIngredient(
    val baseName: String,
    val medicationNames: String,
)

/**
 * Text placed between medication names in [DuplicateIngredient.medicationNames]. A semicolon is
 * used because product names can contain commas.
 */
const val MEDICATION_NAME_SEPARATOR = "; "
