// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.theme

import android.annotation.SuppressLint
import android.graphics.Rect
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

/**
 * Draws a list as Escale's settings: the rows between two titles become one group of cards
 * ([EscaleCard]), 12 dp from the screen's edges. [isRow] tells rows from titles by their position.
 */
class EscaleGroups(private val isRow: (Int) -> Boolean) : RecyclerView.ItemDecoration() {
    private fun card(list: RecyclerView, position: Int) = position in 0 until (list.adapter?.itemCount ?: 0) && isRow(position)

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        val side = EscaleCard.dp(view, 12)
        outRect.set(side, 0, side, 0)
        if (position == RecyclerView.NO_POSITION || !card(parent, position)) return
        val first = !card(parent, position - 1)
        val last = !card(parent, position + 1)
        if (!first) outRect.top = EscaleCard.dp(view, 2) else if (position == 0) outRect.top = EscaleCard.dp(view, 8)
        if (last) outRect.bottom = EscaleCard.dp(view, 8)
        EscaleCard.shape(view, first, last)
    }

    companion object {
        /** Groups the rows of [list], whose adapter must be set. */
        fun attach(list: RecyclerView, isRow: (Int) -> Boolean) {
            list.addItemDecoration(EscaleGroups(isRow))
            // A row's corners depend on its neighbours, which a change does not measure again.
            list.adapter?.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() { list.post { list.invalidateItemDecorations() } }
                override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = onChanged()
                override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = onChanged()
                override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = onChanged()
            })
        }

        private fun all(group: PreferenceGroup): List<Preference> =
            (0 until group.preferenceCount).flatMap { val p = group.getPreference(it); listOf(p) + if (p is PreferenceGroup) all(p) else emptyList() }

        /** Gives every preference screen of [activity] Escale's groups. Upstream's screens stay as they are. */
        fun follow(activity: FragmentActivity) {
            activity.supportFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
                    if (f is PreferenceFragmentCompat) group(f)
                }
            }, true)
        }

        @SuppressLint("RestrictedApi") // Only the adapter tells a row from a title.
        private fun group(fragment: PreferenceFragmentCompat) {
            fragment.setDivider(null)
            // Without icons the rows start at the card's edge, as Escale's do.
            fragment.preferenceScreen?.let { screen ->
                val preferences = all(screen)
                val icons = preferences.any { it !is PreferenceCategory && it.icon != null }
                preferences.forEach { it.isIconSpaceReserved = icons && it !is PreferenceCategory }
            }
            val list = fragment.listView
            list.clipToPadding = false
            list.setPadding(0, 0, 0, EscaleCard.dp(list, 12))
            attach(list) { position -> (list.adapter as? PreferenceGroupAdapter)?.getItem(position).let { it != null && it !is PreferenceCategory } }
        }
    }
}
