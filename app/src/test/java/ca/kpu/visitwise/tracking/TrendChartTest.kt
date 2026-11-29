package ca.kpu.visitwise.tracking

import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.local.HealthEntry
import ca.kpu.visitwise.data.local.HealthEntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

/** Checks the window, points, scale and trend that [trendChart] works out, and its wording. */
class TrendChartTest {

    @Test
    fun symptoms_haveNoChart() {
        assertNull(chartOf(HealthEntryType.SYMPTOM, symptom(5, at = daysAgo(1)), symptom(7)))
    }

    @Test
    fun oneReading_hasAPointButNoTrend() {
        val chart = chartOf(HealthEntryType.HEART_RATE, reading(HealthEntryType.HEART_RATE, 72.0))!!

        assertEquals(1, chart.main.size)
        assertNull(chart.trend)
    }

    @Test
    fun noReadings_stillShowsTheUsualRange() {
        val chart = chartOf(HealthEntryType.HEART_RATE)!!

        assertTrue(chart.main.isEmpty())
        assertNull(chart.trend)
        assertEquals(60.0, chart.minY, 0.0)
        assertEquals(100.0, chart.maxY, 0.0)
    }

    @Test
    fun window_includesExactly30DaysAgoButNotEarlierOrLater() {
        val chart = chartOf(
            HealthEntryType.HEART_RATE,
            reading(HealthEntryType.HEART_RATE, 70.0, at = daysAgo(30)),
            reading(HealthEntryType.HEART_RATE, 90.0, at = daysAgo(30).minusSeconds(1)),
            reading(HealthEntryType.HEART_RATE, 95.0, at = TEST_NOW.plusSeconds(1)),
            reading(HealthEntryType.HEART_RATE, 72.0),
        )!!

        assertEquals(listOf(70.0, 72.0), chart.main.map { it.y })
    }

    @Test
    fun x_isDaysSinceTheStartOfTheWindow() {
        val chart = chartOf(
            HealthEntryType.WEIGHT,
            reading(HealthEntryType.WEIGHT, 78.0, at = daysAgo(30)),
            reading(HealthEntryType.WEIGHT, 77.8, at = TEST_NOW.minus(Duration.ofHours(36))),
            reading(HealthEntryType.WEIGHT, 77.5),
        )!!

        assertEquals(listOf(0.0, 28.5, 30.0), chart.main.map { it.x })
        assertEquals(TEST_NOW.minus(Duration.ofDays(30)), chart.windowStart)
        assertEquals(TEST_NOW, chart.windowEnd)
    }

    @Test
    fun points_areOldestFirstWhateverTheOrderGiven() {
        val chart = chartOf(
            HealthEntryType.HEART_RATE,
            reading(HealthEntryType.HEART_RATE, 72.0, at = daysAgo(1)),
            reading(HealthEntryType.HEART_RATE, 80.0, at = daysAgo(5)),
            reading(HealthEntryType.HEART_RATE, 75.0, at = daysAgo(3)),
        )!!

        assertEquals(listOf(80.0, 75.0, 72.0), chart.main.map { it.y })
    }

    @Test
    fun sameMinute_theOneSavedLastIsLast() {
        val chart = chartOf(
            HealthEntryType.HEART_RATE,
            reading(HealthEntryType.HEART_RATE, 90.0).copy(id = 2),
            reading(HealthEntryType.HEART_RATE, 70.0).copy(id = 1),
        )!!

        assertEquals(listOf(70.0, 90.0), chart.main.map { it.y })
        assertEquals(TrendDirection.RISING, chart.trend!!.direction)
    }

    @Test
    fun bloodPressure_hasALineAndABandForEachNumber() {
        val chart = chartOf(
            HealthEntryType.BLOOD_PRESSURE,
            bloodPressure(148.0, 92.0, at = daysAgo(13)),
            bloodPressure(132.0, 84.0),
        )!!

        assertEquals(listOf(148.0, 132.0), chart.main.map { it.y })
        assertEquals(listOf(92.0, 84.0), chart.secondary.map { it.y })
        assertEquals(listOf(ChartBand(90.0, 135.0), ChartBand(60.0, 85.0)), chart.bands)
        // From the bottom of the diastolic band to the highest reading.
        assertEquals(60.0, chart.minY, 0.0)
        assertEquals(148.0, chart.maxY, 0.0)
    }

