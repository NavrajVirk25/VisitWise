package ca.kpu.visitwise.visits

import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitDao
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.data.local.VisitItemDao
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.local.VisitWithItems
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.LocalDate

/**
 * In-memory stand-ins for Room's [VisitDao] and [VisitItemDao], so ViewModel tests run on the
 * JVM without a database. Both DAOs share the same two lists, so deleting a visit also deletes
 * its items, like the real foreign key does.
 *
 * The DAOs' transaction methods (such as insertWithItems) are not rewritten here: their code in
 * the interfaces runs on top of these simple methods.
 */
class FakeVisitTables {

    private val visits = MutableStateFlow<List<Visit>>(emptyList())
    private val items = MutableStateFlow<List<VisitItem>>(emptyList())
    private var nextVisitId = 1L
    private var nextItemId = 1L

    /** Every stored visit, for tests to inspect. */
    val allVisits: List<Visit> get() = visits.value

    /** Every stored item, for tests to inspect. */
    val allItems: List<VisitItem> get() = items.value

    /** The fake `visits` DAO. */
    val visitDao: VisitDao = FakeVisitDao()

    /** The fake `visit_items` DAO. */
    val visitItemDao: VisitItemDao = FakeVisitItemDao()

    private inner class FakeVisitDao : VisitDao {

        /** Like Room, a visit with ID 0 gets a new ID and any other visit keeps its own. */
        override suspend fun insert(visit: Visit): Long {
            val id = if (visit.id == 0L) nextVisitId++ else visit.id
            nextVisitId = maxOf(nextVisitId, id + 1)
            check(visits.value.none { it.id == id }) { "Duplicate visit ID $id" }
            visits.update { it + visit.copy(id = id) }
            return id
        }

        override suspend fun insertItems(items: List<VisitItem>) {
            items.forEach { visitItemDao.insert(it) }
        }

        override suspend fun update(visit: Visit) {
            visits.update { list -> list.map { if (it.id == visit.id) visit else it } }
        }

        /** Also deletes the visit's items, like the cascading foreign key. */
        override suspend fun delete(visit: Visit) {
            visits.update { list -> list.filterNot { it.id == visit.id } }
            items.update { list -> list.filterNot { it.visitId == visit.id } }
        }

        override fun observeAll(): Flow<List<Visit>> = visits.map { it.sortedWith(NEWEST_FIRST) }

        override fun observeNextPlanned(today: LocalDate): Flow<Visit?> =
            visits.map { list ->
                list.filter { it.status == VisitStatus.PLANNED && !it.date.isBefore(today) }
                    .sortedWith(compareBy({ it.date }, { it.createdAt }))
                    .firstOrNull()
            }

        override fun observeLatestPlannedUpTo(today: LocalDate): Flow<Visit?> =
            visits.map { list ->
                list.filter { it.status == VisitStatus.PLANNED && !it.date.isAfter(today) }
                    .sortedWith(NEWEST_FIRST)
                    .firstOrNull()
            }

        override fun observeLatestCompleted(): Flow<Visit?> =
            visits.map { list -> list.filter { it.status == VisitStatus.COMPLETED }.sortedWith(NEWEST_FIRST).firstOrNull() }

        override fun observeCompletedWithItems(): Flow<List<VisitWithItems>> =
            combine(visits, items) { visitList, itemList ->
                visitList.filter { it.status == VisitStatus.COMPLETED }
                    .sortedWith(NEWEST_FIRST)
                    .map { visit -> VisitWithItems(visit, itemList.filter { it.visitId == visit.id }) }
            }

        override fun observeWithItems(visitId: Long): Flow<VisitWithItems?> =
            combine(visits, items) { visitList, itemList -> withItems(visitId, visitList, itemList) }

        override suspend fun getWithItems(visitId: Long): VisitWithItems? = withItems(visitId, visits.value, items.value)

        override suspend fun attachUnattachedQuestions(visitId: Long) {
            items.update { list ->
                list.map { if (it.visitId == null && it.type == VisitItemType.QUESTION) it.copy(visitId = visitId) else it }
            }
        }

        override suspend fun detachQuestions(visitId: Long) {
            items.update { list ->
                list.map { if (it.visitId == visitId && it.type == VisitItemType.QUESTION) it.copy(visitId = null) else it }
            }
        }

        private fun withItems(visitId: Long, visitList: List<Visit>, itemList: List<VisitItem>): VisitWithItems? {
            val visit = visitList.find { it.id == visitId } ?: return null
            return VisitWithItems(visit, itemList.filter { it.visitId == visitId })
        }
    }

    private inner class FakeVisitItemDao : VisitItemDao {

        /** Like Room, an item with ID 0 gets a new ID; its visit must exist, like the foreign key requires. */
        override suspend fun insert(item: VisitItem): Long {
            val visitId = item.visitId
            check(visitId == null || visits.value.any { it.id == visitId }) { "No visit with ID $visitId" }
            val id = if (item.id == 0L) nextItemId++ else item.id
            nextItemId = maxOf(nextItemId, id + 1)
            check(items.value.none { it.id == id }) { "Duplicate item ID $id" }
            items.update { it + item.copy(id = id) }
            return id
        }

        override suspend fun update(item: VisitItem) {
            items.update { list -> list.map { if (it.id == item.id) item else it } }
        }

        override suspend fun delete(item: VisitItem) {
            items.update { list -> list.filterNot { it.id == item.id } }
        }

        override fun observeForVisit(visitId: Long): Flow<List<VisitItem>> =
            items.map { list -> list.filter { it.visitId == visitId }.sortedWith(OLDEST_FIRST) }

        override fun observeQuestionsFor(visitId: Long?): Flow<List<VisitItem>> =
            items.map { list ->
                list.filter { it.type == VisitItemType.QUESTION && it.visitId == visitId }.sortedWith(OLDEST_FIRST)
            }

        override fun observeOpenFollowUps(): Flow<List<VisitItem>> =
            items.map { list ->
                list.filter { it.type == VisitItemType.FOLLOW_UP && !it.done }
                    .sortedWith(compareBy<VisitItem>({ it.dueDate == null }, { it.dueDate }).then(OLDEST_FIRST))
            }
    }

    private companion object {
        val NEWEST_FIRST: Comparator<Visit> = compareByDescending<Visit> { it.date }.thenByDescending { it.createdAt }
        val OLDEST_FIRST: Comparator<VisitItem> = compareBy({ it.createdAt }, { it.id })
    }
}
