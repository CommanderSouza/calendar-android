// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.SearchManager
import android.content.AsyncQueryHandler
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import android.view.View
import android.view.ViewGroup
import android.widget.AbsSpinner
import android.widget.SpinnerAdapter
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.android.calendar.AllInOneActivity
import com.android.calendar.AsyncQueryServiceHelper
import com.android.calendar.CalendarController
import com.android.calendar.CalendarController.ViewType
import com.android.calendar.EventInfoActivity
import com.android.calendar.SearchActivity
import com.android.calendar.calendarcommon2.Time
import com.android.calendar.event.CreateEventDialogFragment
import com.android.calendar.event.EditEventActivity
import com.android.calendar.settings.EXTRA_SHOW_FRAGMENT
import com.android.calendar.settings.GeneralPreferences
import com.android.calendar.settings.SettingsActivity
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import local.escale.tasks.TaskDialog
import local.escale.tasks.TaskEditActivity
import local.escale.tasks.TasksActivity
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAdapterView
import ws.xsoh.etar.R
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

/** The spinner as Android has it: Robolectric's own tells its listener too early for the event form. */
@Implements(AbsSpinner::class)
class PlainSpinner : ShadowAdapterView<SpinnerAdapter>()

/** Android's own again: Robolectric's leaves out the worker's handler, which adds the tasks to the agenda and the search. */
@Implements(AsyncQueryHandler::class)
class PlainQueries

/**
 * The views, an event, its dialogs and the settings with made-up events, drawn on the JVM in light and dark and with Escale's square and
 * round corners. `gradle :app:recordRoborazziDebug` redraws src/test/screenshots.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi", shadows = [PlainSpinner::class, PlainQueries::class])
@OptIn(ExperimentalRoborazziApi::class)
class ScreensTest(private val dark: Boolean, private val corner: Int) {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val name = (if (dark) "dark" else "light") + "_r$corner"

    @Before
    fun setUp() {
        if (dark) RuntimeEnvironment.setQualifiers("+night")
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        SampleLook.use(context, corner)
        SampleCalendar.use()
        SampleTasks.use()
    }

    /** Robolectric only notes started services; the calendar's queries run in one. */
    private fun runQueries() {
        val app = shadowOf(context as Application)
        while (true) {
            val intent = app.nextStartedService ?: return
            if (intent.component?.className != AsyncQueryServiceHelper::class.java.name) continue
            val service = Robolectric.buildService(AsyncQueryServiceHelper::class.java).create().get()
            AsyncQueryServiceHelper::class.java.getDeclaredMethod("onHandleIntent", Intent::class.java).apply { isAccessible = true }.invoke(service, intent)
        }
    }

    private fun settle() = repeat(30) { runQueries(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(30) }

    private fun shoot(file: String, activity: Activity, dialog: Boolean = false) {
        settle()
        fun still(v: View) {
            v.clearAnimation()
            if (v is ViewGroup) { v.layoutAnimation = null; for (i in 0 until v.childCount) still(v.getChildAt(i)) }
        }
        activity.window.decorView.requestLayout()
        settle()
        still(activity.window.decorView)
        val path = "src/test/screenshots/${file}_$name.png"
        if (dialog) captureScreenRoboImage(path) else activity.window.decorView.captureRoboImage(path)
    }

    /** The main screen in one of its views. */
    private fun main(view: Int): Activity {
        GeneralPreferences.getSharedPreferences(context)!!.edit().putString(GeneralPreferences.KEY_DEFAULT_START, "-2").putInt(GeneralPreferences.KEY_START_VIEW, view).commit()
        return Robolectric.buildActivity(AllInOneActivity::class.java).setup().get()
    }

    @Test
    fun week() = shoot("week", main(ViewType.WEEK))

    @Test
    fun month() = shoot("month", main(ViewType.MONTH))

    @Test
    fun agenda() = shoot("agenda", main(ViewType.AGENDA))

    private val dentist = ContentUris.withAppendedId(Events.CONTENT_URI, 2)
    private fun Intent.at(hour: Int) = LocalDate.now().atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().let {
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it + 90 * 60_000L)
    }

    private fun event() = Robolectric.buildActivity(EventInfoActivity::class.java, Intent(Intent.ACTION_VIEW, dentist, context, EventInfoActivity::class.java).at(14)).setup().get()

    @Test
    fun event_view() = shoot("event", event())

    @Test
    fun task() {
        val activity = main(ViewType.AGENDA)
        settle()
        TaskDialog.show(activity, Long.MIN_VALUE + 1)
        settle()
        shoot("task", activity, dialog = true)
    }

    @Test
    fun tasks() = shoot("tasks", Robolectric.buildActivity(TasksActivity::class.java).setup().get())

    @Test
    fun task_edit() = shoot("task_edit", Robolectric.buildActivity(TaskEditActivity::class.java, TaskEditActivity.edit(context, 1)).setup().get())

    @Test
    fun task_new() = shoot("task_new", Robolectric.buildActivity(TaskEditActivity::class.java, TaskEditActivity.create(context, 0)).setup().get())

    @Test
    fun event_delete() {
        val activity = event()
        settle()
        activity.findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar).menu.performIdentifierAction(R.id.info_action_delete, 0)
        settle()
        shoot("event_delete", activity, dialog = true)
    }

    @Test
    fun event_edit() = shoot("event_edit", Robolectric.buildActivity(EditEventActivity::class.java, Intent(Intent.ACTION_EDIT, dentist, context, EditEventActivity::class.java).putExtra(CalendarController.EVENT_EDIT_ON_LAUNCH, true).at(14)).setup().get())

    @Test
    fun event_new() = shoot("event_new", Robolectric.buildActivity(EditEventActivity::class.java, Intent(Intent.ACTION_EDIT, null, context, EditEventActivity::class.java).at(14)).setup().get())

    @Test
    fun quick_create() {
        val activity = Robolectric.buildActivity(AllInOneActivity::class.java).setup().get()
        CreateEventDialogFragment().apply { setDay(Time().apply { set(System.currentTimeMillis()) }) }.show((activity as FragmentActivity).supportFragmentManager, "new")
        settle()
        shoot("quick_create", activity, dialog = true)
    }

    @Test
    fun search() = shoot("search", Robolectric.buildActivity(SearchActivity::class.java, Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, "e")).setup().get())

    @Test
    fun settings() = shoot("settings", Robolectric.buildActivity(SettingsActivity::class.java).setup().get())

    @Test
    fun general() = shoot(
        "settings_general",
        Robolectric.buildActivity(SettingsActivity::class.java, Intent(context, SettingsActivity::class.java).putExtra(EXTRA_SHOW_FRAGMENT, GeneralPreferences::class.java.name)).setup().get(),
    )

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0} corner={1}")
        fun cases() = listOf(arrayOf<Any>(false, 0), arrayOf<Any>(false, 24), arrayOf<Any>(true, 0), arrayOf<Any>(true, 24))
    }
}
