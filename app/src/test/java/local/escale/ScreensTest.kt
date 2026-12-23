// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.android.calendar.AllInOneActivity
import com.android.calendar.settings.EXTRA_SHOW_FRAGMENT
import com.android.calendar.settings.GeneralPreferences
import com.android.calendar.settings.SettingsActivity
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
import java.time.Duration

/**
 * The month and the settings, drawn on the JVM in light and dark and with Escale's square and
 * round corners. `gradle :app:recordRoborazziDebug` redraws src/test/screenshots.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h800dp-xhdpi")
class ScreensTest(private val dark: Boolean, private val corner: Int) {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val name = (if (dark) "dark" else "light") + "_r$corner"

    @Before
    fun setUp() {
        if (dark) RuntimeEnvironment.setQualifiers("+night")
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        SampleLook.use(context, corner)
    }

    private fun settle() = repeat(30) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(30) }

    private fun shoot(file: String, activity: Activity) {
        settle()
        fun still(v: View) {
            v.clearAnimation()
            if (v is ViewGroup) { v.layoutAnimation = null; for (i in 0 until v.childCount) still(v.getChildAt(i)) }
        }
        activity.window.decorView.requestLayout()
        settle()
        still(activity.window.decorView)
        activity.window.decorView.captureRoboImage("src/test/screenshots/${file}_$name.png")
    }

    @Test
    fun month() = shoot("month", Robolectric.buildActivity(AllInOneActivity::class.java).setup().get())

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
