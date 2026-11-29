package ca.kpu.visitwise.reminders

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Starts and stops dose reminders. An interface so the repositories and ViewModels that call it
 * can be tested with a fake instead of WorkManager.
 */
interface DoseReminderScheduler {

    /**
     * Works out the next reminder again, in the background. Called whenever something that
     * decides it changes: reminders turned on, or a medicine added, stopped or deleted. Does
     * nothing when reminders are off.
     */
    fun refresh()

    /** Cancels the waiting reminder and removes any reminder still on screen. */
    fun cancelAll()
}

/**
 * Runs dose reminders with WorkManager, which keeps waiting work in its own database and so
 * still runs it after the app is closed or the phone restarts.
 *
 * Only one reminder waits at a time, under [WORK_NAME]: the next dose time. When it runs,
 * [DoseReminderWorker] shows that dose and then queues the one after, so there is always exactly
 * one waiting while a dose is coming. One job per dose for weeks ahead would need cancelling and
 * rebuilding on every change, and could never know which doses get logged early.
 */
class WorkDoseReminderScheduler(private val appContext: Context) : DoseReminderScheduler {

    private val workManager: WorkManager get() = WorkManager.getInstance(appContext)

    /**
     * REPLACE throws away the waiting reminder, which may be for a medicine that was just
     * stopped, and plans again from the current data.
     */
    override fun refresh() {
        val request = OneTimeWorkRequestBuilder<DoseReminderWorker>().build()
        workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    override fun cancelAll() {
        workManager.cancelUniqueWork(WORK_NAME)
        DoseReminderNotifier(appContext).removeAll()
    }

    companion object {
        /** The name all reminder work shares, so there is never more than one chain of it. */
        private const val WORK_NAME = "dose_reminder"

        /**
         * Queues the reminder for [reminder]'s time, to run after the job that calls this.
         *
         * Called from inside [DoseReminderWorker]. APPEND_OR_REPLACE adds it behind the running
         * job instead of cancelling it, as REPLACE would. WorkManager starts the wait once the
         * running job finishes, which is a moment later.
         */
        fun scheduleNext(context: Context, reminder: DoseReminder, now: Instant) {
            val delay = Duration.between(now, reminder.scheduledAt).coerceAtLeast(Duration.ZERO)
            val request = OneTimeWorkRequestBuilder<DoseReminderWorker>()
                .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(DoseReminderWorker.KEY_REMIND_AT to reminder.scheduledAt.toEpochMilli()))
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
