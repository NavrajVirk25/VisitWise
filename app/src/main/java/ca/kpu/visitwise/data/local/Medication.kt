package ca.kpu.visitwise.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.LocalTime

/**
 * A medication the patient takes or used to take. Stored in the `medications` table.
 * Its active ingredients are kept separately in [MedicationIngredient].
 *
 * @property id Row ID that Room generates when the medication is first inserted (leave as 0).
 * @property name Product name, for example "TYLENOL EXTRA STRENGTH".
 * @property din Health Canada Drug Identification Number, if the product was looked up.
 * @property strength Strength as printed on the label, for example "500 MG".
 * @property doseAmount How much is taken each time, for example 2.0 (tablets).
 * @property doseUnit Unit of [doseAmount], for example "tablet" or "mL".
 * @property dosesPerDay How many times a day the medication is taken.
 * @property doseTimes Time of day for each dose.
 * @property quantityOnHand How much the patient has left, in [doseUnit], used for the refill date.
 * @property startDate Day the patient started taking it.
 * @property active Whether the patient still takes it. Stopped medications are kept for history.
 * @property prescribedAtVisitId The visit where it was prescribed, if any. Deleting that visit
 * keeps the medication and only clears this link.
 */
@Entity(
    tableName = "medications",
    foreignKeys = [
        ForeignKey(
            entity = Visit::class,
            parentColumns = ["id"],
            childColumns = ["prescribedAtVisitId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    // Without an index, every delete of a visit would scan this whole table to clear the link.
    indices = [Index("prescribedAtVisitId")],
)
data class Medication(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val din: String? = null,
    val strength: String? = null,
    val doseAmount: Double,
    val doseUnit: String,
    val dosesPerDay: Int,
    val doseTimes: List<LocalTime>,
    val quantityOnHand: Double? = null,
    val startDate: LocalDate,
    val active: Boolean = true,
    val prescribedAtVisitId: Long? = null,
)
