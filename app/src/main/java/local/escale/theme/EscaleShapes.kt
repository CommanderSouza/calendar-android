// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.theme

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.View
import ws.xsoh.etar.R

/** Escale's shapes for the parts of the calendar that draw themselves. */
object EscaleShapes {
    /** An event's block: `extraSmall` corners, less when the block is too small for them. */
    @JvmStatic
    fun drawEvent(context: Context, canvas: Canvas, rect: Rect, paint: Paint) {
        val radius = minOf(context.resources.getDimension(R.dimen.escale_corner_extra_small), rect.width() / 2f, rect.height() / 2f)
        val smooth = paint.isAntiAlias
        paint.isAntiAlias = true
        canvas.drawRoundRect(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat(), radius, radius, paint)
        paint.isAntiAlias = smooth
    }

    /** The event's name, time and place: a card in the event's colour. */
    @JvmStatic
    fun headline(view: View, color: Int) = fill(view, color, R.dimen.escale_corner_medium)

    /** The small square with a calendar's colour. */
    @JvmStatic
    fun chip(view: View, color: Int) = fill(view, color, R.dimen.escale_corner_extra_small)

    private fun fill(view: View, color: Int, corner: Int) {
        view.background = GradientDrawable().apply { setColor(color); cornerRadius = view.resources.getDimension(corner) }
    }

    /** One row of a day in the agenda, as a card of that day's group. */
    @JvmStatic
    fun agendaRow(view: View, first: Boolean, last: Boolean) {
        val res = view.resources
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), res.displayMetrics).toInt()
        val outer = res.getDimension(R.dimen.escale_corner_medium)
        val inner = res.getDimension(R.dimen.escale_corner_extra_small)
        val radii = FloatArray(8) { if (if (it < 4) first else last) outer else inner }
        fun shape(color: Int) = GradientDrawable().apply { setColor(color); cornerRadii = radii }
        val value = TypedValue().also { view.context.theme.resolveAttribute(android.R.attr.colorControlHighlight, it, true) }
        val ripple = if (value.resourceId != 0) view.context.getColorStateList(value.resourceId) else ColorStateList.valueOf(value.data)
        val card = RippleDrawable(ripple, shape(view.context.getColor(R.color.escale_surface_container)), shape(-1))
        view.background = InsetDrawable(card, dp(12), if (first) 0 else dp(1), dp(12), if (last) dp(8) else dp(1))
    }
}
