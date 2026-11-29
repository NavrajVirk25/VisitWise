package ca.kpu.visitwise.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ca.kpu.visitwise.VisitWiseApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.Instant

/**
 * The reminder job. Each run shows the doses due at its time ([KEY_REMIND_AT]), if any are
 * still not logged, and then queues the run for the next dose time.
 *
 * Reading the medicines and logs again when it runs, instead of when it was queued, is what
 * keeps a dose that was taken early, or a medicine stopped since, from being reminded about.
 *
 * After a restart: WorkManager keeps the queued run in its own database and queues it again
 * itself when the phone starts (it listens for BOOT_COMPLETED), so the app needs no receiver of
 * its own. Because every run queues the next one before it ends, the chain carries on from
 * there. A run that was due while the phone was off runs at start-up and only shows its dose if
 * the dose is still within the grace period (see [planReminders]).
 *
 * Only the dose time goes into WorkManager's database; the medicines are read from Room when the
 * job runs, so no health details are copied anywhere else.
 */
class DoseReminderWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    /**
     * A failure (such as a database error) is retried later rather than ending the job, because
     * a failed run would never queue the next one and reminders would silently stop.
     */
    override suspend fun doWork(): Result =
        try {
            remind()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        }

    private suspend fun remind() {
        val container = (applicationContext as VisitWiseApp).container
        // Turned off while this run was waiting: stop the chain here.
        if (!container.settingsRepository.observeRemindersEnabled().first()) return

        val clock = container.clock
        val now = clock.instant()
        // From yesterday, so a run that was set for 23:30 but runs after midnight still sees
        // that dose's log.
        val yesterday = now.atZone(clock.zone).toLocalDate().minusDays(1)
        val records = container.doseRepository.observeFromDay(yesterday, now).first()

        val notifier = DoseReminderNotifier(applicationContext)
        // A reminder still on screen for a medicine that was stopped or deleted is taken away.
        notifier.removeAllExcept(records.medications.map { it.id }.toSet())

        val plan = planReminders(records.medications, records.logs, remindAt(), now, clock.zone)
        plan.show?.let(notifier::show)
        plan.next?.let { WorkDoseReminderScheduler.scheduleNext(applicationContext, it, now) }
    }

    /** The dose time this run was queued for, or null when it only plans the next reminder. */
    private fun remindAt(): Instant? {
        val millis = inputData.getLong(KEY_REMIND_AT, NO_TIME)
        return if (millis == NO_TIME) null else Instant.ofEpochMilli(millis)
    }

    companion object {
        /** Input key for the dose time, in milliseconds since 1970, that a run reminds about. */
        const val KEY_REMIND_AT = "remind_at"

        /** Stands for "no dose time", since input data cannot hold a null number. */
        private const val NO_TIME = Long.MIN_VALUE
    }
}
