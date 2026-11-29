package ca.kpu.visitwise.tracking

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.FakePreferencesDataStore
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.core.collectInBackground
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.repository.HealthRepository
import ca.kpu.visitwise.data.repository.Profile
import ca.kpu.visitwise.data.repository.ProfileRepository
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.ZoneOffset

/** Checks the type filter, flags, summary, trend chart, and delete with Undo. */
class HealthLogViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = Clock.fixed(TEST_NOW, ZoneOffset.UTC)
    private val dao = FakeHealthEntryDao()
    private val profileRepository = ProfileRepository(FakePreferencesDataStore())
    private val savedStateHandle = SavedStateHandle()
    private lateinit var viewModel: HealthLogViewModel

    // Created here, not as a field initializer, so the rule has already swapped the main
    // dispatcher that viewModelScope uses.
    @Before
    fun setUp() {
        viewModel = createViewModel()
    }

    @Test
    fun beforeFirstLoad_isLoadingOnBloodPressure() {
        val state = viewModel.uiState.value

        assertEquals(HealthEntryType.BLOOD_PRESSURE, state.selectedType)
        assertTrue(state.isLoading)
        assertFalse(state.isEmpty)
    }

    @Test
    fun noEntries_isEmptyWithEmptySummary() = runTest {
        collectInBackground(viewModel.uiState)

        val state = viewModel.uiState.value
        assertTrue(state.isEmpty)
        assertNull(state.summary!!.latest)
    }

    @Test
    fun entries_areNewestFirstWithFlagsAndSummary() = runTest {
        dao.insert(bloodPressure(120.0, 80.0, at = TEST_NOW.minus(Duration.ofDays(2))))
        dao.insert(bloodPressure(150.0, 95.0, at = TEST_NOW.minus(Duration.ofHours(1))))
        dao.insert(reading(HealthEntryType.HEART_RATE, 72.0))
        collectInBackground(viewModel.uiState)

        val state = viewModel.uiState.value
        assertEquals(listOf(150.0, 120.0), state.items.map { it.entry.value })
        assertEquals(listOf(HealthFlag.HIGH, HealthFlag.NORMAL), state.items.map { it.flag })
        val summary = state.summary!!
        assertEquals(150.0, summary.latest!!.value!!, 0.0)
        assertEquals(HealthAverage(135.0, 87.5), summary.average)
        assertEquals(2, summary.countLast7Days)
        assertEquals(1, summary.flaggedLast7Days)
    }

    @Test
    fun selectType_showsOnlyThatType() = runTest {
        dao.insert(bloodPressure(120.0, 80.0))
        dao.insert(reading(HealthEntryType.HEART_RATE, 72.0))
        collectInBackground(viewModel.uiState)

        viewModel.selectType(HealthEntryType.HEART_RATE)

        val state = viewModel.uiState.value
        assertEquals(HealthEntryType.HEART_RATE, state.selectedType)
        assertEquals(listOf(HealthEntryType.HEART_RATE), state.items.map { it.entry.type })
    }

    @Test
    fun bloodPressure_hasChartOfTheLast30Days() = runTest {
        dao.insert(bloodPressure(148.0, 92.0, at = TEST_NOW.minus(Duration.ofDays(40))))
        dao.insert(bloodPressure(140.0, 90.0, at = TEST_NOW.minus(Duration.ofDays(2))))
        dao.insert(bloodPressure(132.0, 84.0))
        collectInBackground(viewModel.uiState)

        val chart = viewModel.uiState.value.chart!!
        assertEquals(listOf(140.0, 132.0), chart.main.map { it.y })
        assertEquals(listOf(90.0, 84.0), chart.secondary.map { it.y })
        assertEquals(TrendDirection.FALLING, chart.trend!!.direction)
        assertEquals(2L, chart.trend!!.days)
    }

    @Test
    fun symptoms_haveNoChart() = runTest {
        dao.insert(symptom(5))
        viewModel.selectType(HealthEntryType.SYMPTOM)
        collectInBackground(viewModel.uiState)

        assertNull(viewModel.uiState.value.chart)
    }

    @Test
    fun selectedType_isRestoredFromSavedState() {
        viewModel.selectType(HealthEntryType.SYMPTOM)

        // A new ViewModel with the same SavedStateHandle is what Android builds after it
        // closed the app in the background and the user came back.
        assertEquals(HealthEntryType.SYMPTOM, createViewModel().uiState.value.selectedType)
    }

    @Test
    fun delete_removesEntryAndOffersUndo() = runTest {
        dao.insert(bloodPressure(120.0, 80.0))
        collectInBackground(viewModel.uiState)
        val entry = viewModel.uiState.value.items.single().entry

        viewModel.delete(entry)

        assertTrue(viewModel.uiState.value.isEmpty)
        assertEquals(entry, viewModel.uiState.value.deletedEntry)

        viewModel.deletionShown()
        assertNull(viewModel.uiState.value.deletedEntry)

        viewModel.undoDelete(entry)
        assertEquals(listOf(entry), viewModel.uiState.value.items.map { it.entry })
    }

    @Test
    fun weightWithHeight_showsBmiOfLatestWeight() = runTest {
        profileRepository.replace(Profile(heightCm = 175))
        dao.insert(reading(HealthEntryType.WEIGHT, 90.0, at = TEST_NOW.minus(Duration.ofDays(2))))
        dao.insert(reading(HealthEntryType.WEIGHT, 73.8))
        viewModel.selectType(HealthEntryType.WEIGHT)
        collectInBackground(viewModel.uiState)

        assertEquals(BmiReading(24.1, BmiCategory.NORMAL), viewModel.uiState.value.bmi)
    }

    @Test
    fun weightWithoutHeight_hasNoBmi() = runTest {
        dao.insert(reading(HealthEntryType.WEIGHT, 73.8))
        viewModel.selectType(HealthEntryType.WEIGHT)
        collectInBackground(viewModel.uiState)

        assertNull(viewModel.uiState.value.bmi)
    }

    @Test
    fun noWeightYet_hasNoBmi() = runTest {
        profileRepository.replace(Profile(heightCm = 175))
        viewModel.selectType(HealthEntryType.WEIGHT)
        collectInBackground(viewModel.uiState)

        assertNull(viewModel.uiState.value.bmi)
    }

    @Test
    fun otherTypes_haveNoBmi() = runTest {
        profileRepository.replace(Profile(heightCm = 175))
        dao.insert(reading(HealthEntryType.WEIGHT, 73.8))
        dao.insert(reading(HealthEntryType.HEART_RATE, 72.0))
        collectInBackground(viewModel.uiState)

        viewModel.selectType(HealthEntryType.HEART_RATE)

        assertNull(viewModel.uiState.value.bmi)
    }

    @Test
    fun heightSetWhileOpen_updatesBmi() = runTest {
        dao.insert(reading(HealthEntryType.WEIGHT, 73.8))
        viewModel.selectType(HealthEntryType.WEIGHT)
        collectInBackground(viewModel.uiState)

        profileRepository.replace(Profile(heightCm = 175))

        assertEquals(24.1, viewModel.uiState.value.bmi!!.value, 0.0)
    }

    @Test
    fun patientTurning19ThisYear_hasNoBmi() = runTest {
        assertNull(bmiWithBirthYear(2007))
    }

    @Test
    fun patientTurning20ThisYear_hasBmi() = runTest {
        assertEquals(BmiReading(24.1, BmiCategory.NORMAL), bmiWithBirthYear(2006))
    }

    @Test
    fun noBirthYear_hasBmi() = runTest {
        assertEquals(BmiReading(24.1, BmiCategory.NORMAL), bmiWithBirthYear(null))
    }

    /** The BMI shown on the weight summary for a patient born in [birthYear]; today is in 2026. */
    private suspend fun TestScope.bmiWithBirthYear(birthYear: Int?): BmiReading? {
        profileRepository.replace(Profile(birthYear = birthYear, heightCm = 175))
        dao.insert(reading(HealthEntryType.WEIGHT, 73.8))
        viewModel.selectType(HealthEntryType.WEIGHT)
        collectInBackground(viewModel.uiState)
        return viewModel.uiState.value.bmi
    }

    private fun createViewModel() =
        HealthLogViewModel(HealthRepository(dao), profileRepository, savedStateHandle, clock)
}