    @Test
    fun otherTypes_haveNoSecondLine() {
        val chart = chartOf(HealthEntryType.HEART_RATE, reading(HealthEntryType.HEART_RATE, 72.0))!!

        assertTrue(chart.secondary.isEmpty())
    }

    @Test
    fun bands_comeFromReferenceRanges() {
        assertEquals(listOf(ChartBand(60.0, 100.0)), usualRangesFor(HealthEntryType.HEART_RATE))
        assertEquals(listOf(ChartBand(4.0, 10.0)), usualRangesFor(HealthEntryType.BLOOD_GLUCOSE))
        assertEquals(listOf(ChartBand(35.0, 38.0)), usualRangesFor(HealthEntryType.TEMPERATURE))
        assertTrue(usualRangesFor(HealthEntryType.WEIGHT).isEmpty())
    }

    @Test
    fun scale_stretchesBeyondTheBandForReadingsOutsideIt() {
        val chart = chartOf(
            HealthEntryType.HEART_RATE,
            reading(HealthEntryType.HEART_RATE, 48.0, at = daysAgo(2)),
            reading(HealthEntryType.HEART_RATE, 120.0),
        )!!

        assertEquals(48.0, chart.minY, 0.0)
        assertEquals(120.0, chart.maxY, 0.0)
    }

    @Test
    fun weight_scaleIsJustTheReadings() {
        val chart = chartOf(
            HealthEntryType.WEIGHT,
            reading(HealthEntryType.WEIGHT, 78.0, at = daysAgo(12)),
            reading(HealthEntryType.WEIGHT, 77.2),
        )!!

        assertEquals(77.2, chart.minY, 0.0)
        assertEquals(78.0, chart.maxY, 0.0)
    }

    @Test
    fun flatWeight_isPaddedSoTheScaleIsNeverZeroHigh() {
        val chart = chartOf(
            HealthEntryType.WEIGHT,
            reading(HealthEntryType.WEIGHT, 70.0, at = daysAgo(2)),
            reading(HealthEntryType.WEIGHT, 70.0),
        )!!

        assertEquals(69.0, chart.minY, 0.0)
        assertEquals(71.0, chart.maxY, 0.0)
    }

    @Test
    fun readingsWithoutAValue_andOtherTypes_areIgnored() {
        val chart = chartOf(
            HealthEntryType.HEART_RATE,
            HealthEntry(type = HealthEntryType.HEART_RATE, recordedAt = TEST_NOW),
            reading(HealthEntryType.TEMPERATURE, 37.0),
            reading(HealthEntryType.HEART_RATE, 72.0),
        )!!

        assertEquals(listOf(72.0), chart.main.map { it.y })
        assertNull(chart.trend)
    }

    @Test
    fun bloodPressureWithoutDiastolic_skipsOnlyThatDot() {
        val chart = chartOf(
            HealthEntryType.BLOOD_PRESSURE,
            bloodPressure(140.0, 90.0, at = daysAgo(2)),
            HealthEntry(type = HealthEntryType.BLOOD_PRESSURE, value = 130.0, recordedAt = TEST_NOW),
        )!!

        assertEquals(2, chart.main.size)
        assertEquals(1, chart.secondary.size)
    }

    @Test
    fun trend_fallingBloodPressure_namesFirstAndLastAndCountsDays() {
        val first = bloodPressure(148.0, 92.0, at = daysAgo(21))
        val last = bloodPressure(132.0, 84.0)
        val middle = bloodPressure(140.0, 88.0, at = daysAgo(10))

        val chart = chartOf(HealthEntryType.BLOOD_PRESSURE, last, middle, first)!!

        assertEquals(Trend(TrendDirection.FALLING, first, last, days = 21), chart.trend)
    }

