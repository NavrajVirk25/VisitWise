package ca.kpu.visitwise.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Reads and writes rows in the `medications` table. Room generates the implementation. */
@Dao
interface MedicationDao {

    /** Adds [medication] and returns its new row ID. */
    @Insert
    suspend fun insert(medication: Medication): Long

    /** Adds [ingredients]. Each must already point at an existing medication. */
    @Insert
    suspend fun insertIngredients(ingredients: List<MedicationIngredient>)

    /** Saves changes to an existing [medication], matched by its ID. */
    @Update
    suspend fun update(medication: Medication)

    /** Deletes [medication] and, through the foreign keys, its ingredients and dose logs. */
    @Delete
    suspend fun delete(medication: Medication)

    /** The medication with [id], active or not, or null if there is none. */
    @Query("SELECT * FROM medications WHERE id = :id")
    suspend fun getById(id: Long): Medication?

    /** Medications the patient still takes, sorted by name ignoring case. */
    @Query("SELECT * FROM medications WHERE active = 1 ORDER BY name COLLATE NOCASE")
    fun observeActive(): Flow<List<Medication>>

    /**
     * Adds [medication] together with its [ingredients] and returns the medication's new ID.
     * The medicationId in each ingredient is replaced with that new ID.
     *
     * Runs as one transaction, so if any insert fails nothing is saved and the database never
     * holds a medication without its ingredients.
     */
    @Transaction
    suspend fun insertWithIngredients(
        medication: Medication,
        ingredients: List<MedicationIngredient>,
    ): Long {
        val medicationId = insert(medication)
        insertIngredients(ingredients.map { it.copy(medicationId = medicationId) })
        return medicationId
    }
}
