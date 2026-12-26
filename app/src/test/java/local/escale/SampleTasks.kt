// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale

import android.app.Application
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.core.os.bundleOf
import androidx.test.core.app.ApplicationProvider
import com.android.calendar.settings.GeneralPreferences
import local.escale.tasks.Tasks
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Made-up tasks around today, in the place of Tasks.org. */
class SampleTasks : ContentProvider() {
    private val lists = listOf("Home" to 0xFFB3541E.toInt(), "Office" to 0xFF6A4FBF.toInt())

    private fun row(id: Long, title: String, list: Long, day: Long, time: String? = null, notes: String = "", rule: String = "", completed: Boolean = false): Map<String, Any> {
        val due = LocalDate.now().plusDays(day).atTime(time?.let(LocalTime::parse) ?: LocalTime.MIN).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return mapOf(
            "_id" to id, "title" to title, "notes" to notes, "list_id" to list, "due_date" to due, "due_all_day" to if (time == null) 1 else 0,
            "completed_at" to if (completed) due else 0L, "recurrence" to rule, "is_read_only" to 0,
        )
    }

    private val tasks = listOf(
        row(1, "Buy milk", 1, 0, notes = "Two litres, and bread for tomorrow."),
        row(2, "Send the report", 2, 0, "11:30"),
        row(3, "Water the plants", 1, 1, "18:00", rule = "FREQ=DAILY"),
        row(4, "Pay the rent", 1, 0, completed = true),
        row(5, "Call the plumber", 1, 5),
    )

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor {
        fun number(name: String) = uri.getQueryParameter(name)?.toLong()
        val rows = when (uri.lastPathSegment) {
            "tasks" -> tasks.filter {
                it["due_date"] as Long > (number("due_after") ?: 0) && (it["due_date"] as Long) < (number("due_before") ?: Long.MAX_VALUE) &&
                    (number("_id") ?: it["_id"]) == it["_id"] && uri.getQueryParameter("search").orEmpty().lowercase() in (it["title"] as String).lowercase()
            }
            "lists" -> lists.mapIndexed { i, (title, color) -> mapOf("_id" to i + 1L, "title" to title, "color" to color) }
            else -> emptyList()
        }
        val columns = rows.firstOrNull()?.keys?.toTypedArray() ?: arrayOf("_id")
        return MatrixCursor(columns).apply {
            rows.forEach { addRow(it.values) }
            extras = bundleOf(ContentResolver.EXTRA_TOTAL_COUNT to rows.size)
        }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        fun use() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val info = ProviderInfo().apply { authority = "org.tasks.api"; name = "SampleTasks"; packageName = "org.tasks"; exported = true }
            Robolectric.buildContentProvider(SampleTasks::class.java).create(info)
            shadowOf(app.packageManager).addOrUpdateProvider(info)
            shadowOf(app).grantPermissions(*Tasks.PERMISSIONS)
            GeneralPreferences.getSharedPreferences(app)!!.edit().putBoolean(Tasks.KEY_SHOW, true).commit()
        }
    }
}
