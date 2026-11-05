package ca.kpu.visitwise.core

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * A clock that stays at [current] until a test moves it, so a test can check what happens
 * as time passes (for example a dose turning from upcoming to missed).
 */
class MutableClock(var current: Instant, private val zone: ZoneId) : Clock() {

    override fun getZone(): ZoneId = zone

    override fun withZone(zone: ZoneId): Clock = MutableClock(current, zone)

    override fun instant(): Instant = current
}
