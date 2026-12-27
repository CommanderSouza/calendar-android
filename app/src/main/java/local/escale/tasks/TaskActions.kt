// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.util.Log
import org.dmfs.rfc5545.DateTime
import org.dmfs.rfc5545.recur.InvalidRecurrenceRuleException
import org.dmfs.rfc5545.recur.RecurrenceRule
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

/**
 * What a tap does to a task and to its subtasks. Each answers how the tasks were before, for [TaskStore.restore].
 */
object TaskActions {
    private const val TAG = "TaskActions"

    /** Completes a task with its subtasks. One that repeats moves to its next date instead, and its subtasks are open again. */
    fun complete(store: TaskStore, id: Long, now: Long = System.currentTimeMillis()): List<Task> = store.all {
        val task = task(id)?.takeIf { !it.done } ?: return@all emptyList()
        val below = below(id)
        val next = next(task, now)
        if (next == null) {
            (below.filter { !it.done } + task).onEach { save(it.copy(completed = now, snoozed = 0)) }
        } else {
            save(next)
            val moved = Duration.between(date(task, now).local, date(next, now).local)
            listOf(task) + below.onEach { save(it.moved(moved).copy(completed = 0, snoozed = 0)) }
        }
    }

    /** Opens a completed task again, and those above it: an open task is not a part of a completed one. */
    fun reopen(store: TaskStore, id: Long): List<Task> = store.all {
        generateSequence(task(id)) { task(it.parent) }.take(100).toList().filter { it.done }.onEach { save(it.copy(completed = 0)) }
    }

    /** Deletes a task with its subtasks. */
    fun delete(store: TaskStore, id: Long): List<Task> = store.all {
        val tasks = listOfNotNull(task(id)) + below(id)
        tasks.asReversed().forEach { deleteTask(it.id) }
        tasks
    }

    private fun date(task: Task, now: Long) = task.due ?: task.start ?: TaskDate.of(LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneId.systemDefault()))

    private fun Task.moved(by: Duration): Task {
        fun TaskDate.moved() = if (allDay) TaskDate.of(local.plus(by).toLocalDate()) else TaskDate.of(local.plus(by))
        return copy(
            due = due?.moved(), start = start?.moved(),
            reminders = reminders.map { if (it.kind == TaskReminder.Kind.At) it.copy(value = TaskDate(it.value, false).moved().millis) else it },
        )
    }

    /**
     * A task that repeats at the next date that its rule gives, not before today: what was missed is not made up for.
     * Null when it does not repeat, or not any more.
     */
    internal fun next(task: Task, now: Long): Task? {
        if (!task.repeats) return null
        val from = date(task, now)
        val today = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneId.systemDefault())
        try {
            val rule = RecurrenceRule(task.recurrence, RecurrenceRule.RfcMode.RFC5545_LAX)
            rule.until?.let { rule.until = until(it, from) }
            val zone = TimeZone.getDefault()
            val dates = rule.iterator(from.local.run { if (from.allDay) DateTime(year, monthValue - 1, dayOfMonth) else DateTime(zone, from.millis) })
            var passed = 0
            while (dates.hasNext()) {
                val date = TaskDate(dates.nextMillis(), from.allDay)
                if (date.millis <= from.millis || date.day < today) {
                    passed++
                    continue
                }
                // Each date that is over counts, and this one at least.
                rule.count?.let { rule.count = maxOf(1, it - maxOf(1, passed)) }
                val by = Duration.between(from.local, date.local)
                val moved = task.moved(by)
                return moved.copy(due = if (task.due == null && task.start == null) date else moved.due, recurrence = if (rule.count == null) task.recurrence else rule.toString(), completed = 0, snoozed = 0)
            }
        } catch (e: InvalidRecurrenceRuleException) {
            Log.w(TAG, "A task repeats in a way that is not known", e)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "A task repeats in a way that is not known", e)
        }
        return null
    }

    /** The end of a rule as a day or a time, whichever the task's date is. */
    private fun until(until: DateTime, from: TaskDate): DateTime {
        if (until.isAllDay == from.allDay) return until
        if (from.allDay) {
            val day = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(until.timestamp), if (until.isFloating) ZoneOffset.UTC else ZoneId.systemDefault())
            return DateTime(day.year, day.monthValue - 1, day.dayOfMonth)
        }
        val end = LocalDateTime.of(until.year, until.month + 1, until.dayOfMonth, 23, 59, 59)
        return DateTime(DateTime.UTC, end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
    }
}
