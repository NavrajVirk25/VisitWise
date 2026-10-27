package ca.kpu.visitwise.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** Reads and writes rows in the `visits` table. Room generates the implementation. */
@Dao
interface VisitDao {

    /** Adds [visit] and returns its new row ID. */
    @Insert
    suspend fun insert(visit: Visit): Long

    /** Saves changes to an existing [visit], matched by its ID. */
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
}
