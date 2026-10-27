package ca.kpu.visitwise.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate

/** Whether a visit is still coming up or has already happened. */
enum class VisitStatus {
    PLANNED,
    COMPLETED,
}

/**
 * One doctor's visit, either planned or completed. Stored in the `visits` table.
 *
 * @property id Row ID that Room generates when the visit is first inserted (leave as 0).
 * @property status Whether the visit is planned or completed.
 * @property date Day of the visit.
 * @property reason Why the patient is seeing the doctor, in their own words.
 * @property doctorName Optional doctor's name. It is personal information, so it must never be
 * sent to the AI.
 * @property transcript Text of the recorded conversation, if one was made.
 * @property summaryJson The AI summary as the JSON text the API returned, parsed when shown.
 * @property notes The patient's own typed notes.
 * @property createdAt When this record was created.
 */
@Entity(tableName = "visits")
data class Visit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val status: VisitStatus,
    val date: LocalDate,
    val reason: String,
    val doctorName: String? = null,
    val transcript: String? = null,
    val summaryJson: String? = null,
    val notes: String? = null,
    val createdAt: Instant,
)
