// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Process
import local.escale.integration.Escale

/**
 * The tasks for Escale, the launcher, and for nobody else: it syncs lists with a server, and shows tasks in its search
 * and calendar. Its side is features/dav/.../TasksApp.kt.
 *
 * `lists` and `tasks`, or one of them with its id at the end. Tasks take the parameters `list_id`, `parent_id`,
 * `due_from` and `due_until` (for a day, its start in UTC), `completed` (0 or 1) and `search`. Writing changes just what
 * is written: completing a task here moves nothing to its next date, and deleting one leaves its subtasks.
 */
class TasksProvider : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri): String? = null

    private fun <T> answer(work: TaskStore.(Context) -> T): T {
        val context = context!!
        if (Binder.getCallingUid() != Process.myUid() && !Escale.isCaller(context, callingPackage)) throw SecurityException("Only Escale may use the tasks")
        val identity = Binder.clearCallingIdentity()
        try {
            return TaskStore.of(context).work(context)
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    /** Whether [uri] is about tasks, not lists, and the id that it names. */
    private fun target(uri: Uri): Pair<Boolean, Long?> {
        val path = uri.pathSegments
        require(path.size in 1..2 && (path[0] == "tasks" || path[0] == "lists")) { "There is no $uri" }
        return (path[0] == "tasks") to path.getOrNull(1)?.toLong()
    }

    private fun one(uri: Uri): Pair<Boolean, Long> = target(uri).let { (tasks, id) -> tasks to requireNotNull(id) { "$uri has no id" } }

    private fun checked(values: ContentValues?, columns: List<String>) = requireNotNull(values).also { given ->
        given.keySet().find { it !in columns }?.let { throw IllegalArgumentException("$it can not be written") }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor = answer {
        require(selection == null) { "Use the parameters" }
        val (tasks, id) = target(uri)
        if (!tasks) return@answer queryLists(id)
        val where = mutableListOf<String>()
        val values = mutableListOf<String>()
        fun add(condition: String, vararg value: String) {
            where += condition
            values += value
        }
        fun number(parameter: String) = uri.getQueryParameter(parameter)?.toLong()?.toString()
        id?.let { add("_id=?", it.toString()) }
        number("list_id")?.let { add("list_id=?", it) }
        number("parent_id")?.let { add("parent_id=?", it) }
        number("due_from")?.let { add("due<>0 AND due>=?", it) }
        number("due_until")?.let { add("due<>0 AND due<?", it) }
        number("completed")?.let { add(if (it == "0") "completed=0" else "completed>0") }
        uri.getQueryParameter("search")?.takeIf { it.isNotBlank() }?.let { add(SEARCH, Tasks.like(it), Tasks.like(it)) }
        queryTasks(where.joinToString(" AND ").ifEmpty { null }, *values.toTypedArray())
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri = answer { context ->
        val (tasks, id) = target(uri)
        require(id == null) { "An id is given here" }
        val added = if (tasks) insertTask(checked(values, Task.COLUMNS)) else insertList(checked(values, TaskList.COLUMNS))
        Tasks.changed(context)
        ContentUris.withAppendedId(uri, added)
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = answer { context ->
        val (tasks, id) = one(uri)
        (if (tasks) updateTask(id, checked(values, Task.COLUMNS)) else updateList(id, checked(values, TaskList.COLUMNS))).also { if (it > 0) Tasks.changed(context) }
    }

    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = answer { context ->
        val (tasks, id) = one(uri)
        (if (tasks) deleteTask(id) else deleteList(id)).also { if (it > 0) Tasks.changed(context) }
    }

    companion object {
        /** Takes [Tasks.like] twice. */
        internal const val SEARCH = "(title LIKE ? ESCAPE '\\' OR notes LIKE ? ESCAPE '\\')"
    }
}
