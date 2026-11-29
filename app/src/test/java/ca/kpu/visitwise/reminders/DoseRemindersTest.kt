package ca.kpu.visitwise.reminders

import ca.kpu.visitwise.data.local.DoseLog
import ca.kpu.visitwise.data.local.DoseStatus
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.medications.testLog
import ca.kpu.visitwise.medications.testMedication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * Checks which reminder comes next ([nextDoseReminder]), which doses a reminder shows when it
 * goes off ([doseReminderAt]), and what a late or early run does ([planReminders]).
 */
class DoseRemindersTest {

    private val today = LocalDate.of(2026, 11, 4)
    private val utc = ZoneOffset.UTC

    // Morning and evening doses at 08:00 and 20:00, from MORNING_AND_EVENING.
    private val metformin = testMedication("Metformin", startDate = today, id = 1)
    private val atorvastatin = testMedication("Atorvastatin", startDate = today, id = 2)

    // --- nextDoseReminder ---

    @Test
    fun noMedications_noReminder() {
        assertNull(nextDoseReminder(emptyList(), emptyList(), at("2026-11-04T07:00:00Z"), utc))
    }

    @Test
    fun beforeTheMorningDose_remindsAtItsTime() {
        val reminder = next(listOf(metformin), now = "2026-11-04T07:00:00Z")

        assertEquals(DoseReminder(at("2026-11-04T08:00:00Z"), listOf(metformin)), reminder)
    }

    @Test
    fun betweenDoses_remindsAtTheEveningDose() {
        val reminder = next(listOf(metformin), now = "2026-11-04T12:00:00Z")

        assertEquals(at("2026-11-04T20:00:00Z"), reminder?.scheduledAt)
    }

    @Test
    fun afterTheLastDose_remindsTomorrowMorning() {
        val reminder = next(listOf(metformin), now = "2026-11-04T21:00:00Z")

        assertEquals(at("2026-11-05T08:00:00Z"), reminder?.scheduledAt)
    }

    @Test
    fun exactlyAtADoseTime_remindsAtTheNextOne() {
        // That dose's reminder is the one going off now, so it must not be planned again.
        val reminder = next(listOf(metformin), now = "2026-11-04T08:00:00Z")

        assertEquals(at("2026-11-04T20:00:00Z"), reminder?.scheduledAt)
    }

    @Test
    fun medicinesDueTogether_shareOneReminderSortedByName() {
        val reminder = next(listOf(metformin, atorvastatin), now = "2026-11-04T07:00:00Z")

        assertEquals(listOf("Atorvastatin", "Metformin"), reminder?.medications?.map { it.name })
    }

    @Test
    fun medicinesAtDifferentTimes_remindsOnlyTheEarliest() {
        val vitaminD = testMedication("Vitamin D", startDate = today, id = 3, doseTimes = listOf(time("09:00")))

        val reminder = next(listOf(vitaminD, metformin), now = "2026-11-04T07:00:00Z")

        assertEquals(DoseReminder(at("2026-11-04T08:00:00Z"), listOf(metformin)), reminder)
    }

    @Test
    fun takenDose_isNotReminded() {
        // Taken early, from Home, before its reminder went off.
        val logs = listOf(testLog(metformin, at("2026-11-04T20:00:00Z"), DoseStatus.TAKEN))

        val reminder = next(listOf(metformin), now = "2026-11-04T12:00:00Z", logs = logs)

        assertEquals(at("2026-11-05T08:00:00Z"), reminder?.scheduledAt)
    }

    @Test
    fun skippedDose_isNotReminded() {
        val logs = listOf(testLog(metformin, at("2026-11-04T20:00:00Z"), DoseStatus.SKIPPED))

        val reminder = next(listOf(metformin), now = "2026-11-04T12:00:00Z", logs = logs)

        assertEquals(at("2026-11-05T08:00:00Z"), reminder?.scheduledAt)
    }

    @Test
    fun missedLog_isStillReminded() {
        // Home treats a stored MISSED like no log at all, so reminders do too.
        val logs = listOf(testLog(metformin, at("2026-11-04T20:00:00Z"), DoseStatus.MISSED))

        val reminder = next(listOf(metformin), now = "2026-11-04T12:00:00Z", logs = logs)

        assertEquals(at("2026-11-04T20:00:00Z"), reminder?.scheduledAt)
    }

    @Test
    fun oneMedicineTaken_theOtherIsStillReminded() {
        val logs = listOf(testLog(metformin, at("2026-11-04T08:00:00Z"), DoseStatus.TAKEN))

        val reminder = next(listOf(metformin, atorvastatin), now = "2026-11-04T07:00:00Z", logs = logs)

        assertEquals(DoseReminder(at("2026-11-04T08:00:00Z"), listOf(atorvastatin)), reminder)
    }

    @Test
    fun medicineStartingLater_isRemindedFromItsStartDate() {
        val later = testMedication("Metformin", startDate = today.plusDays(10), id = 1)

        val reminder = next(listOf(later), now = "2026-11-04T07:00:00Z")

        assertEquals(at("2026-11-14T08:00:00Z"), reminder?.scheduledAt)
    }

    @Test
    fun medicineAddedAfterTodaysDoses_startsTomorrow() {
        val addedTonight =
            testMedication("Metformin", startDate = today, id = 1, createdAt = at("2026-11-04T20:30:00Z"))

        val reminder = next(listOf(addedTonight), now = "2026-11-04T20:30:00Z")

        assertEquals(at("2026-11-05T08:00:00Z"), reminder?.scheduledAt)
    }

    @Test
    fun repeatedDoseTime_givesOneReminderForThatMedicine() {
        val doubled = testMedication("Metformin", startDate = today, id = 1, doseTimes = listOf(time("08:00"), time("08:00")))

        val reminder = next(listOf(doubled), now = "2026-11-04T07:00:00Z")

        assertEquals(listOf(doubled), reminder?.medications)
    }

