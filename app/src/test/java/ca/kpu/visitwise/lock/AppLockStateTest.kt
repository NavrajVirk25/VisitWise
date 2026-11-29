package ca.kpu.visitwise.lock

import ca.kpu.visitwise.core.MutableClock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

/** Checks how the app lock's state changes as the app comes and goes over time. */
class AppLockStateTest {

    private val clock = MutableClock(Instant.parse("2026-11-27T09:00:00Z"), ZoneOffset.UTC)
    private val state = AppLockState(clock)

    @Test
    fun coldStart_withLockOn_locks() {
        state.onForeground(isEnabled = true)

        assertTrue(state.isLocked)
    }

    @Test
    fun coldStart_withLockOff_staysUnlocked() {
        state.onForeground(isEnabled = false)

        assertFalse(state.isLocked)
    }

    @Test
    fun unlocked_quickReturn_staysUnlocked() {
        startAndUnlock()

        awayFor(Duration.ofMinutes(4))

        assertFalse(state.isLocked)
    }

    @Test
    fun unlocked_returnAfterFiveMinutes_locks() {
        startAndUnlock()

        awayFor(LOCK_TIMEOUT)

        assertTrue(state.isLocked)
    }

    @Test
    fun rotation_doesNotLock() {
        startAndUnlock()
        clock.current = clock.current.plus(Duration.ofHours(1))

        // A rotation stops and restarts the screen at the same moment.
        awayFor(Duration.ZERO)

        assertFalse(state.isLocked)
    }

    @Test
    fun locked_quickReturn_staysLocked() {
        state.onForeground(isEnabled = true)

        awayFor(Duration.ofSeconds(10))

        assertTrue(state.isLocked)
    }

    @Test
    fun turnedOnWhileOpen_locksOnlyAfterTimeAway() {
        state.onForeground(isEnabled = false)

        awayFor(Duration.ofMinutes(1))
        assertFalse(state.isLocked)

        awayFor(LOCK_TIMEOUT)
        assertTrue(state.isLocked)
    }

    @Test
    fun unlock_opensTheApp() {
        state.onForeground(isEnabled = true)

        state.unlock()

        assertFalse(state.isLocked)
    }

    /** Opens the app with the lock on and unlocks it. */
    private fun startAndUnlock() {
        state.onForeground(isEnabled = true)
        state.unlock()
    }

    /** Leaves the app for [time], then comes back with the lock on. */
    private fun awayFor(time: Duration) {
        state.onBackground()
        clock.current = clock.current.plus(time)
        state.onForeground(isEnabled = true)
    }
}
