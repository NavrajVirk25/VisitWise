package ca.kpu.visitwise.home

import ca.kpu.visitwise.R
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Checks [greetingFor] at the first and last hour of each part of the day, where an
 * off-by-one mistake would show up.
 */
class GreetingTest {

    @Test
    fun midnight_isMorning() {
        assertEquals(R.string.home_greeting_morning, greetingFor(0))
    }

    @Test
    fun elevenAm_isMorning() {
        assertEquals(R.string.home_greeting_morning, greetingFor(11))
    }

    @Test
    fun noon_isAfternoon() {
        assertEquals(R.string.home_greeting_afternoon, greetingFor(12))
    }

    @Test
    fun fivePm_isAfternoon() {
        assertEquals(R.string.home_greeting_afternoon, greetingFor(17))
    }

    @Test
    fun sixPm_isEvening() {
        assertEquals(R.string.home_greeting_evening, greetingFor(18))
    }

    @Test
    fun elevenPm_isEvening() {
        assertEquals(R.string.home_greeting_evening, greetingFor(23))
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeHour_isRejected() {
        greetingFor(-1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun hour24_isRejected() {
        greetingFor(24)
    }
}
