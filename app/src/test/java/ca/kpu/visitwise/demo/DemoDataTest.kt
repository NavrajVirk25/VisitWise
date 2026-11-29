package ca.kpu.visitwise.demo

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.data.local.VisitItemType
import ca.kpu.visitwise.data.local.VisitStatus
import ca.kpu.visitwise.medications.DoseState
import ca.kpu.visitwise.medications.adherencePercent
import ca.kpu.visitwise.medications.buildTodayDoses
import ca.kpu.visitwise.medications.needsRefillSoon
import ca.kpu.visitwise.medications.refillDate
import ca.kpu.visitwise.medications.scheduledDosesFor
import ca.kpu.visitwise.tracking.BmiCategory
import ca.kpu.visitwise.tracking.HealthFlag
import ca.kpu.visitwise.tracking.TrendDirection
import ca.kpu.visitwise.tracking.bmiReading
import ca.kpu.visitwise.tracking.flagFor
import ca.kpu.visitwise.tracking.sinceLastVisitSummary
import ca.kpu.visitwise.tracking.trendChart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Checks that the demo patient shows what the demo needs on each screen. The zone is Vancouver
 * and the day is Nov 5, 2026, so the data crosses the Nov 1 clock change.
 */
class DemoDataTest {

    private val zone = ZoneId.of("America/Vancouver")
    private val today = LocalDate.of(2026, 11, 5)

    // 07:00 is before any dose of today is past due, so these logs are only the days before today.
    private val now = today.atTime(7, 0).atZone(zone).toInstant()
    private val demo = buildDemoData(Clock.fixed(now, zone))
    private val medications = demo.medications.map { it.medication }

    @Test
    fun sameClock_givesTheSameData() {
        assertEquals(demo, buildDemoData(Clock.fixed(now, zone)))
    }

    @Test
    fun profile_isJordan() {
        val profile = demo.profile
        assertEquals("Jordan", profile.firstName)
        assertEquals(1985, profile.birthYear)
        assertEquals(175, profile.heightCm)
        assertEquals(listOf("Penicillin"), profile.allergies.toList())
    }

