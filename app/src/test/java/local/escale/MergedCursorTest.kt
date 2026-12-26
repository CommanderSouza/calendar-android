// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale

import android.database.Cursor
import android.database.MatrixCursor
import local.escale.tasks.MergedCursor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tasks sorted in among events. */
@RunWith(RobolectricTestRunner::class)
class MergedCursorTest {
    private fun cursor(vararg rows: Triple<Int, Long, String>) = MatrixCursor(arrayOf("day", "begin", "title")).apply { rows.forEach { addRow(arrayOf(it.first, it.second, it.third)) } }
    private fun Cursor.titles() = buildList { moveToPosition(-1); while (moveToNext()) add(getString(2)) }

    @Test
    fun sorts() {
        val events = cursor(Triple(1, 10L, "a"), Triple(1, 30L, "b"), Triple(3, 5L, "c"))
        val tasks = cursor(Triple(3, 4L, "z"), Triple(1, 30L, "aa"), Triple(1, 5L, "y"), Triple(4, 0L, "x"))
        val both = MergedCursor(events, tasks, arrayOf("day", "begin", "title"))
        assertEquals(7, both.count)
        assertEquals(listOf("y", "a", "aa", "b", "z", "c", "x"), both.titles())
        // Back and forth, as a list view does.
        both.moveToPosition(4)
        assertEquals("z", both.getString(2))
        both.moveToPosition(1)
        assertEquals(10L, both.getLong(1))
        both.close()
        assertTrue(events.isClosed && tasks.isClosed)
    }

    @Test
    fun descending() {
        val both = MergedCursor(cursor(Triple(3, 0L, "a"), Triple(1, 0L, "b")), cursor(Triple(2, 0L, "z"), Triple(1, 0L, "y")), arrayOf("-day", "title"))
        assertEquals(listOf("a", "z", "b", "y"), both.titles())
    }

    @Test
    fun noEvents() = assertEquals(listOf("z"), MergedCursor(cursor(), cursor(Triple(2, 0L, "z")), arrayOf("day")).titles())
}
