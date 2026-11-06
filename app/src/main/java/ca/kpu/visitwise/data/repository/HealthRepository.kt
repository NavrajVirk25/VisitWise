package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryDao
import ca.kpu.visitwise.data.local.HealthEntryType
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * The one place ViewModels go to read and change the health log. For now it only passes calls
 * on to Room; it exists so the screens do not depend on the database directly.
 *
 * @param healthEntryDao Room access to the `health_entries` table.
 */
class HealthRepository(private val healthEntryDao: HealthEntryDao) {

    /** Entries of one [type], newest first. Emits again after every change. */
    fun observeByType(type: HealthEntryType): Flow<List<HealthEntry>> = healthEntryDao.observeByType(type)

    /** Entries of every type recorded at or after [from], newest first. Emits again after every change. */
    fun observeSince(from: Instant): Flow<List<HealthEntry>> = healthEntryDao.observeRecordedSince(from)

    /**
     * Saves [entry] and returns its row ID. A new entry has ID 0 and gets a fresh ID; an entry
     * that was just deleted keeps its old ID, which is how Undo puts it back unchanged.
     */
    suspend fun add(entry: HealthEntry): Long = healthEntryDao.insert(entry)

    /** Permanently deletes [entry]. */
    suspend fun delete(entry: HealthEntry) {
        healthEntryDao.delete(entry)
    }
}
