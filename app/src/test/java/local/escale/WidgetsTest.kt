// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale

import android.Manifest
import android.app.Activity
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.AsyncQueryHandler
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ListAdapter
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.test.core.app.ApplicationProvider
import com.android.calendar.widget.CalendarAppWidgetProvider
import com.android.calendar.widget.CalendarAppWidgetService
import com.android.calendar.widget.MonthAppWidgetProvider
import com.android.calendar.widget.MonthAppWidgetService
import com.android.calendar.widget.WeekAppWidgetProvider
import com.android.calendar.widget.WeekAppWidgetService
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import ws.xsoh.etar.R
import java.time.Duration

/** Keeps what a widget's provider sends to the launcher. */
@Implements(AppWidgetManager::class)
class SentWidgets {
    @Implementation
    fun updateAppWidget(id: Int, views: RemoteViews) { sent = views }

    @Implementation
    fun getAppWidgetOptions(id: Int) = Bundle()

    @Implementation
    fun notifyAppWidgetViewDataChanged(id: Int, view: Int) = Unit

    companion object { var sent: RemoteViews? = null }
}

/** The widgets as a launcher shows them, filled with what their services send. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi", shadows = [PlainQueries::class, SentWidgets::class])
class WidgetsTest(private val dark: Boolean, private val corner: Int) {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        if (dark) RuntimeEnvironment.setQualifiers("+night")
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_APP_WIDGETS, true)
        SampleLook.use(context, corner)
        SampleCalendar.use()
        SampleTasks.use()
    }

    private fun settle() = repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(20) }

    private fun shoot(file: String, provider: Class<out AppWidgetProvider>, service: RemoteViewsService, list: Int, height: Int, grid: Int) {
        // Robolectric does not renew the theme of the app itself with the new palette
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        provider.getDeclaredConstructor().newInstance().onUpdate(activity, AppWidgetManager.getInstance(context), intArrayOf(1))
        val density = context.resources.displayMetrics.density
        val factory = service.onGetViewFactory(Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 1).putExtra("com.android.calendar.GRID_HEIGHT_PX", (grid * density).toInt()))
        factory.onCreate()
        settle()
        val home = FrameLayout(activity).apply { setBackgroundColor(Color.rgb(90, 110, 120)) }
        val widget = SentWidgets.sent!!.apply(activity, home)
        @Suppress("UNCHECKED_CAST")
        (widget.findViewById<View>(list) as AbsListView as android.widget.AdapterView<ListAdapter>).adapter = object : BaseAdapter() {
            override fun getCount() = factory.count
            override fun getItem(position: Int) = position
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, old: View?, parent: ViewGroup): View = factory.getViewAt(position).apply(activity, parent)
        }
        home.addView(widget, FrameLayout.LayoutParams((360 * density).toInt(), (height * density).toInt(), Gravity.CENTER))
        activity.setContentView(home, ViewGroup.LayoutParams((392 * density).toInt(), ((height + 32) * density).toInt()))
        settle()
        home.captureRoboImage("src/test/screenshots/${file}_${if (dark) "dark" else "light"}_r$corner.png")
    }

    private fun <T : RemoteViewsService> service(type: Class<T>): T = Robolectric.buildService(type).create().get()

    @Test
    fun agenda() = shoot("widget_agenda", CalendarAppWidgetProvider::class.java, service(CalendarAppWidgetService::class.java), R.id.events_list, 360, 0)

    @Test
    fun month() = shoot("widget_month", MonthAppWidgetProvider::class.java, service(MonthAppWidgetService::class.java), R.id.grid_view, 420, 420 - 48 - 20 - 26)

    @Test
    fun week() = shoot("widget_week", WeekAppWidgetProvider::class.java, service(WeekAppWidgetService::class.java), R.id.grid_view, 200, 200 - 48 - 20 - 26)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0} corner={1}")
        fun cases() = listOf(arrayOf<Any>(false, 0), arrayOf<Any>(true, 24))
    }
}
