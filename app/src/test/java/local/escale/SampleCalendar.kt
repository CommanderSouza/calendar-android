// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import org.robolectric.Robolectric
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.JulianFields
import java.util.TimeZone

/** Made-up calendars and events around today, in the place of Android's calendar store. */
class SampleCalendar : ContentProvider() {
    private data class Sample(val id: Long, val day: Long, val from: String?, val minutes: Int, val title: String, val where: String, val calendar: Int)

    private val samples = listOf(
        Sample(1, 0, "09:30", 45, "Team call", "Video", 0),
        Sample(2, 0, "14:00", 90, "Dentist", "Rua das Flores, 120", 1),
        Sample(3, 1, null, 0, "Ana's birthday", "", 1),
        Sample(4, 1, "10:00", 60, "Plan the sprint", "", 0),
        Sample(5, 2, "19:00", 120, "Dinner with Bruno", "Cantina Central", 1),
        Sample(6, 5, "08:00", 60, "Swimming", "", 1),
        Sample(7, 5, "15:00", 60, "Code review", "Video", 0),
        Sample(8, -2, "11:00", 60, "Library", "", 1),
        Sample(9, -6, null, 0, "Day off", "", 0),
        Sample(10, 8, "16:30", 60, "Guitar lesson", "", 1),
    )
    /** Six events on one day, with long names. */
    private val busy = List(6) { Sample(20L + it, 0, "%02d:00".format(9 + it / 2), 60, "Meeting about the plans for the second half of the year, part ${it + 1}", "Room ${it + 1}, second floor of the main building", it % 2) }
    private val shown get() = when (kind) { Kind.DENIED, Kind.NONE -> emptyList(); Kind.SOME -> samples; Kind.BUSY -> samples + busy }
    private val zone get() = ZoneId.of(TimeZone.getDefault().id)

    private val calendars = listOf("Work" to 0xFF3F7DD8.toInt(), "Home" to 0xFF4C9A5B.toInt()).mapIndexed { i, (name, color) ->
        mapOf<String, Any?>(
            Calendars._ID to i + 1L, Calendars.CALENDAR_DISPLAY_NAME to name, Calendars.NAME to name, Calendars.CALENDAR_COLOR to color,
            Calendars.OWNER_ACCOUNT to "ricardo@example.com", Calendars.ACCOUNT_NAME to "ricardo@example.com", Calendars.ACCOUNT_TYPE to "sample",
            Calendars.CALENDAR_ACCESS_LEVEL to Calendars.CAL_ACCESS_OWNER, Calendars.VISIBLE to 1, Calendars.SYNC_EVENTS to 1,
            Calendars.CAN_ORGANIZER_RESPOND to 1, Calendars.MAX_REMINDERS to 5, Calendars.ALLOWED_REMINDERS to "0,1",
            Calendars.ALLOWED_ATTENDEE_TYPES to "0,1,2", Calendars.ALLOWED_AVAILABILITY to "0,1", Calendars.IS_PRIMARY to 1,
        )
    }

