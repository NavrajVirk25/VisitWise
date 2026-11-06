package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.local.VisitItem
import ca.kpu.visitwise.medications.testLog
import ca.kpu.visitwise.medications.testMedication
import ca.kpu.visitwise.visits.completedVisit
import ca.kpu.visitwise.visits.followUp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Checks what the "Since your last visit" card counts and over which period. */
class SinceLastVisitSummaryTest {

    private val zone = ZoneOffset.UTC

    // The day of TEST_NOW (noon UTC), which every summary below is built at.
    private val today = LocalDate.of(2026, 11, 4)
    private val yesterday = today.minusDays(1)

    // Taken at 08:00 and 20:00 since long before the visit.
    private val metformin = testMedication("Metformin", startDate = today.minusDays(30), id = 1)

    @Test
    fun noVisitYet_isNull() {
        assertNull(summarize(lastVisitDate = null))
    }

    @Test
    fun daysSinceLastVisit_countsWholeDays() {
        val summary = summarize(lastVisitDate = today.minusDays(32))!!

        assertEquals(32L, summary.daysSinceLastVisit)
        assertEquals(today.minusDays(32), summary.lastVisitDate)
    }

    @Test
    fun visitToday_isZeroDays() {
        assertEquals(0L, summarize(lastVisitDate = today)!!.daysSinceLastVisit)
    }

    @Test
    fun adherence_countsOnlyDosesFromTheVisitDayOn() {
        // Due since the start of yesterday by noon today: yesterday 08:00 and 20:00, today 08:00.
        val logs = listOf(
            testLog(metformin, at("2026-11-02T08:00:00Z"), DoseStatus.TAKEN),
            testLog(metformin, at("2026-11-03T08:00:00Z"), DoseStatus.TAKEN),
            testLog(metformin, at("2026-11-03T20:00:00Z"), DoseStatus.SKIPPED),
            testLog(metformin, at("2026-11-04T08:00:00Z"), DoseStatus.TAKEN),
        )

        val summary = summarize(lastVisitDate = yesterday, medications = listOf(metformin), doseLogs = logs)!!

        // 2 of 3; the dose taken before the visit is not part of the period.
        assertEquals(67, summary.adherencePercent)
    }

    @Test
    fun noDoseDue_adherenceIsNull() {
        assertNull(summarize(lastVisitDate = yesterday)!!.adherencePercent)
    }

    @Test
    fun outOfRange_countsEachTypeSinceTheVisitOnly() {
        val sinceVisit = at("2026-11-03T09:00:00Z")
        val entries = listOf(
            bloodPressure(150.0, 95.0, at = sinceVisit),
            bloodPressure(145.0, 85.0, at = TEST_NOW),
            bloodPressure(120.0, 80.0, at = TEST_NOW),
            // High, but taken the day before the visit.
            bloodPressure(160.0, 100.0, at = at("2026-11-02T23:59:00Z")),
            symptom(severity = 9, at = sinceVisit),
            reading(HealthEntryType.HEART_RATE, 45.0, at = sinceVisit),
            reading(HealthEntryType.WEIGHT, 120.0, at = sinceVisit),
        )

        val counts = summarize(lastVisitDate = yesterday, healthEntries = entries)!!.outOfRangeCounts

        assertEquals(
            mapOf(HealthEntryType.BLOOD_PRESSURE to 2, HealthEntryType.HEART_RATE to 1, HealthEntryType.SYMPTOM to 1),
            counts,
        )
        // In the order of the types, so the card always lists them the same way.
        assertEquals(
            listOf(HealthEntryType.BLOOD_PRESSURE, HealthEntryType.HEART_RATE, HealthEntryType.SYMPTOM),
            counts.keys.toList(),
        )
    }

    @Test
    fun onlyNormalReadings_noOutOfRangeCounts() {
        val entries = listOf(bloodPressure(118.0, 76.0), reading(HealthEntryType.HEART_RATE, 70.0))

        assertTrue(summarize(lastVisitDate = yesterday, healthEntries = entries)!!.outOfRangeCounts.isEmpty())
    }

    @Test
    fun openFollowUps_arePassedThrough() {
        val followUps = listOf(followUp("Book a blood test", visitId = 1))

        assertEquals(followUps, summarize(lastVisitDate = yesterday, openFollowUps = followUps)!!.openFollowUps)
    }

    private fun summarize(
        lastVisitDate: LocalDate?,
        medications: List<Medication> = emptyList(),
        doseLogs: List<DoseLog> = emptyList(),
        healthEntries: List<HealthEntry> = emptyList(),
        openFollowUps: List<VisitItem> = emptyList(),
    ): SinceLastVisitSummary? =
        sinceLastVisitSummary(
            lastVisit = lastVisitDate?.let { completedVisit(it) },
            medications = medications,
            doseLogs = doseLogs,
            healthEntries = healthEntries,
            openFollowUps = openFollowUps,
            now = TEST_NOW,
            zone = zone,
        )

    private fun at(text: String): Instant = Instant.parse(text)
}
