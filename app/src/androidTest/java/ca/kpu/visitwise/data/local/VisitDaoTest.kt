package ca.kpu.visitwise.data.local

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Checks the visit queries, in particular which visit counts as the next planned one. */
@RunWith(AndroidJUnit4::class)
class VisitDaoTest {

    private lateinit var database: VisitWiseDatabase
    private lateinit var visitDao: VisitDao

    @Before
    fun createDatabase() {
        database = createInMemoryDatabase()
        visitDao = database.visitDao()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun observeNextPlanned_returnsEarliestFuturePlannedVisit() = runTest {
        // A past planned visit and a completed future visit must both be skipped.
        insertVisit(VisitStatus.PLANNED, TEST_TODAY.minusDays(1), "Missed check-up")
        insertVisit(VisitStatus.COMPLETED, TEST_TODAY.plusDays(1), "Already done")
        insertVisit(VisitStatus.PLANNED, TEST_TODAY.plusDays(10), "Later visit")
        insertVisit(VisitStatus.PLANNED, TEST_TODAY.plusDays(3), "Next visit")

        val next = visitDao.observeNextPlanned(TEST_TODAY).first()

        assertEquals("Next visit", next?.reason)
    }

    @Test
    fun observeNextPlanned_includesVisitToday() = runTest {
        insertVisit(VisitStatus.PLANNED, TEST_TODAY.plusDays(2), "Later visit")
        insertVisit(VisitStatus.PLANNED, TEST_TODAY, "Today's visit")

        val next = visitDao.observeNextPlanned(TEST_TODAY).first()

        assertEquals("Today's visit", next?.reason)
    }

    @Test
    fun observeNextPlanned_isNullWhenNothingPlanned() = runTest {
        insertVisit(VisitStatus.COMPLETED, TEST_TODAY.minusDays(5), "Old visit")

        assertNull(visitDao.observeNextPlanned(TEST_TODAY).first())
    }

    private suspend fun insertVisit(status: VisitStatus, date: LocalDate, reason: String) {
        visitDao.insert(Visit(status = status, date = date, reason = reason, createdAt = TEST_NOW))
    }
}
