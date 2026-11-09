package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.local.ActiveIngredient
import ca.kpu.visitwise.data.local.DuplicateIngredient
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.local.MedicationDao
import ca.kpu.visitwise.data.local.MedicationIngredient
import ca.kpu.visitwise.data.local.MedicationIngredientDao
import kotlinx.coroutines.flow.Flow

/**
 * The one place ViewModels go to read and change medications and their ingredients.
 *
 * @param medicationDao Room access to the `medications` table.
 * @param ingredientDao Room access to the `medication_ingredients` table.
 */
class MedicationRepository(
    private val medicationDao: MedicationDao,
    private val ingredientDao: MedicationIngredientDao,
) {

    /** Medications the patient still takes, sorted by name. Emits again after every change. */
    fun observeActive(): Flow<List<Medication>> = medicationDao.observeActive()

    /** The medication with [id], active or not, or null if it no longer exists. */
    suspend fun getById(id: Long): Medication? = medicationDao.getById(id)

    /**
     * Saves a new [medication] with its [ingredients] (from Health Canada's data, or none when
     * it was typed by hand) in one transaction, and returns its row ID.
     */
    suspend fun add(medication: Medication, ingredients: List<MedicationIngredient> = emptyList()): Long =
        medicationDao.insertWithIngredients(medication, ingredients)

    /**
     * Marks [medication] as no longer taken. The row is kept, not deleted, so its dose history
     * stays available for visit preparation.
     */
    suspend fun stop(medication: Medication) {
        medicationDao.update(medication.copy(active = false))
    }

    /** Permanently deletes [medication], together with its ingredients and dose logs. */
    suspend fun delete(medication: Medication) {
        medicationDao.delete(medication)
    }

    /** The ingredients saved for the medication with [medicationId], in Health Canada's order. */
    suspend fun getIngredients(medicationId: Long): List<MedicationIngredient> =
        ingredientDao.getForMedication(medicationId)

    /** Ingredients found in more than one medication the patient still takes. */
    fun observeDuplicateIngredients(): Flow<List<DuplicateIngredient>> = ingredientDao.observeDuplicateIngredients()

    /** Every ingredient of every medication the patient still takes. */
    fun observeActiveIngredients(): Flow<List<ActiveIngredient>> = ingredientDao.observeActiveIngredients()
}
