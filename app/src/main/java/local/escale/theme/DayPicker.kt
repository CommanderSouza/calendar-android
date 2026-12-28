// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.theme

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.format.DateFormat
import android.text.style.DynamicDrawableSpan
import android.text.style.ImageSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.android.calendar.Utils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import ws.xsoh.etar.R
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** Asks for a day: one month as a grid, where a tap picks. Its title leads to the months of a year. */
class DayPicker private constructor(
    private val context: Context,
    private val chosen: LocalDate,
    private var shown: YearMonth,
    private val today: LocalDate,
    private val onPick: OnPick,
) {
    /** [month] counts from 0, as [java.util.Calendar] does. */
    fun interface OnPick { fun pick(year: Int, month: Int, day: Int) }

    private val locale: Locale = context.resources.configuration.locales[0]
    private val view: View = LayoutInflater.from(context).inflate(R.layout.escale_day_picker, null)
    private val title: TextView = view.findViewById(R.id.title)
    private val weekDays: LinearLayout = view.findViewById(R.id.week_days)
    private val grid: LinearLayout = view.findViewById(R.id.grid)
    private val previous: ImageButton = view.findViewById(R.id.previous)
    private val next: ImageButton = view.findViewById(R.id.next)
    private val dialog: AlertDialog = MaterialAlertDialogBuilder(context)
        .setView(view)
        .setNegativeButton(android.R.string.cancel, null)
        .setNeutralButton(R.string.goto_today) { _, _ -> pick(today) }
        .create()

    private var months = false

    private fun pick(day: LocalDate) {
        dialog.dismiss()
        onPick.pick(day.year, day.monthValue - 1, day.dayOfMonth)
    }

    private fun move(by: Long) {
        shown = if (months) shown.plusYears(by) else shown.plusMonths(by)
        draw()
    }

    private fun draw() {
        val name = if (months) shown.year.toString()
        else DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yMMMM"), locale).format(shown)
            .replaceFirstChar { it.titlecase(locale) }
        title.text = withArrow(name)
        title.contentDescription = name
        previous.contentDescription = context.getString(if (months) R.string.previous_year else R.string.previous_month)
        next.contentDescription = context.getString(if (months) R.string.next_year else R.string.next_month)
        weekDays.visibility = if (months) View.GONE else View.VISIBLE
        grid.removeAllViews()
        if (months) drawMonths() else drawDays()
    }

    /** The arrow tells that the title opens the months, and closes them again. */
    private fun withArrow(name: String) = SpannableString("$name\u00a0\u00a0").apply {
        val arrow = context.getDrawable(if (months) R.drawable.sym_expand_less else R.drawable.sym_expand_more)!!.mutate()
        arrow.setTint(context.getColor(R.color.escale_on_surface_variant))
        arrow.setBounds(0, 0, dp(24), dp(24))
        setSpan(ImageSpan(arrow, DynamicDrawableSpan.ALIGN_CENTER), length - 1, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun drawDays() {
        val start = Utils.getFirstDayOfWeekAsCalendar(context) // Sunday is 1
        val first = shown.atDay(1)
        val lead = (first.dayOfWeek.value % 7 - (start - 1) + 7) % 7
        val spoken = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
        // Always six weeks, so that the arrows stay in their place.
        rows(6, 7) { index ->
            val day = first.plusDays((index - lead).toLong())
            cell(day.dayOfMonth.toString(), day == chosen, day == today, YearMonth.from(day) == shown).apply {
                contentDescription = spoken.format(day)
                setOnClickListener { pick(day) }
            }
        }
    }

    private fun drawMonths() = rows(4, 3) { index ->
        val month = YearMonth.of(shown.year, index + 1)
        val name = Month.of(index + 1).getDisplayName(TextStyle.SHORT_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }
        cell(name, month == YearMonth.from(chosen), month == YearMonth.from(today), true).apply {
            setOnClickListener { shown = month; months = false; draw() }
        }
    }

    private fun rows(rows: Int, columns: Int, make: (Int) -> View) = repeat(rows) { row ->
        val line = LinearLayout(context)
        repeat(columns) { column ->
            line.addView(make(row * columns + column), LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { setMargins(dp(1), dp(1), dp(1), dp(1)) })
        }
        grid.addView(line, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    /** The chosen one is filled; today is bold, with an outline when another one is chosen. */
    private fun cell(text: String, chosen: Boolean, today: Boolean, inside: Boolean) = TextView(context).apply {
        this.text = text
        gravity = Gravity.CENTER
        maxLines = 1
        setTextAppearance(R.style.EscalePickerDay)
        isSelected = chosen
        if (today) typeface = Typeface.create(typeface, Typeface.BOLD)
        setTextColor(context.getColor(when {
            chosen -> R.color.escale_on_primary
            today -> R.color.escale_primary
            inside -> R.color.escale_on_surface
            else -> R.color.escale_outline
        }))
        background = shape(chosen, today, inside)
    }

    private fun shape(chosen: Boolean, today: Boolean, inside: Boolean): Drawable {
        val corner = context.resources.getDimension(R.dimen.escale_corner_small)
        val fill = GradientDrawable().apply {
            cornerRadius = corner
            setColor(if (chosen) context.getColor(R.color.escale_primary) else if (inside) context.getColor(R.color.escale_surface_bright) else 0)
            if (today && !chosen) setStroke(dp(2), context.getColor(R.color.escale_primary))
        }
        val mask = GradientDrawable().apply { cornerRadius = corner; setColor(-1) }
        return RippleDrawable(ColorStateList.valueOf(context.getColor(R.color.escale_on_surface) and 0x1FFFFFFF), fill, mask)
    }

    private fun dp(value: Int) = EscaleCard.dp(view, value)

    private fun show() {
        val start = Utils.getFirstDayOfWeekAsCalendar(context)
        repeat(7) { i ->
            val day = java.time.DayOfWeek.of((start - 1 + i + 6) % 7 + 1)
            weekDays.addView(TextView(context).apply {
                text = day.getDisplayName(TextStyle.NARROW_STANDALONE, locale)
                contentDescription = day.getDisplayName(TextStyle.FULL_STANDALONE, locale)
                gravity = Gravity.CENTER
                setTextAppearance(R.style.EscalePickerWeekDay)
            }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        }
        title.setOnClickListener { months = !months; draw() }
        previous.setOnClickListener { move(-1) }
        next.setOnClickListener { move(1) }
        draw()
        dialog.show()
    }

    companion object {
        /** To change a day: opens on its month. [month] counts from 0, as [java.util.Calendar] does. */
        @JvmStatic
        fun change(context: Context, year: Int, month: Int, day: Int, onPick: OnPick) {
            val chosen = LocalDate.of(year, month + 1, day)
            DayPicker(context, chosen, YearMonth.from(chosen), LocalDate.now(), onPick).show()
        }

        /** To go to a day: opens on the month in view and marks only [today]. */
        @JvmStatic
        fun goTo(context: Context, year: Int, month: Int, today: LocalDate, onPick: OnPick) =
            DayPicker(context, today, YearMonth.of(year, month + 1), today, onPick).show()
    }
}
