// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.content.contentValuesOf
import androidx.core.database.sqlite.transaction
import ws.xsoh.etar.R

/**
 * The tasks and their lists. Not for the main thread. Whoever writes calls [Tasks.changed] afterwards.
 *
 * An id is never given again, as Escale tells by it which task was deleted.
 */
class TaskStore private constructor(private val context: Context) : SQLiteOpenHelper(context, "tasks.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE lists (_id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL DEFAULT '', color INTEGER NOT NULL DEFAULT 0, " +
                "account TEXT NOT NULL DEFAULT '', key TEXT NOT NULL DEFAULT '', read_only INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL(
            "CREATE TABLE tasks (_id INTEGER PRIMARY KEY AUTOINCREMENT, list_id INTEGER NOT NULL REFERENCES lists (_id) ON DELETE CASCADE, " +
                "created INTEGER NOT NULL, modified INTEGER NOT NULL, title TEXT NOT NULL DEFAULT '', notes TEXT NOT NULL DEFAULT '', priority INTEGER NOT NULL DEFAULT 0, " +
                "due INTEGER NOT NULL DEFAULT 0, due_all_day INTEGER NOT NULL DEFAULT 0, start INTEGER NOT NULL DEFAULT 0, start_all_day INTEGER NOT NULL DEFAULT 0, " +
                "completed INTEGER NOT NULL DEFAULT 0, recurrence TEXT NOT NULL DEFAULT '', parent_id INTEGER NOT NULL DEFAULT 0, " +
                "tags TEXT NOT NULL DEFAULT '[]', reminders TEXT NOT NULL DEFAULT '[]', snoozed INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX tasks_list ON tasks (list_id)")
        db.execSQL("CREATE INDEX tasks_parent ON tasks (parent_id)")
        db.execSQL("CREATE INDEX tasks_due ON tasks (due)")
        db.insertOrThrow("lists", null, firstList())
    }

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

    private fun firstList() = TaskList(0, context.getString(R.string.task_list_first), context.getColor(R.color.escale_primary)).toValues()

    /** Runs [work] as one change. */
    fun <T> all(work: TaskStore.() -> T): T = writableDatabase.transaction { work() }

    // ---- Lists ----

    /** Those that are only here first. */
    fun lists(): List<TaskList> = queryLists().use { it.all(TaskList::of) }

    fun list(id: Long): TaskList? = queryLists(id).use { it.all(TaskList::of) }.firstOrNull()

    fun queryLists(id: Long? = null): Cursor =
        readableDatabase.query("lists", null, if (id == null) null else "_id=?", if (id == null) null else arrayOf(id.toString()), null, null, "key<>'', account, title COLLATE NOCASE")

    /** The first list that takes new tasks: [last] when it does. One is made when there is none. */
    fun listForNew(last: Long): TaskList {
        val lists = lists().filter { !it.readOnly }
        return lists.find { it.id == last } ?: lists.firstOrNull() ?: list(insertList(firstList()))!!
    }

    fun insertList(values: ContentValues): Long = writableDatabase.insertOrThrow("lists", null, values)

    fun updateList(id: Long, values: ContentValues): Int = writableDatabase.update("lists", values, "_id=?", arrayOf(id.toString()))

    /** Also deletes the tasks in it. */
    fun deleteList(id: Long): Int = writableDatabase.delete("lists", "_id=?", arrayOf(id.toString()))

    // ---- Tasks ----

    fun tasks(where: String? = null, vararg args: String): List<Task> = queryTasks(where, *args).use { it.all(Task::of) }

    fun task(id: Long): Task? = tasks("_id=?", id.toString()).firstOrNull()

    fun queryTasks(where: String? = null, vararg args: String): Cursor = readableDatabase.query("tasks", null, where, args, null, null, "created, _id")

    /** The subtasks of a task and theirs, all the way down. */
    fun below(id: Long): List<Task> {
        val found = linkedMapOf<Long, Task>()
        var level = listOf(id)
        while (level.isNotEmpty()) {
            val children = level.flatMap { tasks("parent_id=?", it.toString()) }.filter { it.id != id && it.id !in found }
            children.associateByTo(found) { it.id }
            level = children.map { it.id }
        }
        return found.values.toList()
    }

    /** Adds a task as [values] says, now. */
    fun insertTask(values: ContentValues): Long {
        val now = System.currentTimeMillis()
        return writableDatabase.insertOrThrow("tasks", null, ContentValues(values).apply { remove("_id"); put("created", now); put("modified", now) })
    }

    fun updateTask(id: Long, values: ContentValues): Int =
        writableDatabase.update("tasks", ContentValues(values).apply { put("modified", System.currentTimeMillis()) }, "_id=?", arrayOf(id.toString()))

    /** Adds a task without an id or changes the one with its id, and answers the id. */
    fun save(task: Task): Long {
        if (task.id == 0L) return insertTask(task.toValues())
        updateTask(task.id, task.toValues().apply { remove("_id"); remove("created") })
        return task.id
    }

    /** Reminds of a task again at a [time]. Nothing that Escale would sync. */
    fun snooze(id: Long, time: Long) {
        writableDatabase.update("tasks", contentValuesOf("snoozed" to time), "_id=?", arrayOf(id.toString()))
    }

    /** Deletes only this task. Its subtasks become tasks of their own. */
    fun deleteTask(id: Long): Int = all {
        writableDatabase.update("tasks", contentValuesOf("parent_id" to 0L), "parent_id=?", arrayOf(id.toString()))
        writableDatabase.delete("tasks", "_id=?", arrayOf(id.toString()))
    }

    /** Puts tasks back as they were, also those that were deleted. */
    fun restore(tasks: List<Task>) = all {
        for (task in tasks) writableDatabase.insertWithOnConflict("tasks", null, task.toValues().apply { put("modified", System.currentTimeMillis()) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun <T> Cursor.all(row: (Cursor) -> T): List<T> = buildList(count) { while (moveToNext()) add(row(this@all)) }

    companion object {
        @Volatile
        private var store: TaskStore? = null

        fun of(context: Context): TaskStore = store ?: synchronized(this) { store ?: TaskStore(context.applicationContext).also { store = it } }

        /** For tests, where each has a new app. */
        internal fun forget() = synchronized(this) { store?.close(); store = null }
    }
}
