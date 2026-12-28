// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import androidx.core.graphics.ColorUtils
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

    /** The small square with a calendar's colour. */
    @JvmStatic
    fun chip(view: View, color: Int) {
        view.background = GradientDrawable().apply { setColor(color); cornerRadius = view.resources.getDimension(R.dimen.escale_corner_extra_small) }
    }

    /** The icon of a calendar: a 24 dp square of its colour, or only its outline when it is hidden. */
    fun calendar(context: Context, color: Int, shown: Boolean): Drawable = GradientDrawable().apply {
        fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
        setSize(dp(24), dp(24))
        cornerRadius = context.resources.getDimension(R.dimen.escale_corner_extra_small)
        if (shown) setColor(color) else setStroke(dp(2), line(context, color))
    }

    /** [color] for thin lines on a card: nearer to the text's colour until it stands out from the card. */
    @JvmStatic
    fun line(context: Context, color: Int): Int {
        val card = context.getColor(R.color.escale_surface_bright)
        val text = context.getColor(R.color.escale_on_surface)
        return (0..10).map { ColorUtils.blendARGB(color or 0xFF000000.toInt(), text, it / 10f) }.firstOrNull { ColorUtils.calculateContrast(it, card) >= 3 } ?: text
    }

    /** A symbol of a settings row, in Escale's primary. */
    @JvmStatic
    fun icon(context: Context, id: Int): Drawable = context.getDrawable(id)!!.mutate().apply { setTint(context.getColor(R.color.escale_primary)) }

    /** One row of a day in the agenda, as a card of that day's group. A ListView has no margins, so they are part of the card. */
    @JvmStatic
    fun agendaRow(view: View, first: Boolean, last: Boolean) {
        fun dp(value: Int) = EscaleCard.dp(view, value)
        // The insets would become the row's padding, which its layout sets.
        val padding = Rect(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        view.background = InsetDrawable(EscaleCard.drawable(view, first, last), dp(12), if (first) 0 else dp(1), dp(12), if (last) 0 else dp(1))
        view.setPadding(padding.left, padding.top, padding.right, padding.bottom)
    }
}
