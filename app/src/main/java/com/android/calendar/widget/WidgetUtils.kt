/*
 * Copyright (C) 2026 The Etar Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.calendar.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import ws.xsoh.etar.R
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances
import androidx.core.content.edit
import com.android.calendar.AllInOneActivity
import com.android.calendar.CalendarUtils
import com.android.calendar.Utils
import com.android.calendar.calendarcommon2.Time
import com.android.calendar.event.EditEventActivity
import local.escale.tasks.Tasks

object WidgetUtils {

    // A widget is drawn by the launcher, which knows nothing of Escale's look, so every colour
    // and shape of it is made here and sent as a plain value.

    /** The widget is a small screen of Escale: its grey, with the title and the settings icon on it. */
    @JvmStatic
    fun styleFrame(context: Context, views: RemoteViews, backgroundId: Int, settingsId: Int, titleId: Int) {
        views.setInt(backgroundId, "setBackgroundColor", context.getColor(R.color.escale_surface_container))
        round(context, views, backgroundId, R.dimen.escale_corner_large)
        views.setTextColor(titleId, context.getColor(R.color.escale_on_surface))
        views.setInt(settingsId, "setColorFilter", context.getColor(R.color.escale_on_surface_variant))
    }

    /** A card in the widget. */
    @JvmStatic
    @JvmOverloads
    fun styleCard(context: Context, views: RemoteViews, viewId: Int, corner: Int = R.dimen.escale_corner_small, color: Int = R.color.escale_surface_bright) {
        views.setInt(viewId, "setBackgroundColor", context.getColor(color))
        round(context, views, viewId, corner)
    }

    /** Today's number in a filled block. */
    @JvmStatic
    fun styleDay(context: Context, views: RemoteViews, viewId: Int, today: Boolean, textColor: Int) {
        views.setTextColor(viewId, if (today) context.getColor(R.color.escale_on_primary) else textColor)
        views.setInt(viewId, "setBackgroundColor", if (today) context.getColor(R.color.escale_primary) else Color.TRANSPARENT)
        round(context, views, viewId, R.dimen.escale_corner_extra_small)
    }

    /** Rounds what [viewId] draws. Android 11 cannot: there it stays square. */
    @JvmStatic
    fun round(context: Context, views: RemoteViews, viewId: Int, corner: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        views.setViewOutlinePreferredRadius(viewId, context.resources.getDimension(corner), TypedValue.COMPLEX_UNIT_PX)
        views.setBoolean(viewId, "setClipToOutline", true)
    }

    /** The add button: a rounded square in Escale's roundness, drawn as a bitmap. */
    @JvmStatic
    fun styleAddButton(context: Context, views: RemoteViews, viewId: Int) {
        val density = context.resources.displayMetrics.density
        val size = (40 * density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = context.getColor(R.color.escale_primary_container)
        val corner = minOf(context.resources.getDimension(R.dimen.escale_corner_large), size / 2f)
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), corner, corner, paint)
        val icon = ContextCompat.getDrawable(context, R.drawable.sym_add)!!.mutate()
        icon.colorFilter = PorterDuffColorFilter(context.getColor(R.color.escale_on_primary_container), PorterDuff.Mode.SRC_IN)
        val inset = (8 * density).toInt()
        icon.setBounds(inset, inset, size - inset, size - inset)
        icon.draw(canvas)
        views.setImageViewBitmap(viewId, bitmap)
    }

    private const val PREF_KEY_PREFIX = "widget_calendars_"

    fun getWidgetCalendarIds(context: Context, appWidgetId: Int): Set<String>? {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return null
        }
        val prefs = CalendarUtils.getSharedPreferences(context, Utils.SHARED_PREFS_NAME)
        return prefs.getStringSet(PREF_KEY_PREFIX + appWidgetId, null)
    }

    fun saveWidgetCalendarIds(context: Context, appWidgetId: Int, calendarIds: Set<String>) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return
        }
        val prefs = CalendarUtils.getSharedPreferences(context, Utils.SHARED_PREFS_NAME)
        prefs.edit { putStringSet(PREF_KEY_PREFIX + appWidgetId, calendarIds) }
    }

    fun deleteWidgetCalendarIds(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return
        }
        val prefs = CalendarUtils.getSharedPreferences(context, Utils.SHARED_PREFS_NAME)
        prefs.edit { remove(PREF_KEY_PREFIX + appWidgetId) }
    }

    @JvmStatic
    fun getWidgetSelection(context: Context, appWidgetId: Int): String {
        val baseSelection = if (Utils.getHideDeclinedEvents(context)) {
            Calendars.VISIBLE + "=1 AND " + Instances.SELF_ATTENDEE_STATUS + "!=" + Attendees.ATTENDEE_STATUS_DECLINED
        } else {
            Calendars.VISIBLE + "=1"
        }

        val calendarIds = getWidgetCalendarIds(context, appWidgetId)
        return if (!calendarIds.isNullOrEmpty()) {
            val ids = calendarIds.joinToString(",")
            "$baseSelection AND ${Instances.CALENDAR_ID} IN ($ids)"
        } else {
            baseSelection
        }
    }

    /** The tasks among the [events] of a widget from [begin] to [end], see [Tasks.add]. A widget for some calendars only shows none. */
    @JvmStatic
    fun addTasks(context: Context, appWidgetId: Int, events: Cursor?, projection: Array<String>, begin: Long, end: Long, vararg order: String): Cursor? {
        if (!getWidgetCalendarIds(context, appWidgetId).isNullOrEmpty()) return events
        fun day(millis: Long) = Time.getJulianDay(millis, Time(Utils.getTimeZone(context, null)).apply { set(millis) }.gmtOffset)
        return Tasks.add(context, events, projection, day(begin), day(end), arrayOf(*order))
    }

    @JvmStatic
    fun getConfigurePendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val configIntent = Intent(context, CalendarWidgetConfigureActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
        }
        return PendingIntent.getActivity(
            context, appWidgetId, configIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    @JvmStatic
    fun getAddEventPendingIntent(context: Context): PendingIntent {
        val addIntent = Intent(Intent.ACTION_VIEW).apply {
            setClass(context, EditEventActivity::class.java)
            putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
            putExtra(CalendarContract.Events.CALENDAR_ID, -1L)
        }
        return PendingIntent.getActivity(
            context, 0, addIntent, PendingIntent.FLAG_IMMUTABLE
        )
    }

    @JvmStatic
    fun getLaunchCalendarPendingIntent(context: Context, appWidgetId: Int, timeMillis: Long): PendingIntent {
        val launchIntent = Intent(Intent.ACTION_VIEW).apply {
            setClass(context, AllInOneActivity::class.java)
            data = Uri.parse("content://com.android.calendar/time/$timeMillis")
        }
        return PendingIntent.getActivity(
            context, appWidgetId, launchIntent, PendingIntent.FLAG_IMMUTABLE
        )
    }
}
