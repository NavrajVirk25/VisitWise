package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryDao
import ca.kpu.visitwise.data.local.HealthEntryType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.Instant

/**
 * In-memory stand-in for Room's [HealthEntryDao], so ViewModel tests run on the JVM without a
 * database. It behaves like the real DAO for the calls the health screens make.
 */
class FakeHealthEntryDao : HealthEntryDao {

    private val entries = MutableStateFlow<List<HealthEntry>>(emptyList())
    private var nextId = 1L

    /** Every stored entry, for tests to inspect. */
    val all: List<HealthEntry> get() = entries.value

    /** Like Room, an entry with ID 0 gets a new ID and any other entry keeps its own. */
    override suspend fun insert(entry: HealthEntry): Long {
        val id = if (entry.id == 0L) nextId++ else entry.id
        nextId = maxOf(nextId, id + 1)
        entries.update { it + entry.copy(id = id) }
        return id
    }

    override suspend fun update(entry: HealthEntry) {
        entries.update { list -> list.map { if (it.id == entry.id) entry else it } }
    }

    override suspend fun delete(entry: HealthEntry) {
        entries.update { list -> list.filterNot { it.id == entry.id } }
    }

    override fun observeByType(type: HealthEntryType): Flow<List<HealthEntry>> =
        entries.map { list -> list.filter { it.type == type }.sortedWith(NEWEST_FIRST) }

    override fun observeRecordedSince(from: Instant): Flow<List<HealthEntry>> =
        entries.map { list -> list.filter { !it.recordedAt.isBefore(from) }.sortedWith(NEWEST_FIRST) }

    private companion object {
        /** Same order as the real queries: newest first, and the later-saved entry first on a tie. */
        val NEWEST_FIRST: Comparator<HealthEntry> =
            compareByDescending<HealthEntry> { it.recordedAt }.thenByDescending { it.id }
    }
}