    private fun row(s: Sample): Map<String, Any?> {
        val day = LocalDate.now(zone).plusDays(s.day)
        val start = if (s.from == null) day.atStartOfDay(ZoneId.of("UTC")) else day.atTime(LocalTime.parse(s.from)).atZone(zone)
        val begin = start.toInstant().toEpochMilli()
        val end = begin + if (s.from == null) 86_400_000L else s.minutes * 60_000L
        val minute = s.from?.let { LocalTime.parse(it).toSecondOfDay() / 60 } ?: 0
        val julian = day.getLong(JulianFields.JULIAN_DAY)
        return calendars[s.calendar] + mapOf(
            Events._ID to s.id, Instances.EVENT_ID to s.id, Events.TITLE to s.title, Events.EVENT_LOCATION to s.where,
            Events.DESCRIPTION to "Bring the papers from last time.", Events.CALENDAR_ID to s.calendar + 1L,
            Events.DISPLAY_COLOR to calendars[s.calendar][Calendars.CALENDAR_COLOR], Events.ALL_DAY to if (s.from == null) 1 else 0,
            Events.DTSTART to begin, Events.DTEND to end, Instances.BEGIN to begin, Instances.END to end,
            Instances.START_DAY to julian, Instances.END_DAY to julian, Instances.START_MINUTE to minute, Instances.END_MINUTE to minute + s.minutes,
            Events.EVENT_TIMEZONE to if (s.from == null) "UTC" else zone.id, Events.HAS_ALARM to 1, Events.STATUS to Events.STATUS_CONFIRMED,
            Events.HAS_ATTENDEE_DATA to 1, Events.ORGANIZER to "ricardo@example.com", Events.GUESTS_CAN_MODIFY to 1,
            Events.SELF_ATTENDEE_STATUS to Attendees.ATTENDEE_STATUS_ACCEPTED, Events.AVAILABILITY to 0, Events.ACCESS_LEVEL to 0,
            "dispAllday" to if (s.from == null) 1 else 0,
        )
    }

    private val guests = listOf("Ana Lima" to 1, "Bruno Costa" to 4).mapIndexed { i, (name, status) ->
        mapOf<String, Any?>(
            Attendees._ID to i + 1L, Attendees.EVENT_ID to 2L, Attendees.ATTENDEE_NAME to name, Attendees.ATTENDEE_EMAIL to name.substringBefore(' ').lowercase() + "@example.com",
            Attendees.ATTENDEE_RELATIONSHIP to 1, Attendees.ATTENDEE_STATUS to status,
        )
    }

    /** Whether an event is in the range that the address of the query names, in Julian days or in time. */
    private fun Map<String, Any?>.isIn(path: List<String>): Boolean {
        fun number(column: String) = (getValue(column) as Number).toLong()
        val (from, to) = path.drop(2).take(2).map { it.toLong() }
        return if (path[1].endsWith("byday")) number(Instances.START_DAY) <= to && number(Instances.END_DAY) >= from
        else number(Instances.BEGIN) <= to && number(Instances.END) >= from
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? {
        if (kind == Kind.DENIED) return null
        val path = uri.pathSegments
        val rows: List<Map<String, Any?>> = when (path.first()) {
            "calendars" -> calendars
            "events" -> shown.filter { path.size == 1 || it.id == ContentUris.parseId(uri) }.map(::row)
            "instances" -> shown.map(::row).filter { it.isIn(path) }.filter { "dispAllday=0" !in selection.orEmpty() || it["dispAllday"] == 0 }
                .filter { "dispAllday=1" !in selection.orEmpty() || it["dispAllday"] == 1 }.sortedBy { it[Instances.BEGIN] as Long }
            "attendees" -> guests
            "reminders" -> listOf(mapOf(Reminders._ID to 1L, Reminders.EVENT_ID to 2L, Reminders.MINUTES to 30, Reminders.METHOD to Reminders.METHOD_ALERT))
            "calendar_alerts" -> samples.take(4).map { row(it) + mapOf("state" to 1, "alarmTime" to 0L, "rrule" to if (it.id == 1L) "FREQ=DAILY" else null) }
            else -> emptyList()
        }
        val columns = projection ?: rows.flatMap { it.keys }.distinct().toTypedArray()
        return MatrixCursor(columns).apply { rows.forEach { r -> addRow(columns.map { r[it.substringAfterLast(" AS ")] }) } }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0

    enum class Kind { DENIED, NONE, SOME, BUSY }

    companion object {
        var kind = Kind.SOME

        fun use() {
            kind = Kind.SOME
            Robolectric.buildContentProvider(SampleCalendar::class.java)
                .create(ProviderInfo().apply { authority = CalendarContract.AUTHORITY; name = "Sample"; exported = true })
        }
    }
}
