package ca.kpu.visitwise.tracking

import androidx.lifecycle.SavedStateHandle
import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.repository.HealthRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Checks the form's defaults, validation, saving per type, and restoring after process death. */
class AddHealthEntryViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // 12:00:30, so the test can check the default time drops the seconds.
    private val clock = Clock.fixed(TEST_NOW.plusSeconds(30), ZoneOffset.UTC)
    private val dao = FakeHealthEntryDao()

    @Test
    fun newForm_usesPassedTypeAndNowToTheMinute() {
        val state = createViewModel(HealthEntryType.TEMPERATURE).uiState.value

        assertEquals(HealthEntryType.TEMPERATURE, state.type)
        assertEquals(LocalDate.of(2026, 11, 4), state.draft.date)
        assertEquals(LocalTime.of(12, 0), state.draft.time)
        assertEquals(HealthEntryDraft.DEFAULT_SEVERITY, state.draft.severity)
    }

    @Test
    fun missingType_fallsBackToBloodPressure() {
        val viewModel = AddHealthEntryViewModel(HealthRepository(dao), SavedStateHandle(), clock)

        assertEquals(HealthEntryType.BLOOD_PRESSURE, viewModel.uiState.value.type)
    }

    @Test
    fun saveBloodPressure_storesBothNumbers() {
        val viewModel = createViewModel(HealthEntryType.BLOOD_PRESSURE)
        viewModel.onValueChanged("128")
        viewModel.onSecondaryValueChanged("82")

        viewModel.save()

        assertTrue(viewModel.uiState.value.isSaved)
        val saved = dao.all.single()
        assertEquals(HealthEntryType.BLOOD_PRESSURE, saved.type)
        assertEquals(128.0, saved.value!!, 0.0)
        assertEquals(82.0, saved.secondaryValue!!, 0.0)
        assertNull(saved.text)
        assertEquals(TEST_NOW, saved.recordedAt)
    }

    @Test
    fun saveInvalidBloodPressure_marksFieldsAndSavesNothing() {
        val viewModel = createViewModel(HealthEntryType.BLOOD_PRESSURE)
        viewModel.onValueChanged("80")
        viewModel.onSecondaryValueChanged("90")

        viewModel.save()

        val state = viewModel.uiState.value
        assertEquals(setOf(HealthField.SECONDARY_VALUE), state.invalidFields)
        assertFalse(state.isSaved)
        assertTrue(dao.all.isEmpty())
    }

    @Test
    fun editingInvalidField_clearsOnlyItsError() {
        val viewModel = createViewModel(HealthEntryType.BLOOD_PRESSURE)
        viewModel.save()

        viewModel.onValueChanged("120")

        assertEquals(setOf(HealthField.SECONDARY_VALUE), viewModel.uiState.value.invalidFields)
    }

    @Test
    fun saveSymptom_storesTextAndSeverityOnly() {
        val viewModel = createViewModel(HealthEntryType.SYMPTOM)
        viewModel.onValueChanged("99")
        viewModel.onSymptomTextChanged("  Headache ")
        viewModel.onSeverityChanged(8)

        viewModel.save()

        val saved = dao.all.single()
        assertEquals("Headache", saved.text)
        assertEquals(8, saved.severity)
        assertNull(saved.value)
    }

    @Test
    fun futureTime_isRejected() {
        val viewModel = createViewModel(HealthEntryType.HEART_RATE)
        viewModel.onValueChanged("72")
        viewModel.onTimeChanged(LocalTime.of(12, 1))

        viewModel.save()

        assertEquals(setOf(HealthField.RECORDED_AT), viewModel.uiState.value.invalidFields)
        assertTrue(dao.all.isEmpty())
    }

    @Test
    fun pickedDateAndTime_areSaved() {
        val viewModel = createViewModel(HealthEntryType.WEIGHT)
        viewModel.onValueChanged("70,5")
        viewModel.onDateChanged(LocalDate.of(2026, 11, 1))
        viewModel.onTimeChanged(LocalTime.of(7, 15))

        viewModel.save()

        val saved = dao.all.single()
        assertEquals(70.5, saved.value!!, 0.0)
        assertEquals(LocalDate.of(2026, 11, 1).atTime(7, 15).toInstant(ZoneOffset.UTC), saved.recordedAt)
    }

    @Test
    fun saveTwice_storesOnlyOnce() {
        val viewModel = createViewModel(HealthEntryType.HEART_RATE)
        viewModel.onValueChanged("72")

        viewModel.save()
        viewModel.save()

        assertEquals(1, dao.all.size)
    }

    @Test
    fun draft_isRestoredFromSavedState() {
        val savedStateHandle = savedStateFor(HealthEntryType.SYMPTOM)
        val viewModel = AddHealthEntryViewModel(HealthRepository(dao), savedStateHandle, clock)
        viewModel.onSymptomTextChanged("Dizzy")
        viewModel.onSeverityChanged(3)

        // A new ViewModel with the same SavedStateHandle is what Android builds after it
        // closed the app in the background and the user came back.
        val restored = AddHealthEntryViewModel(HealthRepository(dao), savedStateHandle, clock).uiState.value

        assertEquals(viewModel.uiState.value.draft, restored.draft)
        assertEquals(HealthEntryType.SYMPTOM, restored.type)
    }

    private fun createViewModel(type: HealthEntryType) =
        AddHealthEntryViewModel(HealthRepository(dao), savedStateFor(type), clock)

    /** The saved state Android builds from the Intent that [AddHealthEntryActivity.newIntent] makes. */
    private fun savedStateFor(type: HealthEntryType) =
        SavedStateHandle(mapOf(AddHealthEntryViewModel.KEY_TYPE to type.name))
}
