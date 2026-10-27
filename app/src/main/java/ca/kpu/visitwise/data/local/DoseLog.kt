package ca.kpu.visitwise.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

/** What happened to one scheduled dose. */
enum class DoseStatus {
    TAKEN,
    SKIPPED,
    MISSED,
}

/**
 * What happened to one scheduled dose of a [Medication]. Stored in the `dose_logs` table.
 *
 * @property id Row ID that Room generates when the log is first inserted (leave as 0).
 * @property medicationId The medication the dose belongs to. Deleting the medication deletes
 * its dose logs.
 * @property scheduledAt When the dose was due.
 * @property takenAt When the patient actually took it, or null if it was not taken.
 * @property status Whether the dose was taken, skipped or missed.
 */
@Entity(
    tableName = "dose_logs",
    foreignKeys = [
        ForeignKey(
            entity = Medication::class,
            parentColumns = ["id"],
            childColumns = ["medicationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    // Unique because each scheduled dose has exactly one outcome. medicationId is the first
    // column, so this index also serves the foreign key and no second index is needed.
    indices = [Index(value = ["medicationId", "scheduledAt"], unique = true)],
)
data class DoseLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicationId: Long,
    val scheduledAt: Instant,
    val takenAt: Instant? = null,
    val status: DoseStatus,
)
