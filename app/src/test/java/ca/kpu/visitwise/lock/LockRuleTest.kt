package ca.kpu.visitwise.lock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Checks when the app lock asks to be unlocked as the app comes back to the foreground. */
class LockRuleTest {

    private val left = Instant.parse("2026-11-27T09:00:00Z")

    @Test
    fun lockOff_neverLocks() {
        assertFalse(shouldLock(isEnabled = false, isColdStart = true, backgroundedAt = null, now = left))
        assertFalse(shouldLock(isEnabled = false, isColdStart = false, backgroundedAt = left, now = left.plusSeconds(3600)))
    }

    @Test
    fun coldStart_locks() {
        assertTrue(shouldLock(isEnabled = true, isColdStart = true, backgroundedAt = null, now = left))
    }

    @Test
    fun coldStart_locksEvenRightAfterLeaving() {
        assertTrue(shouldLock(isEnabled = true, isColdStart = true, backgroundedAt = left, now = left.plusSeconds(1)))
    }

    @Test
    fun noBackgroundTimeYet_locks() {
        assertTrue(shouldLock(isEnabled = true, isColdStart = false, backgroundedAt = null, now = left))
    }

    @Test
    fun backJustUnderFiveMinutes_doesNotLock() {
        val now = left.plus(LOCK_TIMEOUT).minusMillis(1)

        assertFalse(shouldLock(isEnabled = true, isColdStart = false, backgroundedAt = left, now = now))
    }

    @Test
    fun backAfterExactlyFiveMinutes_locks() {
        val now = left.plus(LOCK_TIMEOUT)

        assertTrue(shouldLock(isEnabled = true, isColdStart = false, backgroundedAt = left, now = now))
    }

    @Test
    fun backAfterHours_locks() {
        assertTrue(shouldLock(isEnabled = true, isColdStart = false, backgroundedAt = left, now = left.plusSeconds(3 * 3600)))
    }

    @Test
    fun clockSetBack_locks() {
        assertTrue(shouldLock(isEnabled = true, isColdStart = false, backgroundedAt = left, now = left.minusSeconds(60)))
    }
}
