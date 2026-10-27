package ca.kpu.visitwise.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One active ingredient of a [Medication]. Stored in the `medication_ingredients` table.
 *
 * @property id Row ID that Room generates when the ingredient is first inserted (leave as 0).
 * @property medicationId The medication this ingredient belongs to. Deleting the medication
 * deletes its ingredients.
 * @property baseName Ingredient name in upper case with the salt form removed, for example
 * "AMLODIPINE". Made with [ca.kpu.visitwise.medications.baseIngredientName].
 * @property fullName Ingredient name exactly as Health Canada lists it, for example
 * "AMLODIPINE (AMLODIPINE BESYLATE)".
 * @property strength Amount of this ingredient, for example "5 MG".
 */
@Entity(
    tableName = "medication_ingredients",
    foreignKeys = [
        ForeignKey(
            entity = Medication::class,
            parentColumns = ["id"],
            childColumns = ["medicationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        // Lets a medication delete find its ingredients without scanning the whole table.
        Index("medicationId"),
        // The duplicate-ingredient check groups rows by base name.
        Index("baseName"),
    ],
)
data class MedicationIngredient(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicationId: Long,
    val baseName: String,
    val fullName: String,
    val strength: String? = null,
)
