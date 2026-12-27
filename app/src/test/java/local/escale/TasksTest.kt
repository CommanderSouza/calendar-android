// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.core.content.contentValuesOf
import androidx.test.core.app.ApplicationProvider
import local.escale.tasks.Task
import local.escale.tasks.TaskActions
import local.escale.tasks.TaskDate
import local.escale.tasks.TaskReceiver
import local.escale.tasks.TaskReminder
import local.escale.tasks.TaskReminders
import local.escale.tasks.TaskRow
import local.escale.tasks.TaskStore
import local.escale.tasks.Tasks
import local.escale.tasks.TasksProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder
import ws.xsoh.etar.R
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.TimeZone

/** What happens to tasks: completing, repeating, reminding, and what Escale may do. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TasksTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val zone = TimeZone.getDefault()
    private lateinit var store: TaskStore

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Sao_Paulo"))
        store = SampleTasks.store()
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(zone)
        ShadowBinder.reset()
    }

    private fun day(text: String) = TaskDate.of(LocalDate.parse(text))
    private fun time(text: String) = TaskDate.of(LocalDateTime.parse(text))
    private fun add(task: Task) = store.save(task.copy(list = 1))
    private fun next(task: Task, now: String) = TaskActions.next(task, time(now).millis)

    // ---- Repeating ----

    @Test
    fun repeats() {
        assertEquals(day("2026-03-02"), next(Task(due = day("2026-03-01"), recurrence = "FREQ=DAILY"), "2026-03-01T10:00")!!.due)
        assertEquals(time("2026-03-08T18:00"), next(Task(due = time("2026-03-01T18:00"), recurrence = "FREQ=WEEKLY"), "2026-03-01T10:00")!!.due)
        // What was missed is not made up for.
        assertEquals(day("2026-03-10"), next(Task(due = day("2026-03-01"), recurrence = "FREQ=DAILY"), "2026-03-10T10:00")!!.due)
        assertEquals(day("2026-05-31"), next(Task(due = day("2026-03-31"), recurrence = "FREQ=MONTHLY"), "2026-03-31T10:00")!!.due)
        assertNull(next(Task(due = day("2026-03-01")), "2026-03-01T10:00"))
        assertNull(next(Task(due = day("2026-03-01"), recurrence = "FREQ=NEVER"), "2026-03-01T10:00"))
        // Without a date it starts today.
        assertEquals(day("2026-03-02"), next(Task(recurrence = "FREQ=DAILY"), "2026-03-01T10:00")!!.due)
    }

    @Test
    fun repeatsAtTheSameHourWhenTheClocksChange() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Lisbon"))
        val next = next(Task(due = time("2026-03-28T18:00"), start = time("2026-03-28T08:00"), recurrence = "FREQ=DAILY"), "2026-03-28T19:00")!!
        assertEquals(time("2026-03-29T18:00"), next.due)
        assertEquals(time("2026-03-29T08:00"), next.start)
    }

    @Test
    fun ends() {
        val counted = next(Task(due = day("2026-03-01"), recurrence = "FREQ=DAILY;COUNT=2"), "2026-03-01T10:00")!!
        assertTrue(counted.recurrence, "COUNT=1" in counted.recurrence)
        assertNull(next(counted, "2026-03-02T10:00"))
        for (until in listOf("20260302", "20260302T235959Z")) {
            val task = Task(due = day("2026-03-01"), recurrence = "FREQ=DAILY;UNTIL=$until")
            val last = next(task, "2026-03-01T10:00")!!
            assertEquals(day("2026-03-02"), last.due)
            assertNull(next(last, "2026-03-02T10:00"))
            val timed = next(task.copy(due = time("2026-03-01T10:00")), "2026-03-01T10:00")!!
            assertEquals(time("2026-03-02T10:00"), timed.due)
            assertNull(next(timed, "2026-03-02T10:00"))
        }
    }

    // ---- Completing ----

    @Test
    fun completesWithSubtasks() {
        val top = add(Task(title = "a"))
        val middle = add(Task(title = "b", parent = top))
        val low = add(Task(title = "c", parent = middle))
        val before = TaskActions.complete(store, top)
        assertTrue(listOf(top, middle, low).all { store.task(it)!!.done })
        store.restore(before)
        assertTrue(listOf(top, middle, low).none { store.task(it)!!.done })
        assertEquals(top, store.task(middle)!!.parent)
        // Open again, and so is what it is a part of.
        TaskActions.complete(store, top)
        TaskActions.reopen(store, low)
        assertTrue(listOf(top, middle, low).none { store.task(it)!!.done })
    }

    @Test
    fun repeatingOpensSubtasksAgain() {
        val today = TaskDate.of(LocalDate.now())
        val top = add(Task(title = "a", due = today, recurrence = "FREQ=WEEKLY"))
        val low = add(Task(title = "b", parent = top, due = today, completed = 5))
        TaskActions.complete(store, top)
        assertEquals(TaskDate.of(LocalDate.now().plusWeeks(1)), store.task(top)!!.due)
        assertTrue(!store.task(top)!!.done && !store.task(low)!!.done)
        assertEquals(TaskDate.of(LocalDate.now().plusWeeks(1)), store.task(low)!!.due)
    }

    @Test
    fun deletesAndRestores() {
        val top = add(Task(title = "a"))
        val low = add(Task(title = "b", parent = top))
        val created = store.task(top)!!.created
        val gone = TaskActions.delete(store, top)
        assertTrue(store.tasks().isEmpty())
        store.restore(gone)
        assertEquals(created, store.task(top)!!.created)
        assertEquals(top, store.task(low)!!.parent)
        TaskActions.delete(store, low)
        // An id is never given again.
        assertTrue(add(Task(title = "c")) > low)
    }

    // ---- The page ----

    @Test
    fun rows() {
        SampleTasks.use()
        val rows = TaskRow.of(TaskStore.of(context).tasks(), emptyMap(), done = true, now = System.currentTimeMillis())
        val sections = rows.filterIsInstance<TaskRow.Section>().map { it.title }
        assertEquals(listOf(R.string.task_overdue, R.string.task_today, R.string.task_tomorrow, R.string.task_later, R.string.task_no_date, R.string.task_completed), sections)
        assertEquals(1, rows.filterIsInstance<TaskRow.Item>().first { it.task.title == "Book the hotel" }.depth)
        val open = TaskRow.of(TaskStore.of(context).tasks(), emptyMap(), done = false, now = System.currentTimeMillis())
        assertTrue(open.none { it is TaskRow.Item && it.task.done })
    }

    // ---- Reminding ----

    private val notifications = context.getSystemService(NotificationManager::class.java)
    private fun shown() = notifications.activeNotifications.map { it.notification.extras.getCharSequence("android.title").toString() }
    private fun alarm() = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.singleOrNull()?.triggerAtMs

    @Test
    fun reminds() {
        val now = System.currentTimeMillis()
        TaskReminders.update(context, now)
        val due = TaskDate(now + 3_600_000, false)
        val id = add(Task(title = "a", due = due, reminders = listOf(TaskReminder(TaskReminder.Kind.FromDue, -600_000), TaskReminder(TaskReminder.Kind.FromDue, 0))))
        add(Task(title = "late", due = TaskDate(now - 60_000, false), reminders = listOf(TaskReminder(TaskReminder.Kind.FromDue, 0))))
        TaskReminders.update(context, now + 1000)
        assertEquals(emptyList<String>(), shown())
        assertEquals(due.millis - 600_000, alarm())
        TaskReminders.update(context, due.millis - 599_000)
        assertEquals(listOf("a"), shown())
        assertEquals(due.millis, alarm())
        notifications.cancelAll()
        // Once each.
        TaskReminders.update(context, due.millis - 598_000)
        assertEquals(emptyList<String>(), shown())
        TaskReminders.update(context, due.millis + 1)
        assertEquals(listOf("a"), shown())
        assertNull(alarm())
        // Gone with the task.
        TaskActions.complete(store, id)
        TaskReminders.update(context, due.millis + 2)
        assertEquals(emptyList<String>(), shown())
    }

    @Test
    fun remindsOfDays() {
        val task = Task(due = day("2026-03-01"), reminders = listOf(TaskReminder(TaskReminder.Kind.FromDue, 9 * 3_600_000L), TaskReminder(TaskReminder.Kind.FromDue, -15 * 3_600_000L)))
        assertEquals(listOf(time("2026-03-01T09:00").millis, time("2026-02-28T09:00").millis), TaskReminders.times(task))
        assertEquals(emptyList<Long>(), TaskReminders.times(task.copy(completed = 1)))
        val repeated = Task(reminders = listOf(TaskReminder(TaskReminder.Kind.At, 1000, 2, 60_000)))
        assertEquals(listOf(1000L, 61_000L, 121_000L), TaskReminders.times(repeated))
    }

    @Test
    fun notificationButtons() {
        val now = System.currentTimeMillis()
        val id = add(Task(title = "a", due = TaskDate(now, false), reminders = listOf(TaskReminder(TaskReminder.Kind.FromDue, 0))))
        send(TaskReceiver.SNOOZE, id) { store.task(id)!!.snoozed > now }
        val snoozed = store.task(id)!!.snoozed
        // Nothing for Escale to sync.
        assertEquals(store.task(id)!!.created, store.task(id)!!.modified)
        TaskReminders.update(context, snoozed + 1)
        assertEquals(listOf("a"), shown())
        send(TaskReceiver.COMPLETE, id) { store.task(id)!!.done }
        assertEquals(emptyList<String>(), shown())
    }

    private fun send(action: String, id: Long, until: () -> Boolean) {
        TaskReceiver().onReceive(context, Intent(action).putExtra(TaskReceiver.TASK, id))
        repeat(100) { shadowOf(Looper.getMainLooper()).idle(); if (until()) return; Thread.sleep(20) }
        throw AssertionError("$action did nothing")
    }

    // ---- Escale ----

    private val provider get() = Robolectric.buildContentProvider(TasksProvider::class.java).create("${context.packageName}.tasks").get()
    private fun uri(path: String): Uri = Uri.parse("${Tasks.CONTENT}/$path")
    private fun count(path: String) = provider.query(uri(path), null, null, null, null).use { it.count }

    @Test
    fun answers() {
        SampleTasks.use()
        assertEquals(2, count("lists"))
        assertEquals(1, count("lists/1"))
        assertEquals(9, count("tasks"))
        assertEquals(2, count("tasks?list_id=2"))
        assertEquals(1, count("tasks?search=MILK"))
        assertEquals(0, count("tasks?search=%25"))
        assertEquals(2, count("tasks?completed=1"))
        val today = TaskDate.of(LocalDate.now()).millis
        assertEquals(2, count("tasks?due_from=$today&due_until=${today + 1}"))
    }

    @Test
    fun writes() {
        val list = provider.insert(uri("lists"), contentValuesOf("title" to "Work", "color" to 5, "account" to "Me", "key" to "a|b"))!!.lastPathSegment!!
        val values = ContentValues(Task(title = "x", due = day("2026-03-01"), tags = listOf("t")).toValues()).apply { listOf("_id", "created", "modified", "snoozed").forEach(::remove); put("list_id", list) }
        val task = provider.insert(uri("tasks"), values)!!
        val id = task.lastPathSegment!!.toLong()
        assertEquals("x", store.task(id)!!.title)
        assertEquals(1, provider.update(task, contentValuesOf("completed" to 7L), null, null))
        assertEquals(7L, store.task(id)!!.completed)
        assertEquals(listOf("t"), store.task(id)!!.tags)
        val child = store.save(Task(list = list.toLong(), title = "y", parent = id))
        assertEquals(1, provider.delete(task, null, null))
        assertEquals(0L, store.task(child)!!.parent)
        assertEquals(0, provider.update(task, contentValuesOf("title" to "z"), null, null))
        assertThrows(IllegalArgumentException::class.java) { provider.insert(uri("tasks"), contentValuesOf("_id" to 9L)) }
        provider.delete(uri("lists/$list"), null, null)
        assertNull(store.task(child))
    }

    @Test
    fun refusesOthers() {
        ShadowBinder.setCallingUid(android.os.Process.myUid() + 1)
        assertThrows(SecurityException::class.java) { count("tasks") }
        assertThrows(SecurityException::class.java) { provider.delete(uri("lists/1"), null, null) }
        ShadowBinder.reset()
        assertNotNull(store.list(1))
    }
}
