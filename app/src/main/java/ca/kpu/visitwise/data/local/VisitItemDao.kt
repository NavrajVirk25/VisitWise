package ca.kpu.visitwise.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Reads and writes rows in the `visit_items` table. Room generates the implementation. */
@Dao
interface VisitItemDao {

    /** Adds [item] and returns its row ID. An item with ID 0 gets a new ID; any other keeps its own. */
    @Insert
    suspend fun insert(item: VisitItem): Long

    /** Saves changes to an existing [item], matched by its ID. */
    @Update
    suspend fun update(item: VisitItem)

    /** Deletes [item]. */
    @Delete
    suspend fun delete(item: VisitItem)

    /** Follow-ups and questions of the visit with [visitId], oldest first. */
    @Query("SELECT * FROM visit_items WHERE visitId = :visitId ORDER BY createdAt ASC")
    fun observeForVisit(visitId: Long): Flow<List<VisitItem>>

    /**
     * Questions of the visit with [visitId], or the questions that belong to no visit when
     * [visitId] is null, oldest first.
     *
     * SQL's `IS` is used instead of `=` because `visitId = NULL` is never true in SQL, while
     * `visitId IS NULL` is; for a number, `IS` works the same as `=`.
     */
    @Query(
        """
        SELECT * FROM visit_items
        WHERE type = 'QUESTION' AND visitId IS :visitId
        ORDER BY createdAt ASC, id ASC
        """
    )
    fun observeQuestionsFor(visitId: Long?): Flow<List<VisitItem>>

    /**
     * Follow-ups not yet done, from every visit. Those with a due date come first, soonest
     * first; the rest follow in the order they were added.
     */
    @Query(
        """
        SELECT * FROM visit_items
        WHERE type = 'FOLLOW_UP' AND done = 0
        ORDER BY dueDate IS NULL, dueDate ASC, createdAt ASC, id ASC
        """
    )
    fun observeOpenFollowUps(): Flow<List<VisitItem>>
}
