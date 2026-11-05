package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks [flagFor] on each side of every threshold in [ReferenceRanges]. */
class HealthFlagTest {

    @Test
    fun bloodPressure_normalJustBelowHighThresholds() {
        assertEquals(HealthFlag.NORMAL, flagFor(bloodPressure(134.0, 84.0)))
    }

    @Test
    fun bloodPressure_highFromSystolicOrDiastolicAlone() {
        assertEquals(HealthFlag.HIGH, flagFor(bloodPressure(135.0, 70.0)))
        assertEquals(HealthFlag.HIGH, flagFor(bloodPressure(120.0, 85.0)))
    }

    @Test
    fun bloodPressure_lowFromSystolicOrDiastolicAlone() {
        assertEquals(HealthFlag.LOW, flagFor(bloodPressure(89.0, 70.0)))
        assertEquals(HealthFlag.LOW, flagFor(bloodPressure(110.0, 59.0)))
        assertEquals(HealthFlag.NORMAL, flagFor(bloodPressure(90.0, 60.0)))
    }

    @Test
    fun bloodPressure_mixedHighAndLow_countsAsHigh() {
        assertEquals(HealthFlag.HIGH, flagFor(bloodPressure(140.0, 55.0)))
    }

    @Test
    fun heartRate_limitsThemselvesAreNormal() {
        assertEquals(HealthFlag.LOW, flagFor(reading(HealthEntryType.HEART_RATE, 59.0)))
        assertEquals(HealthFlag.NORMAL, flagFor(reading(HealthEntryType.HEART_RATE, 60.0)))
        assertEquals(HealthFlag.NORMAL, flagFor(reading(HealthEntryType.HEART_RATE, 100.0)))
        assertEquals(HealthFlag.HIGH, flagFor(reading(HealthEntryType.HEART_RATE, 101.0)))
    }

    @Test
    fun bloodGlucose_limitsThemselvesAreNormal() {
        assertEquals(HealthFlag.LOW, flagFor(reading(HealthEntryType.BLOOD_GLUCOSE, 3.9)))
        assertEquals(HealthFlag.NORMAL, flagFor(reading(HealthEntryType.BLOOD_GLUCOSE, 4.0)))
        assertEquals(HealthFlag.NORMAL, flagFor(reading(HealthEntryType.BLOOD_GLUCOSE, 10.0)))
        assertEquals(HealthFlag.HIGH, flagFor(reading(HealthEntryType.BLOOD_GLUCOSE, 10.1)))
    }

    @Test
    fun temperature_feverStartsAt38() {
        assertEquals(HealthFlag.NORMAL, flagFor(reading(HealthEntryType.TEMPERATURE, 37.9)))
        assertEquals(HealthFlag.HIGH, flagFor(reading(HealthEntryType.TEMPERATURE, 38.0)))
        assertEquals(HealthFlag.NORMAL, flagFor(reading(HealthEntryType.TEMPERATURE, 35.0)))
        assertEquals(HealthFlag.LOW, flagFor(reading(HealthEntryType.TEMPERATURE, 34.9)))
    }

    @Test
    fun weight_isNeverFlagged() {
        assertEquals(HealthFlag.NORMAL, flagFor(reading(HealthEntryType.WEIGHT, 2.0)))
        assertEquals(HealthFlag.NORMAL, flagFor(reading(HealthEntryType.WEIGHT, 400.0)))
    }

    @Test
    fun symptom_severeFrom7() {
        assertEquals(HealthFlag.NORMAL, flagFor(symptom(6)))
        assertEquals(HealthFlag.SEVERE, flagFor(symptom(7)))
        assertEquals(HealthFlag.SEVERE, flagFor(symptom(10)))
    }

    @Test
    fun missingNumber_isNormal() {
        val entry = HealthEntry(type = HealthEntryType.HEART_RATE, recordedAt = TEST_NOW)

        assertEquals(HealthFlag.NORMAL, flagFor(entry))
    }
}