    @Test
    fun medications_haveTheirDosesAndStartDates() {
        val norvasc = medication("NORVASC")
        assertEquals("5 mg", norvasc.strength)
        assertEquals(1.0, norvasc.doseAmount, 0.0)
        assertEquals(listOf(LocalTime.of(8, 0)), norvasc.doseTimes)
        assertEquals(today.minusDays(21), norvasc.startDate)

        val coldAndFlu = medication("NIGHTTIME COLD & FLU")
        assertEquals("325 mg", coldAndFlu.strength)
        assertEquals(2.0, coldAndFlu.doseAmount, 0.0)
        assertEquals(1, coldAndFlu.dosesPerDay)
        assertEquals(listOf(LocalTime.of(21, 0)), coldAndFlu.doseTimes)
        assertEquals(16.0, coldAndFlu.quantityOnHand!!, 0.0)
        assertEquals(today.minusDays(5), coldAndFlu.startDate)

        val tylenol = medication("TYLENOL EXTRA STRENGTH")
        assertEquals("500 mg", tylenol.strength)
        assertEquals(2.0, tylenol.doseAmount, 0.0)
        assertEquals(2, tylenol.dosesPerDay)
        assertEquals(listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)), tylenol.doseTimes)
        assertEquals(30.0, tylenol.quantityOnHand!!, 0.0)
        assertEquals(today.minusDays(7), tylenol.startDate)
    }

    @Test
    fun ingredients_haveTheirBaseNames() {
        val baseNames = demo.medications.associate { (medication, ingredients) ->
            medication.name to ingredients.map { it.baseName }
        }
        assertEquals(
            mapOf(
                "NORVASC" to listOf("AMLODIPINE"),
                "NIGHTTIME COLD & FLU" to listOf(
                    "ACETAMINOPHEN",
                    "DEXTROMETHORPHAN HYDROBROMIDE",
                    "DOXYLAMINE SUCCINATE",
                ),
                "TYLENOL EXTRA STRENGTH" to listOf("ACETAMINOPHEN"),
            ),
            baseNames,
        )
    }

    @Test
    fun norvasc_showsTheRefillAlert() {
        val refillBy = refillDate(medication("NORVASC"), today)!!

        assertTrue(needsRefillSoon(refillBy, today))
    }

    @Test
    fun tylenol_showsTheRefillAlert() {
        val refillBy = refillDate(medication("TYLENOL EXTRA STRENGTH"), today)!!

        assertTrue(needsRefillSoon(refillBy, today))
    }

    @Test
    fun coldAndFlu_lasts8DaysSoHasNoRefillAlert() {
        val refillBy = refillDate(medication("NIGHTTIME COLD & FLU"), today)!!

        assertEquals(today.plusDays(8), refillBy)
        assertFalse(needsRefillSoon(refillBy, today))
    }

    @Test
    fun doseLogs_cover14DaysOfNorvasc7OfTylenolAnd5OfColdAndFlu() {
        val logsByMedication = demo.doseLogs.groupingBy { it.medicationId }.eachCount()

        assertEquals(14, logsByMedication[medication("NORVASC").id])
        assertEquals(14, logsByMedication[medication("TYLENOL EXTRA STRENGTH").id])
        assertEquals(5, logsByMedication[medication("NIGHTTIME COLD & FLU").id])
    }

    @Test
    fun doseLogs_includeTakenSkippedAndMissed() {
        val counts = demo.doseLogs.groupingBy { it.status }.eachCount()

        assertEquals(28, counts[DoseStatus.TAKEN])
        assertEquals(1, counts[DoseStatus.SKIPPED])
        assertEquals(4, counts[DoseStatus.MISSED])
    }

    @Test
    fun adherence_overThe14Days_isAbout85Percent() {
        val from = today.minusDays(14).atStartOfDay(zone).toInstant()
        // At midnight, so today's doses are not due yet and only the logged days count.
        val midnight = today.atStartOfDay(zone).toInstant()

        assertEquals(85, adherencePercent(medications, demo.doseLogs, from, midnight, zone))
    }

    @Test
    fun adherenceThisWeek_isAbout85PercentForEveryMedication() {
        val from = today.minusDays(6).atStartOfDay(zone).toInstant()
        val midnight = today.atStartOfDay(zone).toInstant()

        medications.forEach { medication ->
            val percent = adherencePercent(listOf(medication), demo.doseLogs, from, midnight, zone)!!
            assertTrue("${medication.name} is at $percent%", percent in 80..90)
        }
    }

    @Test
    fun onlyTakenDoses_haveATakenTime() {
        demo.doseLogs.forEach { log ->
            assertEquals(log.status == DoseStatus.TAKEN, log.takenAt != null)
        }
    }

    @Test
    fun everyLog_landsOnAScheduledDoseEvenAcrossTheClockChange() {
        val scheduled = medications.flatMap { medication ->
            (1L..14L).flatMap { daysAgo ->
                scheduledDosesFor(medication, today.minusDays(daysAgo), zone).map { medication.id to it }
            }
        }.toSet()

        assertEquals(scheduled, demo.doseLogs.map { it.medicationId to it.scheduledAt }.toSet())
    }

    @Test
    fun at7am_nothingIsLoggedTodayAndTheWeekIsInRange() {
        assertDemoAt(
            LocalTime.of(7, 0),
            listOf(DoseState.UPCOMING, DoseState.UPCOMING, DoseState.UPCOMING, DoseState.UPCOMING),
        )
    }

    @Test
    fun at1pm_theMorningDosesAreTakenAndTheWeekIsInRange() {
        assertDemoAt(
            LocalTime.of(13, 0),
            listOf(DoseState.TAKEN, DoseState.TAKEN, DoseState.UPCOMING, DoseState.UPCOMING),
        )
    }

    @Test
    fun at8Thirty_theDoseStillDueIsLeftToMarkAndTheWeekIsInRange() {
        assertDemoAt(
            LocalTime.of(20, 30),
            listOf(DoseState.TAKEN, DoseState.TAKEN, DoseState.DUE, DoseState.UPCOMING),
        )
    }

    @Test
    fun afterTheLastGracePeriod_everyDoseIsTakenAndTheWeekIsInRange() {
        assertDemoAt(
            LocalTime.of(22, 30),
            listOf(DoseState.TAKEN, DoseState.TAKEN, DoseState.TAKEN, DoseState.TAKEN),
        )
    }

    @Test
    fun atTheExactEndOfTheGracePeriod_theDoseIsStillDue() {
        assertDemoAt(
            LocalTime.of(9, 0),
            listOf(DoseState.DUE, DoseState.DUE, DoseState.UPCOMING, DoseState.UPCOMING),
        )
    }

    @Test
    fun todaysDoses_areTaken5MinutesAfterTheyWereDue() {
        val logs = logsOfToday(buildDemoAt(LocalTime.of(13, 0)))

        assertEquals(2, logs.size)
        logs.forEach { log ->
            assertEquals(DoseStatus.TAKEN, log.status)
            assertEquals(log.scheduledAt.plus(Duration.ofMinutes(5)), log.takenAt)
        }
    }

    @Test
    fun todaysDoses_doNotChangeThePatternOfTheDaysBefore() {
        val startOfToday = today.atStartOfDay(zone).toInstant()
        val earlierLogs = buildDemoAt(LocalTime.of(22, 30)).doseLogs.filter { it.scheduledAt.isBefore(startOfToday) }

        assertEquals(demo.doseLogs, earlierLogs)
    }

    @Test
    fun adherenceSinceLastVisit_isNotLoweredByDaysBeforeTheLogsStart() {
        val completedVisit = demo.visits.first { it.visit.status == VisitStatus.COMPLETED }.visit
        val midnight = today.atStartOfDay(zone).toInstant()

        val summary = sinceLastVisitSummary(
            lastVisit = completedVisit,
            medications = medications,
            doseLogs = demo.doseLogs,
            healthEntries = demo.healthEntries,
            openFollowUps = emptyList(),
            now = midnight,
            zone = zone,
        )

        assertEquals(85, summary!!.adherencePercent)
    }

    @Test
    fun bloodPressure_trendsDownFromAboveTheRange() {
        val readings = entries(HealthEntryType.BLOOD_PRESSURE)

        assertEquals(14, readings.size)
        assertEquals(148.0 to 92.0, readings.first().value to readings.first().secondaryValue)
        assertEquals(132.0 to 84.0, readings.last().value to readings.last().secondaryValue)
        assertEquals(HealthFlag.HIGH, flagFor(readings.first()))
        assertEquals(HealthFlag.NORMAL, flagFor(readings.last()))
    }

    @Test
    fun bloodPressureChart_fallsOver13Days() {
        val chart = trendChart(demo.healthEntries, HealthEntryType.BLOOD_PRESSURE, now, zone)!!

        assertEquals(14, chart.main.size)
        assertEquals(TrendDirection.FALLING, chart.trend!!.direction)
        assertEquals(13L, chart.trend!!.days)
    }

    @Test
    fun heartRate_staysAround72() {
        val readings = entries(HealthEntryType.HEART_RATE).map { it.value!! }

        assertEquals(72.0, readings.average(), 1.0)
    }

    @Test
    fun weight_goesFrom78To77Point2() {
        val readings = entries(HealthEntryType.WEIGHT).map { it.value!! }

        assertEquals(78.0, readings.first(), 0.0)
        assertEquals(77.2, readings.last(), 0.0)
    }

    @Test
    fun latestWeight_givesAnOverweightBmi() {
        val latest = entries(HealthEntryType.WEIGHT).last().value!!

        assertEquals(BmiCategory.OVERWEIGHT, bmiReading(latest, demo.profile.heightCm!!).category)
    }

    @Test
    fun glucose_isOneReadingOf6Point1() {
        assertEquals(listOf(6.1), entries(HealthEntryType.BLOOD_GLUCOSE).map { it.value })
    }

    @Test
    fun kneePain_easesFromSeverity6To4() {
        val symptoms = entries(HealthEntryType.SYMPTOM)

        assertEquals(listOf("right knee pain", "right knee pain"), symptoms.map { it.text })
        assertEquals(listOf(6, 4), symptoms.map { it.severity })
    }

    @Test
    fun completedVisit_hasOneDoneAndOneOpenFollowUp() {
        val (visit, items) = demo.visits.single { it.visit.status == VisitStatus.COMPLETED }

        assertEquals(today.minusDays(21), visit.date)
        assertEquals("High blood pressure and knee pain", visit.reason)
        assertEquals("Dr. Morgan", visit.doctorName)
        assertTrue(visit.notes!!.startsWith("BP was 148/92 at the clinic"))
        assertTrue(visit.notes!!.endsWith("Come back in 4 weeks with my readings."))
        assertEquals(
            listOf("Check blood pressure every morning" to true, "Blood test before next visit" to false),
            items.map { it.text to it.done },
        )
        assertTrue(items.all { it.type == VisitItemType.FOLLOW_UP })
    }

    @Test
    fun plannedVisit_hasThreeOpenQuestions() {
        val (visit, items) = demo.visits.single { it.visit.status == VisitStatus.PLANNED }

        assertEquals(today.plusDays(7), visit.date)
        assertEquals("Blood pressure follow-up", visit.reason)
        assertEquals(
            listOf(
                "Is my blood pressure now in a good range?",
                "Can I keep taking Tylenol for my knee?",
                "When should I get the blood test?",
            ),
            items.map { it.text },
        )
        assertTrue(items.all { it.type == VisitItemType.QUESTION && !it.done })
    }

    @Test
    fun plannedVisit_is4WeeksAfterTheCompletedOne() {
        val completed = demo.visits.single { it.visit.status == VisitStatus.COMPLETED }.visit.date
        val planned = demo.visits.single { it.visit.status == VisitStatus.PLANNED }.visit.date

        assertEquals(completed.plusWeeks(4), planned)
    }

    @Test
    fun loadedJustAfterMidnight_nothingIsInTheFuture() {
        assertNothingIsInTheFutureAt(LocalTime.of(0, 1))
    }

    @Test
    fun loadedJustAfterAGracePeriod_nothingIsInTheFuture() {
        assertNothingIsInTheFutureAt(LocalTime.of(9, 1))
    }

    private fun assertNothingIsInTheFutureAt(time: LocalTime) {
        val loadedAt = instantAt(time)
        val data = buildDemoAt(time)

        val times: List<Instant> = data.healthEntries.map { it.recordedAt } +
            data.doseLogs.map { it.scheduledAt } +
            data.doseLogs.mapNotNull { it.takenAt } +
            data.medications.map { it.medication.createdAt } +
            data.visits.map { it.visit.createdAt } +
            data.visits.flatMap { visit -> visit.items.map { it.createdAt } }

        assertTrue(times.none { it.isAfter(loadedAt) })
    }

    /**
     * Checks the demo loaded at [time]: today's doses have [expectedStates] in time order, which
     * also proves none is missed, and the last 7 days stay near 85% for each medication and overall.
     */
    private fun assertDemoAt(time: LocalTime, expectedStates: List<DoseState>) {
        val at = instantAt(time)
        val data = buildDemoAt(time)
        val allMedications = data.medications.map { it.medication }

        val states = buildTodayDoses(allMedications, data.doseLogs, at, zone).map { it.state }
        assertEquals(expectedStates, states)
        assertFalse(DoseState.MISSED in states)

        val weekStart = today.minusDays(6).atStartOfDay(zone).toInstant()
        val overall = adherencePercent(allMedications, data.doseLogs, weekStart, at, zone)!!
        assertTrue("Overall is at $overall%", overall in 80..90)
        allMedications.forEach { medication ->
            val percent = adherencePercent(listOf(medication), data.doseLogs, weekStart, at, zone)!!
            assertTrue("${medication.name} is at $percent%", percent in 80..90)
        }
    }

    private fun buildDemoAt(time: LocalTime): DemoData = buildDemoData(Clock.fixed(instantAt(time), zone))

    private fun instantAt(time: LocalTime): Instant = today.atTime(time).atZone(zone).toInstant()

    private fun logsOfToday(data: DemoData): List<DoseLog> {
        val startOfToday = today.atStartOfDay(zone).toInstant()
        return data.doseLogs.filter { !it.scheduledAt.isBefore(startOfToday) }
    }

    private fun medication(name: String): Medication = medications.single { it.name == name }

    /** The entries of [type], oldest first. */
    private fun entries(type: HealthEntryType): List<HealthEntry> =
        demo.healthEntries.filter { it.type == type }.sortedBy { it.recordedAt }
}
