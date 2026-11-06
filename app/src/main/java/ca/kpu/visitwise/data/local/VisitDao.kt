package ca.kpu.visitwise.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * Reads and writes rows in the `visits` table. Room generates the implementation.
 *
 * Visits are never saved with OnConflictStrategy.REPLACE: SQLite carries out a replace as a
 * delete followed by an insert, and the delete would remove the visit's items through the
 * cascading foreign key. Existing visits are changed with [update] instead.
 */
@Dao
interface VisitDao {

    /** Adds [visit] and returns its row ID. A visit with ID 0 gets a new ID; any other keeps its own. */
    @Insert
    suspend fun insert(visit: Visit): Long

    /** Adds [items]. Each must point at an existing visit (or none). */
    @Insert
    suspend fun insertItems(items: List<VisitItem>)

    /** Saves changes to an existing [visit], matched by its ID. Its items are not touched. */
    @Update
    suspend fun update(visit: Visit)

    /** Deletes [visit] and, through the foreign keys, its follow-ups and questions. */
    @Delete
    suspend fun delete(visit: Visit)

    /** All visits, newest first. Emits a new list whenever the table changes. */
    @Query("SELECT * FROM visits ORDER BY date DESC, createdAt DESC")
    fun observeAll(): Flow<List<Visit>>

    /**
     * The earliest planned visit on or after [today], or null if none is planned.
     * Emits again whenever the table changes.
     */
    @Query(
        """
        SELECT * FROM visits
        WHERE status = 'PLANNED' AND date >= :today
        ORDER BY date ASC, createdAt ASC
        LIMIT 1
        """
    )
    fun observeNextPlanned(today: LocalDate): Flow<Visit?>

    /**
     * The latest planned visit on or before [today], or null if there is none. This is the
     * visit the patient is most likely recording when they open the record form.
     */
    @Query(
        """
        SELECT * FROM visits
        WHERE status = 'PLANNED' AND date <= :today
        ORDER BY date DESC, createdAt DESC
        LIMIT 1
        """
    )
    fun observeLatestPlannedUpTo(today: LocalDate): Flow<Visit?>

    /** The most recent completed visit, or null if no visit was ever recorded. */
    @Query(
        """
        SELECT * FROM visits
        WHERE status = 'COMPLETED'
        ORDER BY date DESC, createdAt DESC
        LIMIT 1
        """
    )
    fun observeLatestCompleted(): Flow<Visit?>

    /** Completed visits with their items, newest first. */
    @Transaction
    @Query("SELECT * FROM visits WHERE status = 'COMPLETED' ORDER BY date DESC, createdAt DESC")
    fun observeCompletedWithItems(): Flow<List<VisitWithItems>>

    /** The visit with [visitId] and its items, or null once it is deleted. */
    @Transaction
    @Query("SELECT * FROM visits WHERE id = :visitId")
    fun observeWithItems(visitId: Long): Flow<VisitWithItems?>

    /** The visit with [visitId] and its items as they are now, or null if there is no such visit. */
    @Transaction
    @Query("SELECT * FROM visits WHERE id = :visitId")
    suspend fun getWithItems(visitId: Long): VisitWithItems?

    /** Moves every question that belongs to no visit onto the visit with [visitId]. */
    @Query("UPDATE visit_items SET visitId = :visitId WHERE visitId IS NULL AND type = 'QUESTION'")
    suspend fun attachUnattachedQuestions(visitId: Long)

    /** Unlinks the questions of the visit with [visitId], so deleting the visit keeps them. */
    @Query("UPDATE visit_items SET visitId = NULL WHERE visitId = :visitId AND type = 'QUESTION'")
    suspend fun detachQuestions(visitId: Long)

    /**
     * Adds [visit] together with its [items] and returns the visit's ID. The visitId in each
     * item is replaced with that ID.
     *
     * Runs as one transaction, so if any insert fails nothing is saved and the database never
     * holds a visit without its follow-ups.
     */
    @Transaction
    suspend fun insertWithItems(visit: Visit, items: List<VisitItem>): Long {
        val visitId = insert(visit)
        insertItems(items.map { it.copy(visitId = visitId) })
        return visitId
    }

    /**
     * Saves the changes to an existing [visit] and adds [newItems] to it, in one transaction.
     * The visit's existing items (such as its questions) stay as they are.
     */
    @Transaction
    suspend fun updateWithNewItems(visit: Visit, newItems: List<VisitItem>) {
        update(visit)
        insertItems(newItems.map { it.copy(visitId = visit.id) })
    }

    /**
     * Adds a planned [visit] and attaches every unattached question to it, in one transaction,
     * and returns the visit's new ID.
     */
    @Transaction
    suspend fun insertPlannedWithQuestions(visit: Visit): Long {
        val visitId = insert(visit)
        attachUnattachedQuestions(visitId)
        return visitId
    }

    /**
     * Deletes [visit] but keeps its questions, which become unattached again, in one transaction.
     * Its other items are deleted with it.
     */
    @Transaction
    suspend fun deleteKeepingQuestions(visit: Visit) {
        detachQuestions(visit.id)
        delete(visit)
    }
}
