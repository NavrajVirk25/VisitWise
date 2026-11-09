package ca.kpu.visitwise.data.local

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration

/** Checks medication writes and reads, the foreign-key cascades and the duplicate-ingredient query. */
@RunWith(AndroidJUnit4::class)
class MedicationDaoTest {

    private lateinit var database: VisitWiseDatabase
    private lateinit var medicationDao: MedicationDao
    private lateinit var ingredientDao: MedicationIngredientDao
    private lateinit var doseLogDao: DoseLogDao

    @Before
    fun createDatabase() {
        database = createInMemoryDatabase()
        medicationDao = database.medicationDao()
        ingredientDao = database.medicationIngredientDao()
        doseLogDao = database.doseLogDao()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun deletingMedication_deletesItsIngredientsAndDoseLogs() = runTest {
        val medication = testMedication("TYLENOL EXTRA STRENGTH")
        val medicationId = medicationDao.insertWithIngredients(
            medication,
            listOf(testIngredient("ACETAMINOPHEN")),
        )
        doseLogDao.insert(
            DoseLog(medicationId = medicationId, scheduledAt = TEST_NOW, status = DoseStatus.TAKEN)
        )
        val dayStart = TEST_NOW.minus(Duration.ofDays(1))
        val dayEnd = TEST_NOW.plus(Duration.ofDays(1))
        assertEquals(1, ingredientDao.observeForMedication(medicationId).first().size)
        assertEquals(1, doseLogDao.observeBetween(dayStart, dayEnd).first().size)

        medicationDao.delete(medication.copy(id = medicationId))

        assertTrue(ingredientDao.observeForMedication(medicationId).first().isEmpty())
        assertTrue(doseLogDao.observeBetween(dayStart, dayEnd).first().isEmpty())
    }

    @Test
    fun getById_findsStoppedMedication_andNullForUnknownId() = runTest {
        val id = medicationDao.insert(testMedication("METFORMIN", active = false))

        assertEquals("METFORMIN", medicationDao.getById(id)?.name)
        assertNull(medicationDao.getById(id + 1))
    }

    @Test
    fun duplicateQuery_findsAcetaminophenInTwoActiveMedications() = runTest {
        insertTylenolAndColdMedicine(coldMedicineActive = true)

        val duplicates = ingredientDao.observeDuplicateIngredients().first()

        assertEquals(1, duplicates.size)
        assertEquals("ACETAMINOPHEN", duplicates[0].baseName)
        val names = duplicates[0].medicationNames.split(MEDICATION_NAME_SEPARATOR).sorted()
        assertEquals(listOf(COLD_MEDICINE, TYLENOL), names)
    }

    @Test
    fun duplicateQuery_ignoresInactiveMedications() = runTest {
        insertTylenolAndColdMedicine(coldMedicineActive = false)

        val duplicates = ingredientDao.observeDuplicateIngredients().first()

        assertTrue(duplicates.isEmpty())
    }

    /**
     * Saves Tylenol (acetaminophen only) and a night-time cold medicine that also contains
     * acetaminophen, plus two ingredients Tylenol does not have.
     */
    private suspend fun insertTylenolAndColdMedicine(coldMedicineActive: Boolean) {
        medicationDao.insertWithIngredients(
            testMedication(TYLENOL),
            listOf(testIngredient("ACETAMINOPHEN")),
        )
        medicationDao.insertWithIngredients(
            testMedication(COLD_MEDICINE, active = coldMedicineActive),
            listOf(
                testIngredient("ACETAMINOPHEN"),
                testIngredient("DEXTROMETHORPHAN (DEXTROMETHORPHAN HYDROBROMIDE)"),
                testIngredient("DOXYLAMINE (DOXYLAMINE SUCCINATE)"),
            ),
        )
    }

    private companion object {
        const val TYLENOL = "TYLENOL EXTRA STRENGTH"
        const val COLD_MEDICINE = "NIGHTTIME COLD & FLU"
    }
}
