package ca.kpu.visitwise.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.kpu.visitwise.data.local.TEST_NOW
import ca.kpu.visitwise.data.local.TEST_TODAY
import ca.kpu.visitwise.data.local.Visit
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.data.local.VisitWiseDatabase
import ca.kpu.visitwise.data.local.createInMemoryDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Checks [VisitRepository]'s transactions and cascades against a real (in-memory) Room database. */
@RunWith(AndroidJUnit4::class)
class VisitRepositoryTest {

    private lateinit var database: VisitWiseDatabase
    private lateinit var repository: VisitRepository

    @Before
    fun createDatabase() {
        database = createInMemoryDatabase()
        repository = VisitRepository(database.visitDao(), database.visitItemDao())
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun saveVisitWithItems_savesVisitAndItsFollowUps() = runTest {
        val id = repository.saveVisitWithItems(visit(VisitStatus.COMPLETED), listOf(item("Blood test"), item("Book specialist")))

        val saved = repository.getVisit(id)!!

        assertEquals(listOf("Blood test", "Book specialist"), saved.items.map { it.text })
        assertTrue(saved.items.all { it.visitId == id })
    }

    @Test
    fun saveVisitWithItems_failingItem_savesNothing() = runTest {
        val existingId = repository.saveVisitWithItems(visit(VisitStatus.COMPLETED), listOf(item("First")))
        val takenItemId = repository.getVisit(existingId)!!.items.single().id

        try {
            // The second item reuses an ID that is already taken, so its insert fails.
            repository.saveVisitWithItems(
                visit(VisitStatus.COMPLETED),
                listOf(item("New"), item("Clash").copy(id = takenItemId)),
            )
            fail("Expected the duplicate item ID to be rejected")
        } catch (expected: SQLiteConstraintException) {
            // The transaction was rolled back: no new visit and no "New" item.
        }

        assertEquals(listOf(existingId), repository.observeCompletedVisits().first().map { it.visit.id })
        assertEquals(listOf("First"), repository.getVisit(existingId)!!.items.map { it.text })
    }

    @Test
    fun completePlannedVisit_keepsItsQuestions() = runTest {
        val plannedId = repository.planVisit(visit(VisitStatus.PLANNED))
        repository.addItem(item("Can I lower my dose?", VisitItemType.QUESTION).copy(visitId = plannedId))
        val planned = repository.getVisit(plannedId)!!.visit

        repository.completePlannedVisit(planned.copy(notes = "All fine"), listOf(item("Blood test")))

        val completed = repository.getVisit(plannedId)!!
        assertEquals(VisitStatus.COMPLETED, completed.visit.status)
        assertEquals("All fine", completed.visit.notes)
        assertEquals(
            listOf(VisitItemType.QUESTION, VisitItemType.FOLLOW_UP),
            completed.items.map { it.type },
        )
    }

    @Test
    fun planVisit_attachesUnattachedQuestions_andClearingDetachesThem() = runTest {
        repository.addItem(item("Unattached question", VisitItemType.QUESTION))

        val plannedId = repository.planVisit(visit(VisitStatus.PLANNED))
        assertEquals(plannedId, repository.observeNextVisit(TEST_TODAY).first().questions.single().visitId)

        repository.clearPlannedVisit(repository.getVisit(plannedId)!!.visit)
        val next = repository.observeNextVisit(TEST_TODAY).first()
        assertNull(next.plannedVisit)
        assertNull(next.questions.single().visitId)
    }

    @Test
    fun deleteVisit_deletesItsItems() = runTest {
        val id = repository.saveVisitWithItems(visit(VisitStatus.COMPLETED), listOf(item("Blood test")))
        repository.addItem(item("A question", VisitItemType.QUESTION).copy(visitId = id))

        repository.deleteVisit(repository.getVisit(id)!!.visit)

        assertNull(repository.getVisit(id))
        assertTrue(database.visitItemDao().observeForVisit(id).first().isEmpty())
        assertTrue(repository.observeOpenFollowUps().first().isEmpty())
    }

    private fun visit(status: VisitStatus): Visit =
        Visit(status = status, date = TEST_TODAY, reason = "Check-up", createdAt = TEST_NOW)

    private fun item(text: String, type: VisitItemType = VisitItemType.FOLLOW_UP): VisitItem =
        VisitItem(type = type, text = text, createdAt = TEST_NOW)
}
