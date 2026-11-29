package ca.kpu.visitwise.reminders

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ca.kpu.visitwise.R
import ca.kpu.visitwise.data.local.Medication
import ca.kpu.visitwise.home.HomeActivity
import ca.kpu.visitwise.medications.MedicationFormatter

/**
 * Shows and removes dose reminder notifications, in their own "Dose reminders" channel so the
 * patient can change their sound or turn them off without touching anything else.
 *
 * A notification only says which medicine and how much ("Time for NORVASC 5 MG, 1 tablet"),
 * never any other health detail. On a lock screen set to hide private content, Android shows
 * a version without the medicine's name instead.
 */
class DoseReminderNotifier(private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    /**
     * Shows one notification for each medicine in [reminder]. Each medicine has its own, so
     * they can be dismissed one by one, and a medicine's next reminder replaces its last one
     * instead of piling up.
     *
     * Shows nothing if the patient has not allowed notifications. The reminders keep being
     * planned, so they come back once notifications are allowed again.
     */
    fun show(reminder: DoseReminder) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        createChannel()
        val formatter = MedicationFormatter(context)
        val openHome = openHomeIntent()
        val hidden = hiddenVersion(openHome)
        reminder.medications.forEach { medication ->
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_medication)
                .setColor(ContextCompat.getColor(context, R.color.teal_primary))
                .setContentTitle(text(medication, formatter))
                .setContentText(context.getString(R.string.reminder_notification_text))
                .setWhen(reminder.scheduledAt.toEpochMilli())
                .setShowWhen(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(hidden)
                .setContentIntent(openHome)
                .setAutoCancel(true)
                .build()
            manager.notify(TAG, notificationId(medication.id), notification)
        }
    }

    /** Removes every dose reminder still on screen. */
    fun removeAll() {
        reminderIds().forEach { manager.cancel(TAG, it) }
    }

    /** Removes the reminders on screen for any medicine not in [medicationIds]. */
    fun removeAllExcept(medicationIds: Set<Long>) {
        val keep = medicationIds.map(::notificationId).toSet()
        reminderIds().filter { it !in keep }.forEach { manager.cancel(TAG, it) }
    }

    /** IDs of the dose reminders on screen now; other notifications are left alone. */
    private fun reminderIds(): List<Int> = manager.activeNotifications.filter { it.tag == TAG }.map { it.id }

    /**
     * Creating a channel that already exists changes nothing, so this is safe before every
     * reminder. Only the name and description can be updated later, and the patient's own
     * choices for the channel are kept.
     */
    private fun createChannel() {
        val channel = NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(context.getString(R.string.reminder_channel_name))
            .setDescription(context.getString(R.string.reminder_channel_description))
            .build()
        manager.createNotificationChannel(channel)
    }

    /** "Time for NORVASC 5 MG, 1 tablet". */
    private fun text(medication: Medication, formatter: MedicationFormatter): String =
        context.getString(
            R.string.reminder_notification_title,
            formatter.title(medication),
            formatter.doseAmount(medication),
        )

    /** What a lock screen that hides private content shows instead: no medicine name. */
    private fun hiddenVersion(openHome: PendingIntent) =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_medication)
            .setColor(ContextCompat.getColor(context, R.color.teal_primary))
            .setContentTitle(context.getString(R.string.reminder_notification_hidden_title))
            .setContentIntent(openHome)
            .build()

    /**
     * Opens Home, where today's doses can be logged. CLEAR_TOP with Home's singleTop launch
     * mode brings back the Home already open, if there is one, instead of stacking another.
     */
    private fun openHomeIntent(): PendingIntent {
        val intent = Intent(context, HomeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** Room IDs are Longs; a phone never holds anywhere near Int.MAX_VALUE medicines. */
    private fun notificationId(medicationId: Long): Int = medicationId.toInt()

    private companion object {
        /** Identifies the channel to Android; never change it, or the patient's choices are lost. */
        const val CHANNEL_ID = "dose_reminders"

        /** Marks the app's reminder notifications, so removing them leaves any others alone. */
        const val TAG = "dose_reminder"
    }
}
