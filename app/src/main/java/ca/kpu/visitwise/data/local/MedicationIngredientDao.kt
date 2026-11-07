package ca.kpu.visitwise.data.local

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Reads rows in the `medication_ingredients` table. Ingredients are written through
 * [MedicationDao.insertWithIngredients] so they are always saved with their medication.
 */
@Dao
interface MedicationIngredientDao {

    /** Ingredients of the medication with [medicationId], in the order they were added. */
    @Query("SELECT * FROM medication_ingredients WHERE medicationId = :medicationId ORDER BY id")
    fun observeForMedication(medicationId: Long): Flow<List<MedicationIngredient>>

    /** Ingredients of the medication with [medicationId] as they are now, in the order added. */
    @Query("SELECT * FROM medication_ingredients WHERE medicationId = :medicationId ORDER BY id")
    suspend fun getForMedication(medicationId: Long): List<MedicationIngredient>

    /**
     * Every ingredient of every medication the patient still takes, with the medication's name,
     * sorted by medication name. Emits again whenever either table changes. Used to check the
     * patient's medicines against their allergies.
     */
    @Query(
        """
        SELECT m.id AS medicationId, m.name AS medicationName, i.baseName, i.fullName
        FROM medication_ingredients AS i
        INNER JOIN medications AS m ON m.id = i.medicationId
        WHERE m.active = 1
        ORDER BY m.name COLLATE NOCASE, i.id
        """
    )
    fun observeActiveIngredients(): Flow<List<ActiveIngredient>>

    /**
     * Base ingredients that appear in more than one active medication, sorted by name, each with
     * the names of those medications. Emits again whenever either table changes.
     *
     * The inner SELECT DISTINCT keeps one row per ingredient and medication. Without it, a
     * product that lists two salts of the same drug (such as two amphetamine salts) would have
     * its name repeated in the list.
     */
    @Query(
        """
        SELECT baseName, GROUP_CONCAT(name, '$MEDICATION_NAME_SEPARATOR') AS medicationNames
        FROM (
            SELECT DISTINCT i.baseName, m.id, m.name
            FROM medication_ingredients AS i
            INNER JOIN medications AS m ON m.id = i.medicationId
            WHERE m.active = 1
        )
        GROUP BY baseName
        HAVING COUNT(DISTINCT id) > 1
        ORDER BY baseName
        """
    )
    fun observeDuplicateIngredients(): Flow<List<DuplicateIngredient>>
}
