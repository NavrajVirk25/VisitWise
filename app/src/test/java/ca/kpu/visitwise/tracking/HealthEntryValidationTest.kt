package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.data.local.HealthEntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Checks each rule of [validateHealthEntry] on its own. */
class HealthEntryValidationTest {

    @Test
    fun validBloodPressure_hasNoErrors() {
        assertTrue(validate(HealthEntryType.BLOOD_PRESSURE, value = "120", secondary = "80").isEmpty())
    }

    @Test
    fun bloodPressure_limitsAreIncluded() {
        assertTrue(validate(HealthEntryType.BLOOD_PRESSURE, value = "50", secondary = "30").isEmpty())
        assertTrue(validate(HealthEntryType.BLOOD_PRESSURE, value = "260", secondary = "160").isEmpty())
    }

    @Test
    fun bloodPressure_outsideLimits_marksEachField() {
        assertEquals(
            setOf(HealthField.VALUE, HealthField.SECONDARY_VALUE),
            validate(HealthEntryType.BLOOD_PRESSURE, value = "261", secondary = "29"),
        )
    }

    @Test
    fun bloodPressure_diastolicNotBelowSystolic_marksDiastolic() {
        assertEquals(
            setOf(HealthField.SECONDARY_VALUE),
            validate(HealthEntryType.BLOOD_PRESSURE, value = "80", secondary = "80"),
        )
    }

    @Test
    fun bloodPressure_missingNumbers_areInvalid() {
        assertEquals(
            setOf(HealthField.VALUE, HealthField.SECONDARY_VALUE),
            validate(HealthEntryType.BLOOD_PRESSURE, value = "", secondary = "abc"),
        )
    }

    @Test
    fun heartRate_limits() {
        assertTrue(validate(HealthEntryType.HEART_RATE, value = "25").isEmpty())
        assertTrue(validate(HealthEntryType.HEART_RATE, value = "250").isEmpty())
        assertEquals(setOf(HealthField.VALUE), validate(HealthEntryType.HEART_RATE, value = "24"))
        assertEquals(setOf(HealthField.VALUE), validate(HealthEntryType.HEART_RATE, value = "251"))
    }

    @Test
    fun weight_limits() {
        assertTrue(validate(HealthEntryType.WEIGHT, value = "70,5").isEmpty())
        assertEquals(setOf(HealthField.VALUE), validate(HealthEntryType.WEIGHT, value = "1.9"))
        assertEquals(setOf(HealthField.VALUE), validate(HealthEntryType.WEIGHT, value = "400.1"))
    }

    @Test
    fun bloodGlucose_limits() {
        assertTrue(validate(HealthEntryType.BLOOD_GLUCOSE, value = "1.0").isEmpty())
        assertTrue(validate(HealthEntryType.BLOOD_GLUCOSE, value = "40.0").isEmpty())
        assertEquals(setOf(HealthField.VALUE), validate(HealthEntryType.BLOOD_GLUCOSE, value = "0.9"))
        assertEquals(setOf(HealthField.VALUE), validate(HealthEntryType.BLOOD_GLUCOSE, value = "40.1"))
    }

    @Test
    fun temperature_limits() {
        assertTrue(validate(HealthEntryType.TEMPERATURE, value = "30").isEmpty())
        assertTrue(validate(HealthEntryType.TEMPERATURE, value = "45").isEmpty())
        assertEquals(setOf(HealthField.VALUE), validate(HealthEntryType.TEMPERATURE, value = "29.9"))
        // Fahrenheit typed by mistake.
        assertEquals(setOf(HealthField.VALUE), validate(HealthEntryType.TEMPERATURE, value = "98.6"))
    }

    @Test
    fun symptom_needsTextAndSeverityInRange() {
        assertTrue(validate(HealthEntryType.SYMPTOM, symptomText = "Headache", severity = 1).isEmpty())
        assertTrue(validate(HealthEntryType.SYMPTOM, symptomText = "Headache", severity = 10).isEmpty())
        assertEquals(
            setOf(HealthField.SYMPTOM_TEXT, HealthField.SEVERITY),
            validate(HealthEntryType.SYMPTOM, symptomText = "  ", severity = 11),
        )
        assertEquals(setOf(HealthField.SEVERITY), validate(HealthEntryType.SYMPTOM, symptomText = "Cough", severity = 0))
        assertEquals(setOf(HealthField.SEVERITY), validate(HealthEntryType.SYMPTOM, symptomText = "Cough", severity = null))
    }

    @Test
    fun symptom_ignoresNumberFields() {
        assertTrue(validate(HealthEntryType.SYMPTOM, value = "", symptomText = "Cough", severity = 3).isEmpty())
    }

    @Test
    fun recordedAt_nowIsAllowedButFutureIsNot() {
        assertTrue(validate(HealthEntryType.HEART_RATE, value = "70", recordedAt = TEST_NOW).isEmpty())
        assertEquals(
            setOf(HealthField.RECORDED_AT),
            validate(HealthEntryType.HEART_RATE, value = "70", recordedAt = TEST_NOW.plusSeconds(60)),
        )
    }

    /** Calls [validateHealthEntry] with valid values except the ones a test changes. */
    private fun validate(
        type: HealthEntryType,
        value: String = "",
        secondary: String = "",
        symptomText: String = "",
        severity: Int? = null,
        recordedAt: Instant = TEST_NOW.minusSeconds(60),
    ): Set<HealthField> =
        validateHealthEntry(type, value, secondary, symptomText, severity, recordedAt, now = TEST_NOW)
}
