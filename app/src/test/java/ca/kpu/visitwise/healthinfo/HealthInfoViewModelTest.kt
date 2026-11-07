package ca.kpu.visitwise.healthinfo

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.drugs.TestDrugs
import ca.kpu.visitwise.data.drugs.toDrugInfo
import ca.kpu.visitwise.data.remote.FakeMedlinePlusConnect
import ca.kpu.visitwise.data.remote.FakeMedlinePlusTopics
import ca.kpu.visitwise.data.remote.NetworkError
import ca.kpu.visitwise.data.repository.HealthInfoRepository
import ca.kpu.visitwise.data.repository.MedicationRepository
import ca.kpu.visitwise.medications.FakeMedicationDao
import ca.kpu.visitwise.medications.testMedication
import ca.kpu.visitwise.medications.toMedicationIngredients
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** Checks the health information screen for a medicine and for a typed word. */
class HealthInfoViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val medicationDao = FakeMedicationDao()
    private val connect = FakeMedlinePlusConnect()
    private val topics = FakeMedlinePlusTopics()

    @Test
    fun medicine_asksAboutItsIngredients_notItsBrandName() = runTest {
        val id = medicationDao.insertWithIngredients(
            testMedication("NORVASC", startDate = LocalDate.of(2026, 11, 1)),
            TestDrugs.norvasc.toDrugInfo().toMedicationIngredients(),
        )
        connect.entriesByName["amlodipine"] = listOf("Amlodipine")

        val state = createViewModel(medicineArgs(id, "NORVASC")).uiState.value

        assertEquals(listOf("amlodipine"), connect.asked)
        assertEquals(listOf("Amlodipine"), (state.lookup as HealthInfoLookup.Found).articles.map { it.title })
        assertTrue(state.isMedicine)
    }

    @Test
    fun medicineTypedByHand_triesItsName() = runTest {
        val id = medicationDao.insert(testMedication("Metformin", startDate = LocalDate.of(2026, 11, 1)))
        connect.entriesByName["metformin"] = listOf("Metformin")

        val state = createViewModel(medicineArgs(id, "Metformin")).uiState.value

        assertEquals(listOf("metformin"), connect.asked)
        assertTrue(state.lookup is HealthInfoLookup.Found)
    }

    @Test
    fun medicine_offline_showsWhy_andRetryAsksAgain() = runTest {
        val id = medicationDao.insert(testMedication("Metformin", startDate = LocalDate.of(2026, 11, 1)))
        connect.failing += "metformin"
        val viewModel = createViewModel(medicineArgs(id, "Metformin"))
        assertEquals(HealthInfoLookup.Failed(NetworkError.TIMEOUT), viewModel.uiState.value.lookup)

        connect.failing.clear()
        connect.entriesByName["metformin"] = listOf("Metformin")
        viewModel.lookUp()

        assertTrue(viewModel.uiState.value.lookup is HealthInfoLookup.Found)
    }

    @Test
    fun word_waitsForTheSearch() = runTest {
        val viewModel = createViewModel(SavedStateHandle())

        assertFalse(viewModel.uiState.value.isMedicine)
        assertEquals(HealthInfoLookup.Idle, viewModel.uiState.value.lookup)

        viewModel.lookUp()
        assertTrue(topics.asked.isEmpty())

        viewModel.onWordChanged("hypertension")
        viewModel.lookUp()

        assertEquals(listOf("hypertension"), topics.asked)
        assertEquals(HealthInfoLookup.NothingFound, viewModel.uiState.value.lookup)
    }

    private fun medicineArgs(id: Long, name: String) = SavedStateHandle(
        mapOf(HealthInfoActivity.EXTRA_MEDICATION_ID to id, HealthInfoActivity.EXTRA_MEDICATION_NAME to name),
    )

    private fun createViewModel(args: SavedStateHandle) = HealthInfoViewModel(
        HealthInfoRepository(connect, topics),
        MedicationRepository(medicationDao, medicationDao),
        args,
    )
}
