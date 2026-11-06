package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitDao
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.data.local.VisitItemDao
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.local.VisitWithItems
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * The next planned visit and the questions the patient has written for it.
 *
 * @property plannedVisit The earliest planned visit from today on, or null if none is planned.
 * @property questions The planned visit's questions, or the questions that belong to no visit
 * when nothing is planned. Oldest first; includes questions already ticked as asked.
 */
data class NextVisit(
    val plannedVisit: Visit?,
    val questions: List<VisitItem>,
) {
    /** The [questions] not yet ticked as asked. */
    val openQuestions: List<VisitItem> get() = questions.filterNot { it.done }
}

/**
 * The one place ViewModels go to read and change visits and their follow-ups and questions.
 *
 * @param visitDao Room access to the `visits` table (and the visit-level transactions).
 * @param visitItemDao Room access to the `visit_items` table.
 */
class VisitRepository(
    private val visitDao: VisitDao,
    private val visitItemDao: VisitItemDao,
) {

    /** Completed visits with their items, newest first. Emits again after every change. */
    fun observeCompletedVisits(): Flow<List<VisitWithItems>> =
        visitDao.observeCompletedWithItems().map { visits -> visits.map(::sortItems) }

    /** The visit with [visitId] and its items, or null once it is deleted. */
    fun observeVisit(visitId: Long): Flow<VisitWithItems?> =
        visitDao.observeWithItems(visitId).map { it?.let(::sortItems) }

    /** The most recent completed visit, or null if no visit was ever recorded. */
    fun observeLastCompletedVisit(): Flow<Visit?> = visitDao.observeLatestCompleted()

    /** The earliest planned visit on or after [today], or null if none is planned. */
    fun observeNextPlanned(today: LocalDate): Flow<Visit?> = visitDao.observeNextPlanned(today)

    /**
     * The next planned visit with its questions. When nothing is planned, the questions are the
     * unattached ones, which [planVisit] will attach to the next visit that is planned.
     */
    // flatMapLatest is still marked experimental, though it is widely used and stable in practice.
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeNextVisit(today: LocalDate): Flow<NextVisit> =
        observeNextPlanned(today).flatMapLatest { planned ->
            // flatMapLatest stops reading the old visit's questions as soon as the plan changes.
            visitItemDao.observeQuestionsFor(planned?.id).map { questions -> NextVisit(planned, questions) }
        }

    /** Follow-ups not yet done, from every visit, soonest due first. */
    fun observeOpenFollowUps(): Flow<List<VisitItem>> = visitItemDao.observeOpenFollowUps()

    /**
     * The latest planned visit on or before [today], or null. The record form offers to
     * complete it, since the patient is most likely recording that visit.
     */
    fun observePlannedVisitToRecord(today: LocalDate): Flow<Visit?> = visitDao.observeLatestPlannedUpTo(today)

    /** The visit with [visitId] and its items as they are now, or null if it does not exist. */
    suspend fun getVisit(visitId: Long): VisitWithItems? = visitDao.getWithItems(visitId)?.let(::sortItems)

    /**
     * Saves [visit] and its [items] in one transaction and returns the visit's ID.
     *
     * A new visit (ID 0) gets a new ID. A visit that was just deleted keeps its old ID and its
     * items keep theirs, which is how Undo puts a deleted visit back exactly as it was.
     */
    suspend fun saveVisitWithItems(visit: Visit, items: List<VisitItem>): Long =
        visitDao.insertWithItems(visit, items)

    /**
     * Saves a new planned [visit] and attaches every unattached question to it, in one
     * transaction, and returns its new ID.
     */
    suspend fun planVisit(visit: Visit): Long {
        require(visit.status == VisitStatus.PLANNED) { "Only a planned visit can be planned" }
        return visitDao.insertPlannedWithQuestions(visit)
    }

    /** Saves changes to an existing [visit], such as a new date for a planned visit. */
    suspend fun updateVisit(visit: Visit) {
        visitDao.update(visit)
    }

    /**
     * Turns a planned visit into a completed one and adds [newFollowUps] to it, in one
     * transaction. [visit] carries the details from the record form; its ID must be the
     * planned visit's ID. Because the row is updated rather than replaced, the questions
     * written for the visit stay attached to it.
     */
    suspend fun completePlannedVisit(visit: Visit, newFollowUps: List<VisitItem> = emptyList()) {
        visitDao.updateWithNewItems(visit.copy(status = VisitStatus.COMPLETED), newFollowUps)
    }

    /**
     * Removes a planned [visit] that is no longer happening. Its questions are kept, unattached,
     * so they move to the next visit the patient plans.
     */
    suspend fun clearPlannedVisit(visit: Visit) {
        visitDao.deleteKeepingQuestions(visit)
    }

    /** Permanently deletes [visit] together with its follow-ups and questions. */
    suspend fun deleteVisit(visit: Visit) {
        visitDao.delete(visit)
    }

    /**
     * Saves [item] and returns its row ID. A new item has ID 0 and gets a fresh ID; an item
     * that was just deleted keeps its old ID, which is how Undo puts it back unchanged.
     */
    suspend fun addItem(item: VisitItem): Long = visitItemDao.insert(item)

    /** Saves changes to an existing [item], such as edited text. */
    suspend fun updateItem(item: VisitItem) {
        visitItemDao.update(item)
    }

    /** Ticks [item] as done (a follow-up) or asked (a question), or unticks it. */
    suspend fun setItemDone(item: VisitItem, done: Boolean) {
        visitItemDao.update(item.copy(done = done))
    }

    /** Permanently deletes [item]. */
    suspend fun deleteItem(item: VisitItem) {
        visitItemDao.delete(item)
    }

    /**
     * Puts the items in the order they were added. Room's @Relation does not promise any
     * order, and items saved together share a time, so the row ID breaks ties.
     */
    private fun sortItems(visit: VisitWithItems): VisitWithItems =
        visit.copy(items = visit.items.sortedWith(compareBy({ it.createdAt }, { it.id })))
}
