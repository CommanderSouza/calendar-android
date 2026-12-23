// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import ws.xsoh.etar.R

/**
 * Draws a preference list as Escale's settings: the rows of each category become one group of
 * cards (`medium` corners at its ends, `extraSmall` between rows, 2 dp apart, 12 dp from the
 * screen's edges) and the divider lines go. Upstream's preference screens stay as they are.
 */
class EscaleGroups(context: Context) : RecyclerView.ItemDecoration() {
    private val density = context.resources.displayMetrics.density
    private val outer = context.resources.getDimension(R.dimen.escale_corner_medium)
    private val inner = context.resources.getDimension(R.dimen.escale_corner_extra_small)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.escale_surface_container) }
    private val path = Path()
    private val rect = RectF()

    private fun card(parent: RecyclerView, position: Int): Boolean {
        val adapter = parent.adapter as? PreferenceGroupAdapter ?: return false
        if (position !in 0 until adapter.itemCount) return false
        return adapter.getItem(position).let { it != null && it !is PreferenceCategory }
    }

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        if (position == RecyclerView.NO_POSITION || !card(parent, position)) return
        val side = (12 * density).toInt()
        outRect.set(side, if (card(parent, position - 1)) (2 * density).toInt() else 0, side, if (card(parent, position + 1)) 0 else (8 * density).toInt())
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val position = parent.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION || !card(parent, position)) continue
            val top = if (card(parent, position - 1)) inner else outer
            val bottom = if (card(parent, position + 1)) inner else outer
            rect.set(child.left + child.translationX, child.top + child.translationY, child.right + child.translationX, child.bottom + child.translationY)
            path.reset()
            path.addRoundRect(rect, floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom), Path.Direction.CW)
            canvas.drawPath(path, paint)
        }
    }

    companion object {
        private fun all(group: PreferenceGroup): List<Preference> =
            (0 until group.preferenceCount).flatMap { val p = group.getPreference(it); listOf(p) + if (p is PreferenceGroup) all(p) else emptyList() }

        /** Gives every preference screen of [activity] Escale's groups. */
        fun follow(activity: FragmentActivity) {
            activity.supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
                    if (f !is PreferenceFragmentCompat) return
                    f.setDivider(null)
                    // Without icons the rows start at the card's edge, as Escale's do.
                    f.preferenceScreen?.let { screen -> if (all(screen).none { it.icon != null }) all(screen).forEach { it.isIconSpaceReserved = false } }
                    f.listView.addItemDecoration(EscaleGroups(activity))
                }
            }, true)
        }
    }
}
