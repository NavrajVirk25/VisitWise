package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.data.local.HealthEntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** Checks the latest entry, 7-day average and counts that [summarize] works out. */
class HealthSummaryTest {

    @Test
    fun noEntries_hasNoLatestOrAverage() {
        val summary = summarize(emptyList(), HealthEntryType.BLOOD_PRESSURE, TEST_NOW)

        assertNull(summary.latest)
        assertNull(summary.average)
        assertEquals(0, summary.countLast7Days)
        assertEquals(0, summary.flaggedLast7Days)
    }

    @Test
    fun bloodPressure_averagesEachNumberSeparately() {
        val entries = listOf(
            bloodPressure(120.0, 80.0, at = daysAgo(1)),
            bloodPressure(136.0, 84.0, at = daysAgo(2)),
        )

        val summary = summarize(entries, HealthEntryType.BLOOD_PRESSURE, TEST_NOW)

        assertEquals(HealthAverage(128.0, 82.0), summary.average)
        assertEquals(2, summary.countLast7Days)
        // 136/84 is at or above the 135 systolic threshold.
        assertEquals(1, summary.flaggedLast7Days)
    }

    @Test
    fun latest_isNewestEvenWhenOutsideTheWindow() {
        val old = reading(HealthEntryType.WEIGHT, 70.0, at = daysAgo(30))
        val older = reading(HealthEntryType.WEIGHT, 72.0, at = daysAgo(40))

        val summary = summarize(listOf(older, old), HealthEntryType.WEIGHT, TEST_NOW)

        assertEquals(old, summary.latest)
        assertNull(summary.average)
        assertEquals(0, summary.countLast7Days)
    }

    @Test
    fun latest_sameMinute_isTheOneSavedLast() {
        val first = bloodPressure(120.0, 80.0).copy(id = 1)
        val second = bloodPressure(130.0, 84.0).copy(id = 2)

        val summary = summarize(listOf(second, first), HealthEntryType.BLOOD_PRESSURE, TEST_NOW)

        assertEquals(second, summary.latest)
    }

    @Test
    fun window_includesExactly7DaysAgoButNotEarlier() {
        val entries = listOf(
            reading(HealthEntryType.HEART_RATE, 70.0, at = TEST_NOW.minus(Duration.ofDays(7))),
            reading(HealthEntryType.HEART_RATE, 110.0, at = TEST_NOW.minus(Duration.ofDays(7)).minusSeconds(1)),
        )

        val summary = summarize(entries, HealthEntryType.HEART_RATE, TEST_NOW)

        assertEquals(1, summary.countLast7Days)
        assertEquals(70.0, summary.average!!.value, 0.0)
        assertEquals(0, summary.flaggedLast7Days)
    }

    @Test
    fun otherTypes_areIgnored() {
        val entries = listOf(
            reading(HealthEntryType.HEART_RATE, 70.0),
            reading(HealthEntryType.TEMPERATURE, 39.0),
        )

        val summary = summarize(entries, HealthEntryType.HEART_RATE, TEST_NOW)

        assertEquals(1, summary.countLast7Days)
        assertEquals(HealthAverage(70.0), summary.average)
    }

    @Test
    fun symptoms_averageSeverityAndCountSevere() {
        val entries = listOf(symptom(4, at = daysAgo(1)), symptom(8, at = daysAgo(2)))

        val summary = summarize(entries, HealthEntryType.SYMPTOM, TEST_NOW)

        assertEquals(HealthAverage(6.0), summary.average)
        assertEquals(1, summary.flaggedLast7Days)
    }

    private fun daysAgo(days: Long): Instant = TEST_NOW.minus(Duration.ofDays(days))
}
