// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import local.escale.tasks.Task
import local.escale.tasks.TaskDate
import local.escale.tasks.TaskList
import local.escale.tasks.TaskReminder
import local.escale.tasks.TaskStore
import java.time.LocalDate
import java.time.LocalTime

/** Made-up tasks around today. The ids are 1, 2, 3 and so on. */
object SampleTasks {
    /** An empty store, with the list that is always there. */
    fun store(): TaskStore {
        TaskStore.forget()
        return TaskStore.of(ApplicationProvider.getApplicationContext<Context>())
    }

    fun date(day: Long, time: String? = null): TaskDate = LocalDate.now().plusDays(day).let { if (time == null) TaskDate.of(it) else TaskDate.of(it.atTime(LocalTime.parse(time))) }

    fun clear() = store().run { writableDatabase.delete("tasks", null, null) }

    fun use() = store().run {
        updateList(1, TaskList(1, "Home", 0xFFB3541E.toInt()).toValues())
        val office = insertList(TaskList(0, "Office", 0xFF6A4FBF.toInt(), "Disroot", "a|/office/").toValues())
        val at9 = listOf(TaskReminder(TaskReminder.Kind.FromDue, 9 * 3_600_000L))
        save(Task(list = 1, title = "Buy milk", due = date(0), notes = "Two litres, and bread for tomorrow.", tags = listOf("market"), reminders = at9, priority = 2))
        save(Task(list = office, title = "Send the report", due = date(0, "23:30"), priority = 3, reminders = listOf(TaskReminder(TaskReminder.Kind.FromDue, -600_000))))
        save(Task(list = 1, title = "Water the plants", due = date(1, "18:00"), recurrence = "FREQ=DAILY"))
        save(Task(list = 1, title = "Pay the rent", due = date(0), completed = System.currentTimeMillis()))
        save(Task(list = 1, title = "Call the plumber", due = date(5)))
        val trip = save(Task(list = 1, title = "Plan the trip", priority = 1))
        save(Task(list = 1, title = "Book the hotel", parent = trip))
        save(Task(list = 1, title = "Renew the passport", parent = trip, completed = System.currentTimeMillis()))
        save(Task(list = office, title = "Order paper", due = date(-2)))
    }
}
