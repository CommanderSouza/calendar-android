// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.content.Context
import android.database.Cursor
import android.net.Uri
import androidx.loader.content.CursorLoader
import com.android.calendar.Utils
import com.android.calendar.calendarcommon2.Time

/** Loads the events of a [uri] that ends with the times from and to, and adds the tasks. See [Tasks.add] for [columns], the ones of [order]. */
class EventsLoader(context: Context, uri: Uri, projection: Array<String>, selection: String, order: String, private val columns: Array<String>) :
    CursorLoader(context, uri, projection, selection, null, order) {

    override fun loadInBackground(): Cursor? {
        val (from, to) = uri.pathSegments.takeLast(2).map { millis ->
            val time = Time(Utils.getTimeZone(context, null)).apply { set(millis.toLong()) }
            Time.getJulianDay(time.toMillis(), time.gmtOffset)
        }
        return Tasks.add(context, super.loadInBackground(), projection!!, from, to, columns)
    }
}
