package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseLogDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.Instant

/**
 * In-memory stand-in for Room's [DoseLogDao], so ViewModel tests run on the JVM without a
 * database. Like the real table, it keeps one log per medication and scheduled time.
 */
class FakeDoseLogDao : DoseLogDao {

    private val logs = MutableStateFlow<List<DoseLog>>(emptyList())
    private var nextId = 1L

    /** Every stored log, for tests to inspect. */
    val all: List<DoseLog> get() = logs.value

    /** Same as the real insert with REPLACE: a log with the same ID or the same dose is replaced. */
    override suspend fun insert(log: DoseLog): Long {
        val id = if (log.id == 0L) nextId++ else log.id
        nextId = maxOf(nextId, id + 1)
        logs.update { list ->
            list.filterNot { it.id == id || isSameDose(it, log) } + log.copy(id = id)
        }
        return id
    }

    override suspend fun delete(log: DoseLog) {
        logs.update { list -> list.filterNot { it.id == log.id } }
    }

    override fun observeBetween(start: Instant, end: Instant): Flow<List<DoseLog>> =
        logs.map { list ->
            list.filter { !it.scheduledAt.isBefore(start) && it.scheduledAt.isBefore(end) }
                .sortedBy { it.scheduledAt }
        }

    private fun isSameDose(a: DoseLog, b: DoseLog): Boolean =
        a.medicationId == b.medicationId && a.scheduledAt == b.scheduledAt
}
