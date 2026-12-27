// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.core.content.getSystemService
import com.android.calendar.Utils
import com.android.calendar.settings.GeneralPreferences
import ws.xsoh.etar.R
import kotlin.concurrent.thread

/** Reminds of tasks: one alarm for the next reminder, and a notification for each task whose time came. */
object TaskReminders {
    const val CHANNEL = "tasks"
    private const val TAG = "task"
    private const val DUE = "due"
    private const val KEY_LAST = "task_reminders_last"

    /** A reminder that is older, as after the phone was off, comes no more. */
    private const val LATE = 24 * 60 * 60_000L

    /** The times at which [task] reminds. */
    internal fun times(task: Task): List<Long> {
        if (task.done) return emptyList()
        return task.reminders.flatMap { reminder ->
            val first = when (reminder.kind) {
                TaskReminder.Kind.At -> reminder.value
                TaskReminder.Kind.FromDue -> task.due?.let { from(it, reminder.value) }
                TaskReminder.Kind.FromStart -> task.start?.let { from(it, reminder.value) }
            } ?: return@flatMap emptyList()
            (0..reminder.repeat.coerceIn(0, 100)).map { first + it * reminder.interval }
        }
    }

    /** From a day it is counted by the clock: 9 hours is 9 o'clock, also when the clocks change. */
    private fun from(date: TaskDate, offset: Long) = if (date.allDay) TaskDate.of(date.local.plusNanos(offset * 1_000_000)).millis else date.millis + offset

    /** Reminds of what is due since the last time, takes away notifications of tasks that are done or moved, and sets the next alarm. Not on the main thread. */
    @Synchronized
    fun update(context: Context, now: Long = System.currentTimeMillis()) {
        val preferences = GeneralPreferences.getSharedPreferences(context)!!
        val last = preferences.getLong(KEY_LAST, now).coerceIn(now - LATE, now)
        val open = TaskStore.of(context).tasks("completed=0 AND (reminders<>'[]' OR snoozed<>0)")
        // One that was changed after the time of a reminder was looked at already.
        val due = open.filter { task -> task.snoozed in last + 1..now || times(task).any { it in last + 1..now && it > task.modified } }
        val next = open.flatMap { times(it) + it.snoozed }.filter { it > now }.minOrNull()
        preferences.edit { putLong(KEY_LAST, now) }

        val manager = context.getSystemService<NotificationManager>()!!
        val byId = open.associateBy { it.id.toInt() }
        for (shown in manager.activeNotifications) {
            if (shown.tag == TAG && byId[shown.id].let { it == null || (it.due?.millis ?: 0) != shown.notification.extras.getLong(DUE) }) manager.cancel(TAG, shown.id)
        }
        if (due.isNotEmpty()) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.preferences_tasks_category), NotificationManager.IMPORTANCE_HIGH))
            for (task in due) manager.notify(TAG, task.id.toInt(), notification(context, task))
        }

        val alarms = context.getSystemService<AlarmManager>()!!
        val alarm = PendingIntent.getBroadcast(context, 0, Intent(context, TaskReceiver::class.java).setAction(TaskReceiver.REMIND), PendingIntent.FLAG_IMMUTABLE)
        when {
            next == null -> alarms.cancel(alarm)
            Utils.canScheduleAlarms(context) -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm)
            else -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm)
        }
    }

    private fun notification(context: Context, task: Task) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.sym_task_alt_plain)
        .setColor(context.getColor(R.color.escale_primary))
        .setContentTitle(task.title.ifBlank { context.getString(R.string.no_title_label) })
        .setContentText(TaskText.summary(context, task, null))
        .setStyle(NotificationCompat.BigTextStyle().bigText(listOf(TaskText.summary(context, task, null).toString(), task.notes.trim()).filter { it.isNotEmpty() }.joinToString("\n")))
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .addExtras(android.os.Bundle().apply { putLong(DUE, task.due?.millis ?: 0) })
        .setContentIntent(PendingIntent.getActivity(context, task.id.toInt(), TaskEditActivity.edit(context, task.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .addAction(R.drawable.sym_check, context.getString(R.string.task_complete), action(context, TaskReceiver.COMPLETE, task))
        .apply { if (Utils.getDefaultSnoozeDelayMs(context) > 0) addAction(R.drawable.sym_schedule, context.getString(R.string.snooze_label), action(context, TaskReceiver.SNOOZE, task)) }
        .build()

    private fun action(context: Context, action: String, task: Task) = PendingIntent.getBroadcast(
        context, task.id.toInt(), Intent(context, TaskReceiver::class.java).setAction(action).putExtra(TaskReceiver.TASK, task.id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    internal fun dismiss(context: Context, id: Long) = context.getSystemService<NotificationManager>()!!.cancel(TAG, id.toInt())
}

/** The alarm, the buttons of the notifications, and whatever loses or moves the alarm: a start of the phone, an update, another time or time zone. */
class TaskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val action = intent.action
        // Only Calendar itself names a task, as nobody else may send these two.
        val id = intent.getLongExtra(TASK, 0)
        val wait = goAsync()
        thread(name = "task reminders") {
            try {
                when (action) {
                    COMPLETE -> {
                        TaskReminders.dismiss(app, id)
                        TaskActions.complete(TaskStore.of(app), id)
                        Tasks.changed(app)
                    }
                    SNOOZE -> {
                        TaskReminders.dismiss(app, id)
                        TaskStore.of(app).snooze(id, System.currentTimeMillis() + Utils.getDefaultSnoozeDelayMs(app))
                    }
                }
                TaskReminders.update(app)
            } finally {
                wait?.finish()
            }
        }
    }

    companion object {
        const val REMIND = "local.escale.tasks.REMIND"
        const val COMPLETE = "local.escale.tasks.COMPLETE"
        const val SNOOZE = "local.escale.tasks.SNOOZE"
        const val TASK = "task"
    }
}
