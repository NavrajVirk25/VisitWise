package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import java.time.Instant

/** Fixed point in time so test results never depend on when the tests run. */
val TEST_NOW: Instant = Instant.parse("2026-11-04T12:00:00Z")

/** A blood pressure reading of [systolic]/[diastolic] taken at [at]. */
fun bloodPressure(systolic: Double, diastolic: Double, at: Instant = TEST_NOW): HealthEntry =
    HealthEntry(type = HealthEntryType.BLOOD_PRESSURE, value = systolic, secondaryValue = diastolic, recordedAt = at)

/** A one-number reading of [type] taken at [at]. */
fun reading(type: HealthEntryType, value: Double, at: Instant = TEST_NOW): HealthEntry =
    HealthEntry(type = type, value = value, recordedAt = at)

/** A symptom of [severity] out of 10 noted at [at]. */
fun symptom(severity: Int, text: String = "Headache", at: Instant = TEST_NOW): HealthEntry =
    HealthEntry(type = HealthEntryType.SYMPTOM, text = text, severity = severity, recordedAt = at)
