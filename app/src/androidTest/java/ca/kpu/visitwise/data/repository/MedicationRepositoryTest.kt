package ca.kpu.visitwise.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.kpu.visitwise.data.local.VisitWiseDatabase
import ca.kpu.visitwise.data.local.createInMemoryDatabase
import ca.kpu.visitwise.data.local.testMedication
import ca.kpu.visitwise.reminders.FakeDoseReminderScheduler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Checks [MedicationRepository] against a real (in-memory) Room database. */
@RunWith(AndroidJUnit4::class)
class MedicationRepositoryTest {

    private lateinit var database: VisitWiseDatabase
    private lateinit var repository: MedicationRepository

    @Before
    fun createDatabase() {
        database = createInMemoryDatabase()
        repository = MedicationRepository(
            database.medicationDao(),
            database.medicationIngredientDao(),
            FakeDoseReminderScheduler(),
        )
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun add_showsInActiveList() = runTest {
        val id = repository.add(testMedication("METFORMIN"))

        val active = repository.observeActive().first()

        assertEquals(listOf(id), active.map { it.id })
    }

    @Test
    fun stop_removesFromActiveListOnly() = runTest {
        val stoppedId = repository.add(testMedication("METFORMIN"))
        val keptId = repository.add(testMedication("ATORVASTATIN"))

        repository.stop(testMedication("METFORMIN").copy(id = stoppedId))

        assertEquals(listOf(keptId), repository.observeActive().first().map { it.id })
    }

    @Test
    fun delete_removesMedication() = runTest {
        val id = repository.add(testMedication("METFORMIN"))

        repository.delete(testMedication("METFORMIN").copy(id = id))

        assertTrue(repository.observeActive().first().isEmpty())
    }
}
