package ca.kpu.visitwise.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Clock
import java.time.Instant

/** Length of one minute in milliseconds. */
private const val MILLIS_PER_MINUTE = 60_000L

/**
 * Emits the current time from [clock] straight away and then at the start of every minute,
 * so screens that depend on the time (such as "next dose") move on without user input.
 *
 * It only runs while something collects it, so it stops when the screen is not visible.
 */
fun minuteTicker(clock: Clock): Flow<Instant> = flow {
    while (true) {
        val now = clock.instant()
        emit(now)
        delay(millisUntilNextMinute(now))
    }
}

/**
 * Milliseconds from [now] to the start of the next whole minute, between 1 and 60,000.
 * Waking on the minute keeps the screen in step with the phone's clock display.
 */
fun millisUntilNextMinute(now: Instant): Long =
    MILLIS_PER_MINUTE - Math.floorMod(now.toEpochMilli(), MILLIS_PER_MINUTE)
