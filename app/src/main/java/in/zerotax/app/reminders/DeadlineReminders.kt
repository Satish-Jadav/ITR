package `in`.zerotax.app.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import `in`.zerotax.app.MainActivity
import `in`.zerotax.core.taxengine.calendar.TaxDeadlineCalendar
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Local reminders for tax deadlines: one 3 days before each date and one on the day, at 9 am.
 * Only the next reminder is ever scheduled; each one schedules the one after it. Nothing
 * leaves the device.
 */
object DeadlineReminders {
    private const val PREFS = "zerotax_deadline_reminders"
    private const val KEY_ENABLED = "enabled"
    private const val CHANNEL_ID = "tax_deadlines"
    private const val REQUEST_CODE = 4021
    const val ACTION_REMIND = "in.zerotax.app.action.DEADLINE_REMINDER"
    const val EXTRA_TITLE = "title"
    const val EXTRA_TEXT = "text"
    private val REMINDER_TIME: LocalTime = LocalTime.of(9, 0)

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    /** Android 13 and later need the user's permission to show notifications. */
    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) scheduleNext(context, LocalDate.now()) else cancel(context)
    }

    /** Schedules the first reminder after [after], replacing any already set. */
    fun scheduleNext(context: Context, after: LocalDate) {
        val reminder = TaxDeadlineCalendar.nextReminder(after) ?: return
        val d = reminder.deadline
        val daysLeft = TaxDeadlineCalendar.daysUntil(reminder.remindOn, d)
        val title = if (daysLeft == 0L) "${d.title}: today" else "${d.title}: in $daysLeft days"
        val intent = Intent(context, DeadlineReminderReceiver::class.java)
            .setAction(ACTION_REMIND)
            .putExtra(EXTRA_TITLE, title)
            .putExtra(EXTRA_TEXT, d.detail)
        val pending = PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val atMillis = reminder.remindOn.atTime(REMINDER_TIME).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        // An inexact alarm is enough for a reminder and needs no exact-alarm permission.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
    }

    fun cancel(context: Context) {
        val intent = Intent(context, DeadlineReminderReceiver::class.java).setAction(ACTION_REMIND)
        val pending = PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        context.getSystemService(AlarmManager::class.java)?.cancel(pending)
        pending.cancel()
    }

    fun show(context: Context, title: String, text: String) {
        if (!canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Tax deadlines", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Reminders before advance tax and return deadlines"
            }
        )
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(REQUEST_CODE, notification)
    }
}

/** Shows a due reminder and sets the next one; after a restart or update, sets the next one again. */
class DeadlineReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!DeadlineReminders.isEnabled(context)) return
        when (intent.action) {
            DeadlineReminders.ACTION_REMIND -> {
                DeadlineReminders.show(
                    context,
                    intent.getStringExtra(DeadlineReminders.EXTRA_TITLE).orEmpty(),
                    intent.getStringExtra(DeadlineReminders.EXTRA_TEXT).orEmpty()
                )
                DeadlineReminders.scheduleNext(context, LocalDate.now())
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                DeadlineReminders.scheduleNext(context, LocalDate.now())
        }
    }
}
