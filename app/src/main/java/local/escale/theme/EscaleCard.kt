// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.theme

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.view.menu.MenuBuilder
import androidx.core.view.children
import androidx.core.view.isGone
import ws.xsoh.etar.R

/**
 * One row of a group of cards: `surfaceBright`, with `medium` corners at the ends of the group and
 * `extraSmall` ones between its rows, 2 dp apart. [EscaleGroup] shapes the rows of a layout, [EscaleGroups] those of a list.
 */
object EscaleCard {
    private class Card(val first: Boolean, val last: Boolean, val background: RippleDrawable)

    @JvmStatic
    fun shape(row: View, first: Boolean, last: Boolean) {
        val drawn = row.getTag(R.id.escale_card) as? Card
        if (drawn != null && drawn.first == first && drawn.last == last) {
            if (row.background !== drawn.background) row.background = drawn.background
            return
        }
        val card = Card(first, last, drawable(row, first, last))
        // A background brings its own padding, none here, which would replace the row's.
        val padding = Rect(row.paddingLeft, row.paddingTop, row.paddingRight, row.paddingBottom)
        row.background = card.background
        row.setPadding(padding.left, padding.top, padding.right, padding.bottom)
        row.setTag(R.id.escale_card, card)
    }

    fun drawable(row: View, first: Boolean, last: Boolean): RippleDrawable {
        val outer = row.resources.getDimension(R.dimen.escale_corner_medium)
        val inner = row.resources.getDimension(R.dimen.escale_corner_extra_small)
        val top = if (first) outer else inner
        val bottom = if (last) outer else inner
        fun shape(color: Int) = GradientDrawable().apply { setColor(color); cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom) }
        return RippleDrawable(ripple(row.context), shape(row.context.getColor(R.color.escale_surface_bright)), shape(Color.WHITE))
    }

    private fun ripple(context: Context): ColorStateList {
        val value = TypedValue().also { context.theme.resolveAttribute(android.R.attr.colorControlHighlight, it, true) }
        return if (value.resourceId != 0) context.getColorStateList(value.resourceId) else ColorStateList.valueOf(value.data)
    }

    internal fun dp(view: View, value: Int) = (value * view.resources.displayMetrics.density).toInt()
}

/** A vertical layout whose visible children are the rows of one group of cards. */
class EscaleGroup @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    init {
        orientation = VERTICAL
    }

    /** Rows come and go by their visibility, which always measures the layout again. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val rows = children.filterNot { it.isGone }.toList()
        rows.forEachIndexed { i, row ->
            EscaleCard.shape(row, first = i == 0, last = i == rows.lastIndex)
            (row.layoutParams as ViewGroup.MarginLayoutParams).topMargin = if (i == 0) 0 else EscaleCard.dp(row, 2)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

/** Shows the icons of [menu] in its ⋮ list, as the menus of Escale have them. */
@SuppressLint("RestrictedApi") // AppCompat has no public way to ask for them.
fun showIcons(menu: Menu) {
    (menu as? MenuBuilder)?.setOptionalIconsVisible(true)
}
