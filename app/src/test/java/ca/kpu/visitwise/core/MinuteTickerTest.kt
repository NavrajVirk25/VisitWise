package ca.kpu.visitwise.core

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** Checks that the ticker fires straight away and then on each new minute. */
class MinuteTickerTest {

    @Test
    fun onTheMinute_waitsAWholeMinute() {
        assertEquals(60_000L, millisUntilNextMinute(Instant.parse("2026-11-04T12:00:00Z")))
    }

    @Test
    fun partWayThroughMinute_waitsForTheRest() {
        assertEquals(500L, millisUntilNextMinute(Instant.parse("2026-11-04T12:00:59.500Z")))
    }

    @Test
    fun ticker_emitsNowThenAtStartOfNextMinute() = runTest {
        val start = Instant.parse("2026-11-04T12:00:30Z")
        val clock = MutableClock(start, ZoneOffset.UTC)
        val ticks = mutableListOf<Instant>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            minuteTicker(clock).collect { ticks += it }
        }

        assertEquals(listOf(start), ticks)

        val nextMinute = Instant.parse("2026-11-04T12:01:00Z")
        clock.current = nextMinute
        advanceTimeBy(29_999)
        assertEquals(listOf(start), ticks)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(start, nextMinute), ticks)
    }
}
