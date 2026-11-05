package ca.kpu.visitwise.medications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Checks [refillDate] rounding and [needsRefillSoon] at the 7-day boundary. */
class RefillDateTest {

    private val today = LocalDate.of(2026, 11, 4)

    @Test
    fun unknownQuantity_givesNoDate() {
        assertNull(refillDate(quantityOnHand = null, doseAmount = 1.0, dosesPerDay = 2, today = today))
    }

    @Test
    fun exactSupply_lastsWholeDays() {
        // 2 tablets twice a day = 4 a day; 40 tablets = 10 days.
        assertEquals(today.plusDays(10), refillDate(40.0, doseAmount = 2.0, dosesPerDay = 2, today = today))
    }

    @Test
    fun partialDay_isRoundedDown() {
        // 10 tablets at 4 a day = 2.5 days, which must give 2, not 3.
        assertEquals(today.plusDays(2), refillDate(10.0, doseAmount = 2.0, dosesPerDay = 2, today = today))
    }

    @Test
    fun lessThanOneDayLeft_isToday() {
        assertEquals(today, refillDate(1.0, doseAmount = 1.0, dosesPerDay = 3, today = today))
    }

    @Test
    fun fractionalDose_isSupported() {
        // 7.5 mL at 2.5 mL once a day = 3 days.
        assertEquals(today.plusDays(3), refillDate(7.5, doseAmount = 2.5, dosesPerDay = 1, today = today))
    }

    @Test
    fun zeroDailyUse_givesNoDate() {
        assertNull(refillDate(30.0, doseAmount = 0.0, dosesPerDay = 1, today = today))
    }

    @Test
    fun sevenDaysLeft_needsRefillSoon() {
        assertTrue(needsRefillSoon(today.plusDays(7), today))
    }

    @Test
    fun eightDaysLeft_doesNotNeedRefillSoon() {
        assertFalse(needsRefillSoon(today.plusDays(8), today))
    }

    @Test
    fun refillDueToday_needsRefillSoon() {
        assertTrue(needsRefillSoon(today, today))
    }

    @Test
    fun refillDateInPast_needsRefillSoon() {
        assertTrue(needsRefillSoon(today.minusDays(3), today))
    }
}
