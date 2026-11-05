package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.DoseStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Checks the dose schedule for one day and the state of each of today's doses. */
class TodayDosesTest {

    private val zone: ZoneId = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 11, 4)
    private val clock = Clock.fixed(Instant.parse("2026-11-04T12:00:00Z"), zone)
    private val now = clock.instant()
    private val yesterday = today.minusDays(1)

    @Test
    fun scheduledDoses_areOneInstantPerDoseTime() {
        val medication = testMedication("Metformin", startDate = yesterday)

        val doses = scheduledDosesFor(medication, today, zone)

        assertEquals(listOf(utc("2026-11-04T08:00:00Z"), utc("2026-11-04T20:00:00Z")), doses)
    }

    @Test
    fun scheduledDoses_noneBeforeStartDate() {
        val medication = testMedication("Metformin", startDate = today)

        assertTrue(scheduledDosesFor(medication, yesterday, zone).isEmpty())
    }

    @Test
    fun medicationStartedToday_hasAllOfTodaysDoses() {
        val medication = testMedication("Metformin", startDate = today, id = 1)

        val doses = buildTodayDoses(listOf(medication), emptyList(), now, zone)

        // The start date is a whole day, so the morning dose counts even though it is past.
        assertEquals(listOf(DoseState.MISSED, DoseState.UPCOMING), doses.map { it.state })
    }

    @Test
    fun todayDoses_getStateFromLogOrTime() {
        val metformin = testMedication("Metformin", startDate = yesterday, id = 1)
        val atorvastatin = testMedication("Atorvastatin", startDate = yesterday, id = 2)
        val logs = listOf(
            testLog(metformin, utc("2026-11-04T08:00:00Z"), DoseStatus.TAKEN),
            testLog(atorvastatin, utc("2026-11-04T08:00:00Z"), DoseStatus.SKIPPED),
        )

        val doses = buildTodayDoses(listOf(metformin, atorvastatin), logs, now, zone)

        // Sorted by time, then by name for doses at the same time.
        assertEquals(
            listOf(
                "Atorvastatin" to DoseState.SKIPPED,
                "Metformin" to DoseState.TAKEN,
                "Atorvastatin" to DoseState.UPCOMING,
                "Metformin" to DoseState.UPCOMING,
            ),
            doses.map { it.medication.name to it.state },
        )
        assertEquals(logs[1], doses[0].log)
    }

    @Test
    fun unloggedPastDose_isMissed() {
        val medication = testMedication("Metformin", startDate = yesterday, id = 1)

        val doses = buildTodayDoses(listOf(medication), emptyList(), now, zone)

        assertEquals(DoseState.MISSED, doses.first().state)
    }

    @Test
    fun oneMinuteBeforeDoseTime_isUpcoming() {
        assertEquals(DoseState.UPCOMING, noonDoseStateAt("2026-11-04T11:59:00Z"))
    }

    @Test
    fun doseExactlyAtNow_isDue() {
        assertEquals(DoseState.DUE, noonDoseStateAt("2026-11-04T12:00:00Z"))
    }

    @Test
    fun oneMinuteBeforeGracePeriodEnds_isDue() {
        assertEquals(DoseState.DUE, noonDoseStateAt("2026-11-04T12:59:00Z"))
    }

    @Test
    fun exactlyAtEndOfGracePeriod_isStillDue() {
        assertEquals(DoseState.DUE, noonDoseStateAt("2026-11-04T13:00:00Z"))
    }

    @Test
    fun oneMinuteAfterGracePeriod_isMissed() {
        assertEquals(DoseState.MISSED, noonDoseStateAt("2026-11-04T13:01:00Z"))
    }

    @Test
    fun gracePeriod_isSixtyMinutes() {
        assertEquals(Duration.ofMinutes(60), DOSE_GRACE_PERIOD)
    }

    @Test
    fun dosesBeforeCreatedAt_areLeftOut() {
        // Added at 10:00 today, so this morning's 08:00 dose never existed in the app.
        val medication =
            testMedication("Metformin", startDate = yesterday, createdAt = utc("2026-11-04T10:00:00Z"))

        assertEquals(listOf(utc("2026-11-04T20:00:00Z")), scheduledDosesFor(medication, today, zone))
    }

    @Test
    fun doseExactlyAtCreatedAt_isKept() {
        val medication =
            testMedication("Metformin", startDate = yesterday, createdAt = utc("2026-11-04T08:00:00Z"))

        assertEquals(2, scheduledDosesFor(medication, today, zone).size)
    }

    @Test
    fun createdAtOfZero_onlyStartDateLimitsDoses() {
        // Rows from database version 1 get createdAt = 0 (1970), which is before every dose.
        val medication = testMedication("Metformin", startDate = today, createdAt = Instant.EPOCH)

        assertEquals(2, scheduledDosesFor(medication, today, zone).size)
        assertTrue(scheduledDosesFor(medication, yesterday, zone).isEmpty())
    }

    @Test
    fun logFromAnotherDay_isIgnored() {
        val medication = testMedication("Metformin", startDate = yesterday, id = 1)
        val yesterdaysLog = testLog(medication, utc("2026-11-03T08:00:00Z"), DoseStatus.TAKEN)

        val doses = buildTodayDoses(listOf(medication), listOf(yesterdaysLog), now, zone)

        assertEquals(listOf(DoseState.MISSED, DoseState.UPCOMING), doses.map { it.state })
    }

    @Test
    fun dayWithNoMedications_hasNoDoses() {
        assertTrue(buildTodayDoses(emptyList(), emptyList(), now, zone).isEmpty())
    }

    @Test
    fun timeZone_doseTimesAreLocalWallClockTimes() {
        // Tokyo is UTC+9 all year (no daylight saving), so this test cannot break when time-zone
        // rules change. 08:30 on Nov 5 in Tokyo is still Nov 4 in UTC.
        val tokyo = ZoneId.of("Asia/Tokyo")
        val morningInTokyo = utc("2026-11-04T23:30:00Z")
        val medication = testMedication("Metformin", startDate = yesterday, id = 1)

        val doses = buildTodayDoses(listOf(medication), emptyList(), morningInTokyo, tokyo)

        // Nov 5's doses, 08:00 and 20:00 Tokyo time, not Nov 4's.
        assertEquals(
            listOf(utc("2026-11-04T23:00:00Z"), utc("2026-11-05T11:00:00Z")),
            doses.map { it.scheduledAt },
        )
        // 08:00 Tokyo was 30 minutes ago, inside the grace period.
        assertEquals(listOf(DoseState.DUE, DoseState.UPCOMING), doses.map { it.state })
    }

    /** The state of an unlogged 12:00 dose today, at the time [nowText]. */
    private fun noonDoseStateAt(nowText: String): DoseState {
        val medication =
            testMedication("Metformin", startDate = yesterday, id = 1, doseTimes = listOf(LocalTime.NOON))
        return buildTodayDoses(listOf(medication), emptyList(), utc(nowText), zone).single().state
    }

    private fun utc(text: String): Instant = Instant.parse(text)
}
