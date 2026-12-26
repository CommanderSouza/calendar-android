// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.util.Log
import androidx.core.content.contentValuesOf
import androidx.core.net.toUri
import com.android.calendar.Utils
import com.android.calendar.settings.GeneralPreferences
import ws.xsoh.etar.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.JulianFields

/**
 * The tasks of Tasks.org among the events. They stay in Tasks.org, which other apps read and change since 15.12:
 * https://github.com/tasks/tasks/blob/main/CONTENT_PROVIDER.md
 *
 * The views, the search and the widgets read events as rows of Android's calendar store, so tasks with a due date are
 * added there as rows of the same columns.
 */
object Tasks {
    private const val TAG = "Tasks"
    private const val AUTHORITY = "org.tasks.api"
    private const val PACKAGE = "org.tasks"
    private const val PAGE = 1000

    const val KEY_SHOW = "preferences_tasks"
    const val KEY_COMPLETED = "preferences_tasks_completed"

    @JvmField
    val CONTENT: Uri = "content://$AUTHORITY/v0".toUri()
    private val TASKS: Uri = Uri.withAppendedPath(CONTENT, "tasks")

    @JvmField
    val PERMISSIONS = arrayOf("org.tasks.permission.READ_TASKS", "org.tasks.permission.WRITE_TASKS")

    /** @param due the time, or the start of the day in the device's time zone when [allDay] */
    data class Task(val id: Long, val title: String, val notes: String, val list: Long, val due: Long, val allDay: Boolean, val completed: Boolean, val repeats: Boolean, val readOnly: Boolean)

    data class TaskList(val title: String, val color: Int)

    /** Whether there is a Tasks.org new enough. */
    @JvmStatic
    fun isInstalled(context: Context) = context.packageManager.resolveContentProvider(AUTHORITY, 0)?.packageName == PACKAGE

    fun isAllowed(context: Context) = PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Whether tasks are shown: someone turned them on, and Tasks.org may be read. */
    @JvmStatic
    fun isShown(context: Context) = GeneralPreferences.getSharedPreferences(context)!!.getBoolean(KEY_SHOW, false) && isInstalled(context) && isAllowed(context)

    // ---- Event ids ----

    // A task has its own id as an event, far below those that Android and Calendar use.
    private fun eventId(task: Long) = Long.MIN_VALUE + task

    @JvmStatic
    fun isTask(eventId: Long) = eventId < Long.MIN_VALUE / 2