    @Test
    fun trend_sameSystolic_goesByDiastolic() {
        val first = bloodPressure(130.0, 80.0, at = daysAgo(1))
        val last = bloodPressure(130.0, 84.0)

        assertEquals(TrendDirection.RISING, trendDirection(first, last, HealthEntryType.BLOOD_PRESSURE))
    }

    @Test
    fun trend_readingsThatLookTheSame_areSteady() {
        // Weight shows one decimal, so 77.24 kg reads as 77.2 kg.
        val first = reading(HealthEntryType.WEIGHT, 77.2, at = daysAgo(1))
        val last = reading(HealthEntryType.WEIGHT, 77.24)

        assertEquals(TrendDirection.STEADY, trendDirection(first, last, HealthEntryType.WEIGHT))
    }

    @Test
    fun trend_smallestShownChange_counts() {
        val first = reading(HealthEntryType.TEMPERATURE, 37.0, at = daysAgo(1))
        val last = reading(HealthEntryType.TEMPERATURE, 37.1)

        assertEquals(TrendDirection.RISING, trendDirection(first, last, HealthEntryType.TEMPERATURE))
    }

    @Test
    fun trend_sameDay_isZeroDays() {
        val chart = chartOf(
            HealthEntryType.HEART_RATE,
            reading(HealthEntryType.HEART_RATE, 70.0, at = TEST_NOW.minus(Duration.ofHours(4))),
            reading(HealthEntryType.HEART_RATE, 70.0),
        )!!

        assertEquals(0L, chart.trend!!.days)
        assertEquals(TrendDirection.STEADY, chart.trend!!.direction)
    }

    @Test
    fun trend_countsCalendarDaysInTheGivenZone() {
        // 11 PM and 1 AM the next night at UTC-8: two hours apart, but one day by the calendar.
        // A fixed offset, not a named region: a region's clock rules can change (and have), which
        // would move these readings onto the same day.
        val utcMinus8 = ZoneOffset.ofHours(-8)
        val lateEvening = Instant.parse("2026-11-03T07:00:00Z")
        val earlyMorning = Instant.parse("2026-11-03T09:00:00Z")
        val entries = listOf(
            reading(HealthEntryType.HEART_RATE, 70.0, at = lateEvening),
            reading(HealthEntryType.HEART_RATE, 75.0, at = earlyMorning),
        )

        val chart = trendChart(entries, HealthEntryType.HEART_RATE, TEST_NOW, utcMinus8)!!

        assertEquals(1L, chart.trend!!.days)
    }

    @Test
    fun trendText_matchesTheDirection() {
        assertEquals(R.string.health_chart_rising, trendTextFor(TrendDirection.RISING))
        assertEquals(R.string.health_chart_falling, trendTextFor(TrendDirection.FALLING))
        assertEquals(R.string.health_chart_steady, trendTextFor(TrendDirection.STEADY))
    }

    @Test
    fun chartKey_explainsBothLinesForBloodPressure() {
        val chart = chartOf(HealthEntryType.BLOOD_PRESSURE, bloodPressure(130.0, 80.0))!!

        assertEquals(R.string.health_chart_key_blood_pressure, chartKeyFor(chart))
    }

    @Test
    fun chartKey_explainsTheBandForOtherReadings() {
        val chart = chartOf(HealthEntryType.TEMPERATURE, reading(HealthEntryType.TEMPERATURE, 37.0))!!

        assertEquals(R.string.health_chart_key_range, chartKeyFor(chart))
    }

    @Test
    fun chartKey_isNotNeededForWeight() {
        val chart = chartOf(HealthEntryType.WEIGHT, reading(HealthEntryType.WEIGHT, 70.0))

        assertNotNull(chart)
        assertNull(chartKeyFor(chart!!))
    }

    private fun chartOf(type: HealthEntryType, vararg entries: HealthEntry): TrendChart? =
        trendChart(entries.toList(), type, TEST_NOW, ZoneOffset.UTC)

    private fun daysAgo(days: Long): Instant = TEST_NOW.minus(Duration.ofDays(days))
}
