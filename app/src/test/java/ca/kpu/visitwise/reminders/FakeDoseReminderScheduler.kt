package ca.kpu.visitwise.reminders

/**
 * Stands in for WorkManager, which needs a device. It only counts the calls, so tests can check
 * that a change to a medicine or to the switch replans or cancels the reminders.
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
