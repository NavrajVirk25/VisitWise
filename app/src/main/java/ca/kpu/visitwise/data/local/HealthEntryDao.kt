package ca.kpu.visitwise.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** Reads and writes rows in the `health_entries` table. Room generates the implementation. */
@Dao
interface HealthEntryDao {

    /** Adds [entry] and returns its new row ID. */
    @Insert
    suspend fun insert(entry: HealthEntry): Long

    /** Saves changes to an existing [entry], matched by its ID. */
    @Update
    suspend fun update(entry: HealthEntry)

    /** Deletes [entry]. */
    @Delete
    suspend fun delete(entry: HealthEntry)

    /**
     * Entries of one [type], newest first. Entries logged in the same minute have the same time,
     * so the one saved last (the higher ID) comes first.
     */
    @Query("SELECT * FROM health_entries WHERE type = :type ORDER BY recordedAt DESC, id DESC")
    fun observeByType(type: HealthEntryType): Flow<List<HealthEntry>>

    /** Entries of every type recorded at or after [from], newest first. */
    @Query("SELECT * FROM health_entries WHERE recordedAt >= :from ORDER BY recordedAt DESC, id DESC")
    fun observeRecordedSince(from: Instant): Flow<List<HealthEntry>>
}
