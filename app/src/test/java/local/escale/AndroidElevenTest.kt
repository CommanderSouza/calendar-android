// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.android.calendar.AboutActivity
import com.android.calendar.AllInOneActivity
import com.android.calendar.alerts.QuickResponseActivity
import com.android.calendar.event.EditEventActivity
import com.android.calendar.settings.SettingsActivity
import local.escale.tasks.TaskEditActivity
import local.escale.tasks.TasksActivity
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The oldest Android the app installs on has no colours of its own: every screen must open without them, and without Escale. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], shadows = [PlainSpinner::class, PlainQueries::class])
class AndroidElevenTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR, "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        SampleCalendar.use()
        SampleTasks.use()
    }

    private fun opens(activity: Class<out Activity>, intent: Intent = Intent(Intent.ACTION_MAIN)) =
        assertFalse(Robolectric.buildActivity(activity, intent).setup().get().isFinishing)

    @Test
    fun calendar() = opens(AllInOneActivity::class.java)

    @Test
    fun tasks() = opens(TasksActivity::class.java)

    @Test
    fun task() = opens(TaskEditActivity::class.java, TaskEditActivity.create(context, 0))

    @Test
    fun event() = opens(EditEventActivity::class.java, Intent(Intent.ACTION_EDIT))

    @Test
    fun settings() = opens(SettingsActivity::class.java)

    @Test
    fun about() = opens(AboutActivity::class.java)

    @Test
    fun responses() = opens(QuickResponseActivity::class.java, Intent().putExtra(QuickResponseActivity.EXTRA_EVENT_ID, 2L))

    @Test
    fun alarms() = org.junit.Assert.assertTrue(com.android.calendar.Utils.canScheduleAlarms(context))
}
