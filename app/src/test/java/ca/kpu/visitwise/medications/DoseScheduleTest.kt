package ca.kpu.visitwise.medications

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

/** Checks the default schedule for every allowed number of doses, and the limits. */
class DoseScheduleTest {

    @Test
    fun oneDose_isAtEight() {
        assertEquals(times("08:00"), defaultDoseTimes(1))
    }

    @Test
    fun twoDoses_areMorningAndEvening() {
        assertEquals(times("08:00", "20:00"), defaultDoseTimes(2))
    }

    @Test
    fun threeDoses_areSixHoursApart() {
        assertEquals(times("08:00", "14:00", "20:00"), defaultDoseTimes(3))
    }

    @Test
    fun fourDoses_areFourHoursApart() {
        assertEquals(times("08:00", "12:00", "16:00", "20:00"), defaultDoseTimes(4))
    }

    @Test
    fun fiveDoses_spreadEvenlyToTenPm() {
        assertEquals(times("08:00", "11:30", "15:00", "18:30", "22:00"), defaultDoseTimes(5))
    }

    @Test
    fun sixDoses_spreadEvenlyToTenPm() {
        assertEquals(
            times("08:00", "10:48", "13:36", "16:24", "19:12", "22:00"),
            defaultDoseTimes(6),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroDoses_isRejected() {
        defaultDoseTimes(0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun sevenDoses_isRejected() {
        defaultDoseTimes(7)
    }

    private fun times(vararg text: String): List<LocalTime> = text.map(LocalTime::parse)
}
