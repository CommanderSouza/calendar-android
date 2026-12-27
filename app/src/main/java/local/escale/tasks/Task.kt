// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.content.ContentValues
import android.database.Cursor
import androidx.core.content.contentValuesOf
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** A day, or a time on it. A day is kept as its start in UTC, so that it stays the same day in every time zone. */
data class TaskDate(val millis: Long, val allDay: Boolean) {
    private val zone: ZoneId get() = if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()

    /** What a clock here says then. */
    val local: LocalDateTime get() = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)
    val day: LocalDate get() = local.toLocalDate()

    /** When it comes here: for a day, when that starts. */
    val instant: Long get() = if (allDay) day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() else millis

    companion object {
        fun of(day: LocalDate) = TaskDate(day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), true)
        fun of(time: LocalDateTime) = TaskDate(time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), false)
    }
}

/**
 * @param value a time for [Kind.At], else milliseconds from the date, less than 0 before it. From a day it counts
 * from its start here.
 * @param repeat how many more times, [interval] milliseconds apart
 */
data class TaskReminder(val kind: Kind, val value: Long, val repeat: Int = 0, val interval: Long = 0) {
    enum class Kind { At, FromStart, FromDue }
}

/** @param key the list of a server that this is; empty for one that is only here */
data class TaskList(val id: Long, val title: String, val color: Int, val account: String = "", val key: String = "", val readOnly: Boolean = false) {
    val synced get() = key.isNotEmpty()

    fun toValues(): ContentValues = contentValuesOf("title" to title, "color" to color, "account" to account, "key" to key, "read_only" to if (readOnly) 1 else 0)

    companion object {
        val COLUMNS = listOf("title", "color", "account", "key", "read_only")

        fun of(cursor: Cursor) = with(cursor) { TaskList(long("_id"), string("title"), long("color").toInt(), string("account"), string("key"), long("read_only") != 0L) }
    }
}

/**
 * @param priority 0 for none, then 1 (low) to 3 (high)
 * @param completed when, or 0
 * @param recurrence an RRULE, or empty
 * @param parent the task that this is a subtask of, or 0
 * @param snoozed when to remind again, or 0
 */
data class Task(
    val id: Long = 0,
    val list: Long = 0,
    val created: Long = 0,
    val modified: Long = 0,
    val title: String = "",
    val notes: String = "",
    val priority: Int = 0,
    val due: TaskDate? = null,
    val start: TaskDate? = null,
    val completed: Long = 0,
    val recurrence: String = "",
    val parent: Long = 0,
    val tags: List<String> = emptyList(),
    val reminders: List<TaskReminder> = emptyList(),
    val snoozed: Long = 0,
) {
    val done get() = completed > 0
    val repeats get() = recurrence.isNotEmpty()

    /** Whether its day is over, or its time. */
    fun isOverdue(now: Long) = due != null && !done && if (due.allDay) due.day < LocalDate.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault()) else due.millis < now

    /** Every column, also the id. */
    fun toValues(): ContentValues = contentValuesOf(
        "_id" to id, "list_id" to list, "created" to created, "modified" to modified, "title" to title, "notes" to notes, "priority" to priority,
        "due" to (due?.millis ?: 0L), "due_all_day" to if (due?.allDay == true) 1 else 0,
        "start" to (start?.millis ?: 0L), "start_all_day" to if (start?.allDay == true) 1 else 0,
        "completed" to completed, "recurrence" to recurrence, "parent_id" to parent,
        "tags" to JSONArray(tags).toString(), "reminders" to write(reminders), "snoozed" to snoozed,
    )

    companion object {
        /** The columns that Escale writes too. */
        val COLUMNS = listOf(
            "list_id", "title", "notes", "priority", "due", "due_all_day", "start", "start_all_day", "completed", "recurrence", "parent_id", "tags", "reminders",
        )

        fun of(cursor: Cursor) = with(cursor) { read(::long, ::string) }
        fun of(values: ContentValues) = read({ values.getAsLong(it) ?: 0 }, { values.getAsString(it).orEmpty() })

        private fun read(long: (String) -> Long, string: (String) -> String) = Task(
            id = long("_id"), list = long("list_id"), created = long("created"), modified = long("modified"), title = string("title"), notes = string("notes"),
            priority = long("priority").toInt(), due = date(long("due"), long("due_all_day")), start = date(long("start"), long("start_all_day")),
            completed = long("completed"), recurrence = string("recurrence"), parent = long("parent_id"),
            tags = array(string("tags")).let { tags -> List(tags.length()) { tags.optString(it) } },
            reminders = array(string("reminders")).let { list -> List(list.length()) { reminder(list.optJSONObject(it)) } }.filterNotNull(),
            snoozed = long("snoozed"),
        )

        private fun date(millis: Long, allDay: Long) = if (millis == 0L) null else TaskDate(millis, allDay != 0L)

        private fun array(text: String) = try { JSONArray(text) } catch (_: JSONException) { JSONArray() }

        private fun reminder(json: JSONObject?): TaskReminder? {
            val kind = TaskReminder.Kind.entries.find { it.name == json?.optString("kind") } ?: return null
            return TaskReminder(kind, json!!.optLong("value"), json.optInt("repeat"), json.optLong("interval"))
        }

        private fun write(reminders: List<TaskReminder>) = JSONArray(reminders.map {
            JSONObject().put("kind", it.kind.name).put("value", it.value).put("repeat", it.repeat).put("interval", it.interval)
        }).toString()
    }
}

internal fun Cursor.long(column: String) = getLong(getColumnIndexOrThrow(column))
internal fun Cursor.string(column: String): String = getString(getColumnIndexOrThrow(column)).orEmpty()
