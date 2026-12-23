package com.android.calendar.theme

import android.content.Context
import com.android.calendar.Utils
import com.android.calendar.theme.model.Theme

object ThemeUtils {

    private const val THEME_PREF = "pref_theme"

    fun getTheme(context: Context): Theme {
        val theme = Utils.getSharedPreference(context, THEME_PREF, Theme.SYSTEM.name)
        // Escale's palette has no black theme; an old "black" choice is the dark one.
        return when (theme.uppercase()) {
            "LIGHT" -> Theme.LIGHT
            "DARK", "BLACK" -> Theme.DARK
            else -> Theme.SYSTEM
        }
    }

    /** The suffix of the colours and drawables that differ in the dark theme. */
    fun getSuffix(context: Context): String = if (isSystemInDarkTheme(context)) "_dark" else ""
}
