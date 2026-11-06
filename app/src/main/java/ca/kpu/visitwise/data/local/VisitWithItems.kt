package ca.kpu.visitwise.data.local

import androidx.room.Embedded
import androidx.room.Relation

/**
 * A visit together with all of its follow-ups and questions, read in one go.
 *
 * Room fills [items] by running a second query for the rows whose visitId matches the visit's
 * id; that is what @Relation means. DAO methods that return this class are marked
 * @Transaction so both queries see the same data.
 *
 * @property items The visit's follow-ups and questions, in no particular order.
 */
data class VisitWithItems(
    @Embedded val visit: Visit,
    @Relation(parentColumn = "id", entityColumn = "visitId")
    val items: List<VisitItem>,
)
