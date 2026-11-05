package ca.kpu.visitwise.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.local.TEST_NOW
import ca.kpu.visitwise.data.local.VisitWiseDatabase
import ca.kpu.visitwise.data.local.createInMemoryDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Checks [HealthRepository] against a real (in-memory) Room database. */
@RunWith(AndroidJUnit4::class)
class HealthRepositoryTest {

    private lateinit var database: VisitWiseDatabase
    private lateinit var repository: HealthRepository

    @Before
    fun createDatabase() {
        database = createInMemoryDatabase()
        repository = HealthRepository(database.healthEntryDao())
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun observeByType_onlyThatTypeNewestFirst() = runTest {
        val olderId = repository.add(heartRate(70.0, hoursAgo = 2))
        val newerId = repository.add(heartRate(80.0, hoursAgo = 1))
        repository.add(HealthEntry(type = HealthEntryType.WEIGHT, value = 70.0, recordedAt = TEST_NOW))

        val entries = repository.observeByType(HealthEntryType.HEART_RATE).first()

        assertEquals(listOf(newerId, olderId), entries.map { it.id })
    }

    @Test
    fun observeByType_sameTime_lastSavedFirst() = runTest {
        val firstId = repository.add(heartRate(70.0, hoursAgo = 1))
        val secondId = repository.add(heartRate(80.0, hoursAgo = 1))

        val entries = repository.observeByType(HealthEntryType.HEART_RATE).first()

        assertEquals(listOf(secondId, firstId), entries.map { it.id })
    }

    @Test
    fun delete_thenAddSameEntry_restoresIt() = runTest {
        val id = repository.add(heartRate(70.0, hoursAgo = 1))
        val saved = repository.observeByType(HealthEntryType.HEART_RATE).first().single()

        repository.delete(saved)
        assertTrue(repository.observeByType(HealthEntryType.HEART_RATE).first().isEmpty())

        repository.add(saved)
        assertEquals(listOf(saved), repository.observeByType(HealthEntryType.HEART_RATE).first())
        assertEquals(id, saved.id)
    }

    private fun heartRate(bpm: Double, hoursAgo: Long): HealthEntry =
        HealthEntry(
            type = HealthEntryType.HEART_RATE,
            value = bpm,
            recordedAt = TEST_NOW.minusSeconds(hoursAgo * SECONDS_PER_HOUR),
        )

    private companion object {
        const val SECONDS_PER_HOUR = 3_600L
    }
}
