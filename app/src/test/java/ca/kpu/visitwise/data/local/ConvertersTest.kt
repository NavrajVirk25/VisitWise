package ca.kpu.visitwise.data.local

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Checks that every [Converters] pair stores a value and reads back the same value. */
class ConvertersTest {

    private val converters = Converters()

    @Test
    fun localDate_isStoredAsEpochDay() {
        val date = LocalDate.of(2026, 10, 26)
        val stored = converters.localDateToEpochDay(date)
        assertEquals(date.toEpochDay(), stored)
        assertEquals(date, converters.epochDayToLocalDate(stored))
    }

    @Test
    fun instant_isStoredAsEpochMilli() {
        val instant = Instant.parse("2026-10-26T15:30:00Z")
        val stored = converters.instantToEpochMilli(instant)
        assertEquals(instant.toEpochMilli(), stored)
        assertEquals(instant, converters.epochMilliToInstant(stored))
    }

    @Test
    fun nullValues_stayNull() {
        assertEquals(null, converters.localDateToEpochDay(null))
        assertEquals(null, converters.epochDayToLocalDate(null))
        assertEquals(null, converters.instantToEpochMilli(null))
        assertEquals(null, converters.epochMilliToInstant(null))
    }

    @Test
    fun doseTimes_areStoredAsCommaSeparatedHoursAndMinutes() {
        val times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 30))
        val stored = converters.localTimesToText(times)
        assertEquals("08:00,20:30", stored)
        assertEquals(times, converters.textToLocalTimes(stored))
    }

    @Test
    fun emptyDoseTimes_roundTrip() {
        assertEquals("", converters.localTimesToText(emptyList()))
        assertEquals(emptyList<LocalTime>(), converters.textToLocalTimes(""))
    }
}
