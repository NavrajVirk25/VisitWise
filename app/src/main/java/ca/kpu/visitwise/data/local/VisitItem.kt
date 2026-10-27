package ca.kpu.visitwise.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate

/** Kind of to-do item attached to a visit. */
enum class VisitItemType {
    /** Something to do after a visit, such as booking a blood test. */
    FOLLOW_UP,

    /** Something to ask the doctor at a visit. */
    QUESTION,
}

/**
 * A follow-up task or a question for the doctor. Stored in the `visit_items` table.
 *
 * @property id Row ID that Room generates when the item is first inserted (leave as 0).
 * @property visitId The visit this item belongs to, or null for a question written before any
 * visit is planned. Deleting the visit deletes its items.
 * @property type Whether this is a follow-up or a question.
 * @property text What the patient needs to do or ask.
 * @property dueDate Optional day a follow-up should be done by.
 * @property done Whether the follow-up is done or the question was answered.
 * @property createdAt When this item was created.
 */
@Entity(
    tableName = "visit_items",
    foreignKeys = [
        ForeignKey(
            entity = Visit::class,
            parentColumns = ["id"],
            childColumns = ["visitId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    // Without an index, every delete of a visit would scan this whole table to find its items.
    indices = [Index("visitId")],
)
data class VisitItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val visitId: Long? = null,
    val type: VisitItemType,
    val text: String,
    val dueDate: LocalDate? = null,
    val done: Boolean = false,
    val createdAt: Instant,
)
