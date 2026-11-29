package ca.kpu.visitwise.reminders

/**
 * Stands in for WorkManager in the database tests, so they never queue a real reminder on the
 * test device. It only counts the calls.
 */
class FakeDoseReminderScheduler : DoseReminderScheduler {

    var refreshCount = 0
        private set

    var cancelCount = 0
        private set

    override fun refresh() {
        refreshCount++
    }

    override fun cancelAll() {
        cancelCount++
    }
}
