// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.database.AbstractCursor
import android.database.ContentObserver
import android.database.Cursor

/**
 * The rows of [events] with those of [tasks] sorted in, both with the same columns. It is as [events] in everything
 * else: it tells its changes, and closes it.
 */
internal class MergedCursor(private val events: Cursor, private val tasks: Cursor, order: Array<String>) : AbstractCursor() {
    private val columns = order.map { getColumnIndexOrThrow(it.removePrefix("-")) to it.startsWith("-") }

    /** Positions in [events], and below zero in [tasks], from -1. */
    private val rows: IntArray

    init {
        val sorted = (0 until tasks.count).sortedWith { a, b -> compare(tasks, a, tasks, b) }.toMutableList()
        rows = IntArray(events.count + tasks.count)
        var next = 0
        for (event in 0 until events.count) {
            while (sorted.isNotEmpty() && compare(tasks, sorted.first(), events, event) < 0) rows[next++] = -1 - sorted.removeAt(0)
            rows[next++] = event
        }
        for (task in sorted) rows[next++] = -1 - task
    }

    private fun compare(a: Cursor, aRow: Int, b: Cursor, bRow: Int): Int {
        a.moveToPosition(aRow)
        val keys = columns.map { (column, _) -> a.key(column) }
        b.moveToPosition(bRow)
        for ((i, column) in columns.withIndex()) {
            val result = compareValues(keys[i], b.key(column.first))
            if (result != 0) return if (column.second) -result else result
        }
        return 0
    }

    @Suppress("UNCHECKED_CAST")
    private fun Cursor.key(column: Int) = (if (getType(column) == Cursor.FIELD_TYPE_INTEGER) getLong(column) else getString(column).orEmpty()) as Comparable<Any>

    private val row: Cursor get() = rows[position].let { if (it < 0) tasks.apply { moveToPosition(-1 - it) } else events.apply { moveToPosition(it) } }

    override fun getCount() = rows.size
    override fun getColumnNames(): Array<String> = events.columnNames
    override fun getColumnIndex(column: String) = events.getColumnIndex(column)
    override fun getString(column: Int): String? = row.getString(column)
    override fun getShort(column: Int) = row.getShort(column)
    override fun getInt(column: Int) = row.getInt(column)
    override fun getLong(column: Int) = row.getLong(column)
    override fun getFloat(column: Int) = row.getFloat(column)
    override fun getDouble(column: Int) = row.getDouble(column)
    override fun getType(column: Int) = row.getType(column)
    override fun isNull(column: Int) = row.isNull(column)

    override fun registerContentObserver(observer: ContentObserver) = events.registerContentObserver(observer)
    override fun unregisterContentObserver(observer: ContentObserver) = events.unregisterContentObserver(observer)

    override fun close() {
        super.close()
        events.close()
        tasks.close()
    }
}
