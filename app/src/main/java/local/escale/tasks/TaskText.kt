// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.text.style.ForegroundColorSpan
import androidx.core.text.color
import com.android.calendar.EventRecurrenceFormatter
import com.android.calendar.calendarcommon2.EventRecurrence
import com.android.calendar.calendarcommon2.Time
import com.android.calendar.event.EventViewUtils
import com.android.calendar.recurrencepicker.RecurrencePickerDialog
import ws.xsoh.etar.R
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/** What tasks say on the screen. */
object TaskText {
    private const val DAY = 24 * 60 * 60_000L

    fun day(context: Context, day: LocalDate): String {
        val today = LocalDate.now()
        return when (day) {
            today -> context.getString(R.string.task_today)
            today.plusDays(1) -> context.getString(R.string.task_tomorrow)
            else -> DateUtils.formatDateTime(context, TaskDate.of(day.atTime(12, 0)).millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL)
        }
    }

    fun time(context: Context, time: LocalTime): String = DateFormat.getTimeFormat(context).format(TaskDate.of(LocalDate.now().atTime(time)).millis)

    fun date(context: Context, date: TaskDate): String = day(context, date.day) + if (date.allDay) "" else ", " + time(context, date.local.toLocalTime())

    /** The date, the [list] when it is given, and the tags. */
    fun summary(context: Context, task: Task, list: TaskList?): CharSequence = SpannableStringBuilder().apply {
        fun part(text: String, color: Int? = null) {
            if (isNotEmpty()) append(" · ")
            if (color == null) append(text) else color(color) { append(text) }
        }
        task.due?.let { part(date(context, it), if (task.isOverdue(System.currentTimeMillis())) context.getColor(R.color.escale_error) else null) }
        if (task.repeats && !task.done) part(context.getString(R.string.task_repeats))
        if (list != null) {
            part("● ", list.color)
            append(list.title)
        }
        task.tags.forEach { part("#$it") }
    }

    /** How a task repeats, and whether the picker can show and change that. */
    fun repeat(context: Context, rule: String, from: TaskDate): Pair<String, Boolean> {
        if (rule.isEmpty()) return context.getString(R.string.task_repeat_none) to true
        return try {
            val parsed = EventRecurrence().apply { parse(rule) }
            parsed.startDate = Time().apply { set(TaskDate.of(from.local).millis) }
            val known = RecurrencePickerDialog.canHandleRecurrenceRule(parsed)
            (EventRecurrenceFormatter.getRepeatString(context, context.resources, parsed, true) ?: context.getString(R.string.task_repeats)) to known
        } catch (_: EventRecurrence.InvalidFormatException) {
            context.getString(R.string.task_repeats) to false
        }
    }

    fun reminder(context: Context, reminder: TaskReminder, due: TaskDate?, start: TaskDate?): String {
        val from = when (reminder.kind) {
            TaskReminder.Kind.At -> return date(context, TaskDate(reminder.value, false))
            TaskReminder.Kind.FromDue -> due
            TaskReminder.Kind.FromStart -> start
        }
        val text = if (from?.allDay == true) {
            val days = Math.floorDiv(reminder.value, DAY).toInt()
            val at = time(context, LocalTime.ofSecondOfDay(Math.floorMod(reminder.value, DAY) / 1000))
            val day = when {
                days == 0 -> context.getString(R.string.task_reminder_same_day)
                else -> label(context, days * 24 * 60)
            }
            "$day, $at"
        } else if (reminder.value == 0L) {
            context.getString(R.string.task_reminder_due)
        } else {
            label(context, (reminder.value / 60_000).toInt())
        }
        return if (reminder.kind == TaskReminder.Kind.FromStart) context.getString(R.string.task_reminder_start, text) else text
    }

    /** @param minutes less than 0 for before */
    private fun label(context: Context, minutes: Int) =
        context.getString(if (minutes < 0) R.string.reminder_before else R.string.reminder_after, EventViewUtils.constructReminderLabel(context, abs(minutes), false))
}
