// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.util.Log
import androidx.core.net.toUri
import com.android.calendar.Utils
import com.android.calendar.settings.GeneralPreferences
import ws.xsoh.etar.BuildConfig
import ws.xsoh.etar.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.JulianFields
import kotlin.concurrent.thread

/**
 * The tasks among the events.
 *
 * The views, the search and the widgets read events as rows of Android's calendar store, so tasks with a due date are
 * added there as rows of the same columns.
 */
object Tasks {
    private const val TAG = "Tasks"

    const val KEY_SHOW = "preferences_show_tasks"
    const val KEY_COMPLETED = "preferences_tasks_completed"

    /** What tells of every change. */
    @JvmField
    val CONTENT: Uri = "content://${BuildConfig.APPLICATION_ID}.tasks".toUri()

    /** Whether tasks are shown among the events. */
    @JvmStatic
    fun isShown(context: Context) = GeneralPreferences.getSharedPreferences(context)!!.getBoolean(KEY_SHOW, true)

    // ---- Changes ----

    private val main = Handler(Looper.getMainLooper())
    private var follow: Runnable? = null

    /** After something was written: tells the screens and Escale, and a moment later, once for many changes, the reminders and the widgets. */
    fun changed(context: Context) {
        val app = context.applicationContext
        app.contentResolver.notifyChange(CONTENT, null)
        synchronized(this) {
            follow?.let(main::removeCallbacks)
            follow = Runnable {
                Utils.sendUpdateWidgetIntent(app)
                thread(name = "task reminders") { TaskReminders.update(app) }
            }.also { main.postDelayed(it, 500) }
        }
    }

    /** What a search for [text] is in SQL. */
    internal fun like(text: String) = "%" + text.trim().replace(Regex("[\\\\%_]")) { "\\" + it.value } + "%"

    // ---- Event ids ----

    // A task has its own id as an event, far below those that Android and Calendar use.
    private fun eventId(task: Long) = Long.MIN_VALUE + task

    @JvmStatic
    fun isTask(eventId: Long) = eventId < Long.MIN_VALUE / 2

    @JvmStatic
    fun taskId(eventId: Long) = eventId - Long.MIN_VALUE

    /** The name of a task without the sign it has as an event, for lists that draw its box. */
    @JvmStatic
    fun title(context: Context, title: String, done: Boolean) = title.removePrefix(context.getString(if (done) R.string.task_done else R.string.task_open, ""))

    // ---- Tasks as rows of events ----

    /**
     * [events] and the tasks from [startDay] to [endDay], both Julian. Not on the main thread. When there are no
     * tasks, or something fails, it is [events] itself.
     *
     * @param projection the columns of [events]
     * @param order the columns that [events] is sorted by, with a minus in front of descending ones
     * @param search only tasks with this in the title or notes
     * @param allDay only tasks that are due on a day (true) or at a time (false)
     */
    @JvmStatic
    @JvmOverloads
    fun add(context: Context, events: Cursor?, projection: Array<String>, startDay: Int, endDay: Int, order: Array<String>, search: String? = null, allDay: Boolean? = null): Cursor? {
        if (events == null) return null
        try {
            if (!isShown(context)) return events
            val rows = MatrixCursor(projection)
            // A day more on both sides, as the calendar may be in another time zone than the device.
            for (row in rows(context, startDay - 1, endDay + 1, search)) {
                if (allDay != null && (row[Instances.ALL_DAY] == 1) != allDay) continue
                if (row[Instances.START_DAY] as Int in startDay..endDay) rows.addRow(projection.map { row[it.substringAfterLast(" AS ")] })
            }
            return if (rows.count == 0) events else MergedCursor(events, rows, order)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not read the tasks", e)
            return events
        }
    }

    private fun rows(context: Context, startDay: Int, endDay: Int, search: String?): List<Map<String, Any?>> {
        val where = mutableListOf("due<>0", "due>=?", "due<?")
        val args = listOf(day(startDay), day(endDay + 1)).map { it.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli().toString() }.toMutableList()
        if (!GeneralPreferences.getSharedPreferences(context)!!.getBoolean(KEY_COMPLETED, true)) where += "completed=0"
        if (!search.isNullOrBlank()) {
            where += TasksProvider.SEARCH
            args += listOf(like(search), like(search))
        }
        val store = TaskStore.of(context)
        val tasks = store.tasks(where.joinToString(" AND "), *args.toTypedArray())
        if (tasks.isEmpty()) return emptyList()
        val lists = store.lists().associateBy { it.id }
        val calendar = Utils.getTimeZone(context, null)
        return tasks.map { row(it, it.due!!, lists[it.list], context, calendar) }
    }

    private fun row(task: Task, due: TaskDate, list: TaskList?, context: Context, calendar: String): Map<String, Any?> {
        val at = Instant.ofEpochMilli(due.millis).atZone(if (due.allDay) ZoneOffset.UTC else ZoneId.of(calendar))
        val day = at.toLocalDate()
        // All-day events are in UTC. One with a time has no length: it is due then.
        val end = if (due.allDay) day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else due.millis
        val minute = if (due.allDay) 0 else at.hour * 60 + at.minute
        val julian = day.getLong(JulianFields.JULIAN_DAY).toInt()
        return mapOf(
            Instances._ID to eventId(task.id),
            Instances.EVENT_ID to eventId(task.id),
            Instances.TITLE to context.getString(if (task.done) R.string.task_done else R.string.task_open, task.title),
            Instances.EVENT_LOCATION to list?.title.orEmpty(),
            Instances.DISPLAY_COLOR to (list?.color?.takeIf { it != 0 } ?: context.getColor(R.color.escale_primary)),
            Instances.ALL_DAY to if (due.allDay) 1 else 0,
            "dispAllday" to if (due.allDay) 1 else 0,
            Instances.EVENT_TIMEZONE to calendar,
            Instances.BEGIN to due.millis,
            Instances.END to end,
            Instances.START_DAY to julian,
            Instances.END_DAY to julian,
            Instances.START_MINUTE to minute,
            Instances.END_MINUTE to if (due.allDay) 1440 else minute,
            Instances.HAS_ALARM to 0,
            Instances.RRULE to null,
            Instances.RDATE to null,
            // Shown struck through.
            Instances.STATUS to if (task.done) Events.STATUS_CANCELED else Events.STATUS_CONFIRMED,
            Instances.SELF_ATTENDEE_STATUS to 0,
            Events.ORGANIZER to "",
            Events.OWNER_ACCOUNT to "",
            Events.CAN_ORGANIZER_RESPOND to 1,
            Events.GUESTS_CAN_MODIFY to 0,
        )
    }

    private fun day(julian: Int): LocalDate = LocalDate.EPOCH.with(JulianFields.JULIAN_DAY, julian.toLong())
}
