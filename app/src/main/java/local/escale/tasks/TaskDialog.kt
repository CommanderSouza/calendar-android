// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ws.xsoh.etar.R

/** A task that was tapped among the events: what it says, to complete it or to edit it. */
class TaskDialog : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val task = requireArguments()
        val id = task.getLong(ID)
        val done = task.getBoolean(DONE)
        val activity = requireActivity()
        val builder = MaterialAlertDialogBuilder(activity).setTitle(task.getString(TITLE)).setMessage(task.getString(MESSAGE))
        if (task.getBoolean(READ_ONLY)) return builder.setPositiveButton(android.R.string.ok, null).create()
        return builder
            .setNeutralButton(R.string.edit_label) { _, _ -> activity.startActivity(TaskEditActivity.edit(activity, id)) }
            .setPositiveButton(if (done) R.string.task_not_done else R.string.task_complete) { _, _ ->
                activity.lifecycleScope.launch(Dispatchers.IO) {
                    val store = TaskStore.of(activity)
                    if (done) TaskActions.reopen(store, id) else TaskActions.complete(store, id)
                    Tasks.changed(activity)
                }
            }
            .create()
    }

    companion object {
        private const val TAG = "TaskDialog"
        private const val ID = "id"
        private const val TITLE = "title"
        private const val MESSAGE = "message"
        private const val DONE = "done"
        private const val READ_ONLY = "read_only"

        /** Shows the task of an event, see [Tasks.isTask]. */
        @JvmStatic
        fun show(context: Context, eventId: Long) {
            if (context is FragmentActivity) showTask(context, Tasks.taskId(eventId))
        }

        fun showTask(activity: FragmentActivity, id: Long) {
            activity.lifecycleScope.launch {
                val found = withContext(Dispatchers.IO) { TaskStore.of(activity).run { task(id)?.let { it to list(it.list) } } }
                if (found == null) Toast.makeText(activity, R.string.task_gone, Toast.LENGTH_SHORT).show()
                else if (!activity.supportFragmentManager.isStateSaved) {
                    val (task, list) = found
                    TaskDialog().apply {
                        arguments = bundleOf(ID to task.id, TITLE to task.title, MESSAGE to message(activity, task, list), DONE to task.done, READ_ONLY to (list?.readOnly == true))
                    }.show(activity.supportFragmentManager, TAG)
                }
            }
        }

        private fun message(context: Context, task: Task, list: TaskList?): String = listOfNotNull(
            task.due?.let { TaskText.date(context, it) + if (task.repeats) " · " + context.getString(R.string.task_repeats) else "" },
            list?.title,
            task.notes.trim().ifEmpty { null }?.let { "\n$it" },
        ).joinToString("\n")
    }
}