    @Test
    fun doseTimes_areReadInThePhonesTimeZone() {
        // A fixed offset, not a named region: a region's clock rules can change (and have), which
        // would quietly move every time in this test.
        val utcMinus8 = ZoneOffset.ofHours(-8)

        // 07:00 at UTC-8 on Nov 4 is 15:00 UTC.
        val reminder = nextDoseReminder(listOf(metformin), emptyList(), at("2026-11-04T15:00:00Z"), utcMinus8)

        // The 08:00 dose at UTC-8, not 08:00 UTC.
        assertEquals(at("2026-11-04T16:00:00Z"), reminder?.scheduledAt)
    }

    // --- doseReminderAt ---

    @Test
    fun reminderAt_listsTheMedicinesStillDue() {
        val logs = listOf(testLog(atorvastatin, at("2026-11-04T08:00:00Z"), DoseStatus.TAKEN))

        val reminder = doseReminderAt(listOf(metformin, atorvastatin), logs, at("2026-11-04T08:00:00Z"), utc)

        assertEquals(DoseReminder(at("2026-11-04T08:00:00Z"), listOf(metformin)), reminder)
    }

    @Test
    fun reminderAt_everyDoseLogged_showsNothing() {
        val logs = listOf(testLog(metformin, at("2026-11-04T08:00:00Z"), DoseStatus.TAKEN))

        assertNull(doseReminderAt(listOf(metformin), logs, at("2026-11-04T08:00:00Z"), utc))
    }

    @Test
    fun reminderAt_medicineStoppedSince_showsNothing() {
        // A stopped medicine is no longer in the active list the job reads.
        assertNull(doseReminderAt(emptyList(), emptyList(), at("2026-11-04T08:00:00Z"), utc))
    }

    @Test
    fun reminderAt_doseTimeChangedSince_showsNothing() {
        val moved = testMedication("Metformin", startDate = today, id = 1, doseTimes = listOf(time("09:00")))

        assertNull(doseReminderAt(listOf(moved), emptyList(), at("2026-11-04T08:00:00Z"), utc))
    }

    // --- planReminders ---

    @Test
    fun plan_withoutADoseTime_onlyPlansTheNext() {
        // After the switch is turned on, or a medicine is added, at 12:00.
        val plan = plan(remindAt = null, now = "2026-11-04T12:00:00Z")

        assertNull(plan.show)
        assertEquals(at("2026-11-04T20:00:00Z"), plan.next?.scheduledAt)
    }

    @Test
    fun plan_onTime_showsTheDoseAndPlansTheNext() {
        val plan = plan(remindAt = "2026-11-04T08:00:00Z", now = "2026-11-04T08:00:00Z")

        assertEquals(DoseReminder(at("2026-11-04T08:00:00Z"), listOf(metformin)), plan.show)
        assertEquals(at("2026-11-04T20:00:00Z"), plan.next?.scheduledAt)
    }

    @Test
    fun plan_lateWithinTheGracePeriod_stillShowsTheDose() {
        // Exactly at the end of the 60-minute grace period the dose is still due.
        val plan = plan(remindAt = "2026-11-04T08:00:00Z", now = "2026-11-04T09:00:00Z")

        assertEquals(at("2026-11-04T08:00:00Z"), plan.show?.scheduledAt)
    }

    @Test
    fun plan_lateBeyondTheGracePeriod_showsNothing() {
        // The phone was off; Home already shows this dose as missed.
        val plan = plan(remindAt = "2026-11-04T08:00:00Z", now = "2026-11-04T09:01:00Z")

        assertNull(plan.show)
        assertEquals(at("2026-11-04T20:00:00Z"), plan.next?.scheduledAt)
    }

    @Test
    fun plan_early_showsNothingAndWaitsForTheSameTime() {
        // The phone's clock was moved back after the reminder was planned.
        val plan = plan(remindAt = "2026-11-04T08:00:00Z", now = "2026-11-04T07:30:00Z")

        assertNull(plan.show)
        assertEquals(at("2026-11-04T08:00:00Z"), plan.next?.scheduledAt)
    }

    @Test
    fun plan_late_stillPlansADoseThatCameDueMeanwhile() {
        val ramipril = testMedication("Ramipril", startDate = today, id = 3, doseTimes = listOf(time("08:01")))

        val plan = planReminders(
            listOf(metformin, ramipril),
            emptyList(),
            remindAt = at("2026-11-04T08:00:00Z"),
            now = at("2026-11-04T08:05:00Z"),
            zone = utc,
        )

        // 08:01 is already past, so it runs straight away and is shown then.
        assertEquals(DoseReminder(at("2026-11-04T08:01:00Z"), listOf(ramipril)), plan.next)
    }

    @Test
    fun plan_afterADayOff_doesNotCatchUpOnOldDoses() {
        // Off from Nov 4 08:00 until Nov 5 10:30: the doses in between are long missed.
        val plan = plan(remindAt = "2026-11-04T08:00:00Z", now = "2026-11-05T10:30:00Z")

        assertNull(plan.show)
        assertEquals(at("2026-11-05T20:00:00Z"), plan.next?.scheduledAt)
    }

    private fun next(
        medications: List<Medication>,
        now: String,
        logs: List<DoseLog> = emptyList(),
    ): DoseReminder? = nextDoseReminder(medications, logs, at(now), utc)

    private fun plan(remindAt: String?, now: String): ReminderPlan =
        planReminders(listOf(metformin), emptyList(), remindAt?.let(::at), at(now), utc)

    private fun at(text: String): Instant = Instant.parse(text)

    private fun time(text: String): LocalTime = LocalTime.parse(text)
}
