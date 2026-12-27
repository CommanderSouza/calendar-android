// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.content.res.ColorStateList
import android.graphics.Paint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import local.escale.theme.EscaleShapes
import ws.xsoh.etar.R
import ws.xsoh.etar.databinding.TaskRowBinding
import ws.xsoh.etar.databinding.TaskSectionBinding
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A row of the Tasks page. */
sealed interface TaskRow {
    data class Section(@StringRes val title: Int) : TaskRow

    /** @param depth how many tasks it is below; [first] and [last] are of its section */
    data class Item(val task: Task, val list: TaskList?, val depth: Int, val first: Boolean, val last: Boolean, val overdue: Boolean) : TaskRow

    companion object {
        /**
         * [tasks] by when they are due, each with its subtasks below it.
         *
         * @param done whether completed tasks are shown
         * @param lists to name each task's list; empty for not
         */
        fun of(tasks: List<Task>, lists: Map<Long, TaskList>, done: Boolean, now: Long): List<TaskRow> {
            val today = LocalDate.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())
            val shown = tasks.filter { done || !it.done }.associateBy { it.id }
            val children = shown.values.filter { it.parent in shown && it.parent != it.id }.groupBy { it.parent }
            val roots = shown.values.filter { it.parent !in shown || it.parent == it.id }

            fun section(task: Task) = when {
                task.done -> R.string.task_completed
                task.due == null -> R.string.task_no_date
                task.isOverdue(now) -> R.string.task_overdue
                task.due.day == today -> R.string.task_today
                task.due.day == today.plusDays(1) -> R.string.task_tomorrow
                else -> R.string.task_later
            }

            val order = compareBy<Task>({ it.due?.day ?: LocalDate.MAX }, { it.due?.takeIf { due -> !due.allDay }?.millis ?: Long.MAX_VALUE }, { -it.priority }, { it.title.lowercase() })
            val sections = roots.groupBy(::section)
            val seen = mutableSetOf<Long>()
            return listOf(R.string.task_overdue, R.string.task_today, R.string.task_tomorrow, R.string.task_later, R.string.task_no_date, R.string.task_completed).flatMap { title ->
                val items = mutableListOf<Pair<Task, Int>>()
                fun add(task: Task, depth: Int) {
                    if (!seen.add(task.id)) return
                    items += task to depth
                    children[task.id].orEmpty().sortedBy { it.done }.forEach { add(it, depth + 1) }
                }
                sections[title].orEmpty().sortedWith(if (title == R.string.task_completed) compareByDescending { it.completed } else order).forEach { add(it, 0) }
                if (items.isEmpty()) emptyList()
                else listOf(Section(title)) + items.mapIndexed { i, (task, depth) -> Item(task, lists[task.list], depth, i == 0, i == items.lastIndex, task.isOverdue(now)) }
            }
        }
    }
}

/** @param tick completes a task or opens it again */
class TaskAdapter(private val open: (Task) -> Unit, private val tick: (Task) -> Unit) : ListAdapter<TaskRow, RecyclerView.ViewHolder>(Same) {
    private object Same : DiffUtil.ItemCallback<TaskRow>() {
        override fun areItemsTheSame(old: TaskRow, new: TaskRow) =
            if (old is TaskRow.Item && new is TaskRow.Item) old.task.id == new.task.id else old == new

        override fun areContentsTheSame(old: TaskRow, new: TaskRow) = old == new
    }

    private class SectionHolder(val binding: TaskSectionBinding) : RecyclerView.ViewHolder(binding.root)
    private class ItemHolder(val binding: TaskRowBinding) : RecyclerView.ViewHolder(binding.root)

    /** Lists that a server lets nobody change. */
    var readOnly: Set<Long> = emptySet()

    override fun getItemViewType(position: Int) = if (getItem(position) is TaskRow.Section) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (type == 0) SectionHolder(TaskSectionBinding.inflate(inflater, parent, false)) else ItemHolder(TaskRowBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is TaskRow.Section -> (holder as SectionHolder).binding.root.setText(row.title)
            is TaskRow.Item -> bind((holder as ItemHolder).binding, row)
        }
    }

    private fun bind(view: TaskRowBinding, row: TaskRow.Item) {
        val task = row.task
        val context = view.root.context
        EscaleShapes.agendaRow(view.root, row.first, row.last)
        view.root.setOnClickListener { open(task) }
        view.taskContent.updatePaddingRelative(start = ((4 + 28 * minOf(row.depth, 4)) * context.resources.displayMetrics.density).toInt())
        view.taskDone.isChecked = task.done
        view.taskDone.isEnabled = task.list !in readOnly
        view.taskDone.contentDescription = context.getString(if (task.done) R.string.task_not_done else R.string.task_complete)
        view.taskDone.buttonTintList = ColorStateList.valueOf(context.getColor(priorityColor(task)))
        view.taskDone.setOnClickListener { tick(task) }
        view.taskTitle.text = task.title.ifBlank { context.getString(R.string.no_title_label) }
        view.taskTitle.paintFlags = view.taskTitle.paintFlags.let { if (task.done) it or Paint.STRIKE_THRU_TEXT_FLAG else it and Paint.STRIKE_THRU_TEXT_FLAG.inv() }
        view.taskTitle.setTextColor(context.getColor(if (task.done) R.color.escale_on_surface_variant else R.color.escale_on_surface))
        view.taskSummary.text = TaskText.summary(context, task, row.list)
        view.taskSummary.isVisible = view.taskSummary.text.isNotEmpty()
    }

    private fun priorityColor(task: Task) = when {
        task.done -> R.color.escale_outline
        task.priority == 3 -> R.color.escale_error
        task.priority == 2 -> R.color.escale_tertiary
        task.priority == 1 -> R.color.escale_primary
        else -> R.color.escale_on_surface_variant
    }
}
