package ca.kpu.visitwise.medications

import ca.kpu.visitwise.core.minuteTicker
import ca.kpu.visitwise.data.repository.DoseRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import java.time.Clock

/**
 * A [DoseOverview] that is rebuilt when the dose data changes and again every minute, so an
 * upcoming dose turns into a missed one, and "next dose" moves on, while the screen is open.
 *
 * Each tick starts fresh queries for the day of that tick, so the screen also rolls over to
 * the new day at midnight. The tables are small, so re-reading them once a minute is cheap.
 */
// flatMapLatest is still marked experimental, though it is widely used and stable in practice.
@OptIn(ExperimentalCoroutinesApi::class)
fun observeDoseOverview(repository: DoseRepository, clock: Clock): Flow<DoseOverview> =
    minuteTicker(clock).flatMapLatest { now ->
        // flatMapLatest cancels the previous minute's queries when a new minute starts.
        combine(repository.observeToday(now), repository.observeLast7Days(now)) { today, week ->
            buildDoseOverview(today, week, now, clock.zone)
        }
    }
