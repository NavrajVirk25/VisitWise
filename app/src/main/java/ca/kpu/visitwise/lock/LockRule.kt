package ca.kpu.visitwise.lock

import java.time.Clock
import java.time.Duration
import java.time.Instant

/** How long the app may stay in the background before it asks to be unlocked again. */
val LOCK_TIMEOUT: Duration = Duration.ofMinutes(5)

/**
 * Decides whether the app should lock as it comes back to the foreground.
 *
 * It locks on a cold start (the app process has just started) and after [LOCK_TIMEOUT] or more
 * in the background. A quick switch to another app, such as the dialler from Find care nearby,
 * does not lock.
 *
 * @param isEnabled True when the patient turned the lock on and the phone has a screen lock.
 * @param isColdStart True the first time the app comes to the foreground after its process started.
 * @param backgroundedAt When the app last went to the background, or null if it has not yet.
 * @param now The time now, from the same clock as [backgroundedAt].
 */
fun shouldLock(isEnabled: Boolean, isColdStart: Boolean, backgroundedAt: Instant?, now: Instant): Boolean {
    if (!isEnabled) return false
    // Without a time to measure from, this can only be the first start, so it locks.
    if (isColdStart || backgroundedAt == null) return true
    val away = Duration.between(backgroundedAt, now)
    // A clock set back while the app was away makes the time unknown, so it locks to be safe.
    return away.isNegative || away >= LOCK_TIMEOUT
}

/**
 * Remembers whether the app is locked and when it went to the background, and applies
 * [shouldLock] each time it comes back. Kept apart from Android's callbacks so it can be tested
 * with a clock the test moves.
 *
 * @param clock Source of "now"; tests pass a clock they can move.
 */
class AppLockState(private val clock: Clock) {

    /** True from the moment the app locks until the patient unlocks it. */
    var isLocked: Boolean = false
        private set

    private var isColdStart = true

    private var backgroundedAt: Instant? = null

    /**
     * Called when the app comes to the foreground. Locks if [shouldLock] says so. Never unlocks:
     * coming back quickly to a lock screen still needs the fingerprint, face or PIN.
     */
    fun onForeground(isEnabled: Boolean) {
        if (shouldLock(isEnabled, isColdStart, backgroundedAt, clock.instant())) isLocked = true
        isColdStart = false
    }

    /** Called when the last visible screen of the app stops. */
    fun onBackground() {
        backgroundedAt = clock.instant()
    }

    /** Called once the patient has proved who they are, or when the lock can no longer work. */
    fun unlock() {
        isLocked = false
    }
}
