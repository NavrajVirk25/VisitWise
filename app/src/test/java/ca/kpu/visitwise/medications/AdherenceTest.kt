package ca.kpu.visitwise.medications

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.Medication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Checks which doses count toward adherence and how the percent is rounded. */
class AdherenceTest {

    private val zone: ZoneId = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 11, 4)
    private val clock = Clock.fixed(Instant.parse("2026-11-04T12:00:00Z"), zone)
    private val now = clock.instant()

    /** Start of a 7-day window: today plus the 6 days before it. */
    private val weekStart = today.minusDays(6).atStartOfDay(zone).toInstant()

    // Started yesterday, so by noon today 3 doses are due: yesterday 08:00 and 20:00, today 08:00.
    private val metformin = testMedication("Metformin", startDate = today.minusDays(1), id = 1)

    @Test
    fun allDueDosesTaken_is100() {
        val logs = dueDoseTimes().map { take(metformin, it) }

        assertEquals(100, adherence(listOf(metformin), logs))
    }

    @Test
    fun roundsToWholePercent() {
        val logs = dueDoseTimes().take(2).map { take(metformin, it) }

        // 2 of 3 is 66.67%.
        assertEquals(67, adherence(listOf(metformin), logs))
    }

    @Test
    fun skippedDose_countsAsNotTaken() {
        val (first, second, third) = dueDoseTimes()
        val logs = listOf(
            take(metformin, first),
            take(metformin, second),
            testLog(metformin, third, DoseStatus.SKIPPED),
        )

        assertEquals(67, adherence(listOf(metformin), logs))
    }

    @Test
    fun dosesLaterToday_areNotCountedEvenIfTakenEarly() {
        val logs = dueDoseTimes().take(2).map { take(metformin, it) } +
            take(metformin, at("2026-11-04T20:00:00Z"))

        // Still 2 of the 3 due doses; tonight's dose is not due yet.
        assertEquals(67, adherence(listOf(metformin), logs))
    }

    @Test
    fun doseExactlyAtNow_isNotCountedYet() {
        assertNull(noonDoseAdherenceAt("2026-11-04T12:00:00Z"))
    }

    @Test
    fun oneMinuteBeforeGracePeriodEnds_isNotCounted() {
        assertNull(noonDoseAdherenceAt("2026-11-04T12:59:00Z"))
    }

    @Test
    fun exactlyAtEndOfGracePeriod_isNotCounted() {
        assertNull(noonDoseAdherenceAt("2026-11-04T13:00:00Z"))
    }

    @Test
    fun oneMinuteAfterGracePeriod_countsAsNotTaken() {
        assertEquals(0, noonDoseAdherenceAt("2026-11-04T13:01:00Z"))
    }

    @Test
    fun dosesBeforeCreatedAt_areNotCounted() {
        // Started yesterday on paper but added to the app at 09:00 today, so the three doses
        // before that are not counted against the patient; nothing is due yet.
        val addedToday = testMedication(
            "Metformin",
            startDate = today.minusDays(1),
            id = 1,
            createdAt = at("2026-11-04T09:00:00Z"),
        )

        assertNull(adherence(listOf(addedToday), emptyList()))
    }

    @Test
    fun medicationStartedToday_onlyCountsTodaysDueDoses() {
        val startedToday = testMedication("Metformin", startDate = today, id = 1)
        val logs = listOf(take(startedToday, at("2026-11-04T08:00:00Z")))

        assertEquals(100, adherence(listOf(startedToday), logs))
    }

    @Test
    fun nothingDueYet_isNull() {
        val startsTomorrow = testMedication("Metformin", startDate = today.plusDays(1), id = 1)

        assertNull(adherence(listOf(startsTomorrow), emptyList()))
    }

    @Test
    fun dayWithNoMedications_isNull() {
        assertNull(adherence(emptyList(), emptyList()))
    }

    @Test
    fun dosesBeforeFrom_areNotCounted() {
        // Starting at noon yesterday leaves out yesterday's 08:00 dose, which was not taken.
        val from = at("2026-11-03T12:00:00Z")
        val logs = listOf(
            take(metformin, at("2026-11-03T20:00:00Z")),
            take(metformin, at("2026-11-04T08:00:00Z")),
        )

        assertEquals(100, adherencePercent(listOf(metformin), logs, from, now, zone))
    }

    @Test
    fun perMedication_onlyCountsThatMedication() {
        val atorvastatin = testMedication("Atorvastatin", startDate = today.minusDays(1), id = 2)
        val logs = dueDoseTimes().map { take(metformin, it) }

        assertEquals(100, adherence(listOf(metformin), logs))
        assertEquals(0, adherence(listOf(atorvastatin), logs))
        // Overall: 3 of 6 due doses.
        assertEquals(50, adherence(listOf(metformin, atorvastatin), logs))
    }

    @Test
    fun timeZone_dueDosesFollowLocalDays() {
        // Tokyo is UTC+9 all year (no daylight saving), so this test cannot break when time-zone
        // rules change. 21:30 on Nov 4 in Tokyo is 12:30 UTC, after the 20:00 dose's grace period.
        val tokyo = ZoneId.of("Asia/Tokyo")
        val eveningInTokyo = at("2026-11-04T12:30:00Z")
        val tokyoWeekStart = today.minusDays(6).atStartOfDay(tokyo).toInstant()
        val startedToday = testMedication("Metformin", startDate = today, id = 1)
        // 08:00 in Tokyo is 23:00 UTC the day before.
        val logs = listOf(take(startedToday, at("2026-11-03T23:00:00Z")))

        val percent = adherencePercent(listOf(startedToday), logs, tokyoWeekStart, eveningInTokyo, tokyo)

        // 1 of 2: the 20:00 Tokyo dose (11:00 UTC) was not taken.
        assertEquals(50, percent)
    }

    private fun adherence(medications: List<Medication>, logs: List<DoseLog>): Int? =
        adherencePercent(medications, logs, weekStart, now, zone)

    /** Adherence at [nowText] for one unlogged 12:00 dose today, from a medication started today. */
    private fun noonDoseAdherenceAt(nowText: String): Int? {
        val noonOnly =
            testMedication("Metformin", startDate = today, id = 1, doseTimes = listOf(LocalTime.NOON))
        return adherencePercent(listOf(noonOnly), emptyList(), weekStart, at(nowText), zone)
    }

    /** The 3 doses of [metformin] due by noon today, earliest first. */
    private fun dueDoseTimes(): List<Instant> = listOf(
        at("2026-11-03T08:00:00Z"),
        at("2026-11-03T20:00:00Z"),
        at("2026-11-04T08:00:00Z"),
    )

    private fun take(medication: Medication, scheduledAt: Instant): DoseLog =
        testLog(medication, scheduledAt, DoseStatus.TAKEN)

    private fun at(text: String): Instant = Instant.parse(text)
}