    @JvmStatic
    fun taskId(eventId: Long) = eventId - Long.MIN_VALUE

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
        val device = ZoneId.systemDefault()
        val uri = TASKS.buildUpon()
            .appendQueryParameter("due_after", (day(startDay).atStartOfDay(device).toInstant().toEpochMilli() - 1).toString())
            .appendQueryParameter("due_before", day(endDay + 1).atStartOfDay(device).toInstant().toEpochMilli().toString())
        if (!GeneralPreferences.getSharedPreferences(context)!!.getBoolean(KEY_COMPLETED, true)) uri.appendQueryParameter("completed", "0")
        if (!search.isNullOrBlank()) uri.appendQueryParameter("search", search)
        val tasks = query(context, uri.build()) { task() }
        if (tasks.isEmpty()) return emptyList()
        val lists = lists(context)
        val calendar = Utils.getTimeZone(context, null)
        return tasks.map { row(it, lists[it.list], context, calendar) }
    }

    private fun row(task: Task, list: TaskList?, context: Context, calendar: String): Map<String, Any?> {
        val at = Instant.ofEpochMilli(task.due).atZone(if (task.allDay) ZoneId.systemDefault() else ZoneId.of(calendar))
        val day = at.toLocalDate()
        // All-day events are in UTC. One with a time has no length: it is due then.
        val begin = if (task.allDay) day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else task.due
        val end = if (task.allDay) day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else task.due
        val minute = if (task.allDay) 0 else at.hour * 60 + at.minute
        val julian = day.getLong(JulianFields.JULIAN_DAY).toInt()
        return mapOf(
            Instances._ID to eventId(task.id),
            Instances.EVENT_ID to eventId(task.id),
            Instances.TITLE to context.getString(if (task.completed) R.string.task_done else R.string.task_open, task.title),
            Instances.EVENT_LOCATION to list?.title.orEmpty(),
            Instances.DISPLAY_COLOR to (list?.color?.takeIf { it != 0 } ?: context.getColor(R.color.escale_primary)),
            Instances.ALL_DAY to if (task.allDay) 1 else 0,
            "dispAllday" to if (task.allDay) 1 else 0,
            Instances.EVENT_TIMEZONE to calendar,
            Instances.BEGIN to begin,
            Instances.END to end,
            Instances.START_DAY to julian,
            Instances.END_DAY to julian,
            Instances.START_MINUTE to minute,
            Instances.END_MINUTE to if (task.allDay) 1440 else minute,
            Instances.HAS_ALARM to 0,
            Instances.RRULE to null,
            Instances.RDATE to null,
            // Shown struck through.
            Instances.STATUS to if (task.completed) Events.STATUS_CANCELED else Events.STATUS_CONFIRMED,
            Instances.SELF_ATTENDEE_STATUS to 0,
            Events.ORGANIZER to "",
            Events.OWNER_ACCOUNT to "",
            Events.CAN_ORGANIZER_RESPOND to 1,
            Events.GUESTS_CAN_MODIFY to 0,
        )
    }

    private fun day(julian: Int): LocalDate = LocalDate.EPOCH.with(JulianFields.JULIAN_DAY, julian.toLong())

    // ---- One task ----

    /** Null when it is gone. */
    fun task(context: Context, id: Long): Pair<Task, TaskList?>? {
        val task = query(context, TASKS.buildUpon().appendQueryParameter("_id", id.toString()).build()) { task() }.firstOrNull() ?: return null
        return task to lists(context)[task.list]
    }

    /** Tasks.org moves a task that repeats to its next date instead. */
    fun complete(context: Context, id: Long, completed: Boolean) {
        context.contentResolver.update(Uri.withAppendedPath(TASKS, id.toString()), contentValuesOf("completed_at" to if (completed) System.currentTimeMillis() else 0L), null, null)
    }

    /** Opens the task in Tasks.org. */
    fun view(context: Context, id: Long) = open(context, Uri.withAppendedPath(TASKS, id.toString()))

    /** Opens a new task in Tasks.org. */
    @JvmStatic
    fun create(context: Context) = open(context, TASKS)

    private fun open(context: Context, uri: Uri) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(PACKAGE))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Tasks.org can not show $uri", e)
        }
    }

    // ---- The interface ----

    private fun lists(context: Context) = query(context, Uri.withAppendedPath(CONTENT, "lists")) { long("_id") to TaskList(string("title"), long("color").toInt()) }.toMap()

    private fun Cursor.task() = Task(
        id = long("_id"), title = string("title"), notes = string("notes"), list = long("list_id"), due = long("due_date"), allDay = long("due_all_day") != 0L,
        completed = long("completed_at") > 0, repeats = string("recurrence").isNotEmpty(), readOnly = long("is_read_only") != 0L,
    )

    private fun <T> query(context: Context, uri: Uri, row: Cursor.() -> T): List<T> {
        val rows = mutableListOf<T>()
        while (true) {
            val page = uri.buildUpon().appendQueryParameter("limit", PAGE.toString()).appendQueryParameter("offset", rows.size.toString()).build()
            val more = context.contentResolver.query(page, null, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) rows += cursor.row()
                cursor.count > 0 && rows.size < cursor.extras.getInt(ContentResolver.EXTRA_TOTAL_COUNT)
            }
            if (more != true) return rows
        }
    }

    private fun Cursor.long(column: String) = getLong(getColumnIndexOrThrow(column))
    private fun Cursor.string(column: String): String = getString(getColumnIndexOrThrow(column)).orEmpty()
}
