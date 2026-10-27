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

    /** Adds [item] and returns its new row ID. */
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

    /** Questions not yet answered, from any visit or none, oldest first. */
    @Query(
        """
        SELECT * FROM visit_items
        WHERE type = 'QUESTION' AND done = 0
        ORDER BY createdAt ASC
        """
    )
    fun observeOpenQuestions(): Flow<List<VisitItem>>
}
