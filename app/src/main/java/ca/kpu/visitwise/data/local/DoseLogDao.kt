package ca.kpu.visitwise.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** Reads and writes rows in the `dose_logs` table. Room generates the implementation. */
@Dao
interface DoseLogDao {

    /**
     * Saves [log] and returns its row ID. If the same dose (same medication and scheduled time)
     * was already logged, the old log is replaced, so the patient can change "skipped" to
     * "taken" instead of the unique index rejecting the second log.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: DoseLog): Long

    /** Deletes [log]. */
    @Delete
    suspend fun delete(log: DoseLog)

    /**
     * Dose logs scheduled from [start] (included) up to [end] (not included), earliest first.
     * Excluding [end] lets back-to-back ranges, such as one day after another, never count
     * the same dose twice.
     */
    @Query(
        """
        SELECT * FROM dose_logs
        WHERE scheduledAt >= :start AND scheduledAt < :end
        ORDER BY scheduledAt ASC
        """
    )
    fun observeBetween(start: Instant, end: Instant): Flow<List<DoseLog>>
}
