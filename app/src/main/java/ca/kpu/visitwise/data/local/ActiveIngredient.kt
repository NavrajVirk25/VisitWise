package ca.kpu.visitwise.data.local

/**
 * One ingredient of a medication the patient still takes, with that medication's name.
 * Returned by [MedicationIngredientDao.observeActiveIngredients].
 *
 * @property baseName Upper case, without the salt, for example "AMLODIPINE".
 * @property fullName As Health Canada lists it, for example "AMLODIPINE (AMLODIPINE BESYLATE)".
 */
data class ActiveIngredient(
    val medicationId: Long,
    val medicationName: String,
    val baseName: String,
    val fullName: String,
)
