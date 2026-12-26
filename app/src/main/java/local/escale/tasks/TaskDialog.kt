// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.Log
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.android.calendar.Utils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ws.xsoh.etar.R

/** A task that was tapped: what it says, to complete it or to open it in Tasks.org, where the rest is edited. */
class TaskDialog : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val task = requireArguments()
        val id = task.getLong(ID)
        val completed = task.getBoolean(COMPLETED)
        val activity = requireActivity()
        return MaterialAlertDialogBuilder(activity)
            .setTitle(task.getString(TITLE))
            .setMessage(task.getString(MESSAGE))
            .setNeutralButton(R.string.edit_label) { _, _ -> Tasks.view(activity, id) }
            .apply {
                if (!task.getBoolean(READ_ONLY)) setPositiveButton(if (completed) R.string.task_not_done else R.string.task_complete) { _, _ -> complete(activity, id, !completed) }
            }
            .create()
    }

    companion object {
        private const val TAG = "TaskDialog"
        private const val ID = "id"
        private const val TITLE = "title"
        private const val MESSAGE = "message"
        private const val COMPLETED = "completed"
        private const val READ_ONLY = "read_only"

        /** Shows the task of an event, see [Tasks.isTask]. */
        @JvmStatic
        fun show(context: Context, eventId: Long) {
            val activity = context as? FragmentActivity ?: return
            activity.lifecycleScope.launch {
                val found = inTasks(activity) { Tasks.task(activity, Tasks.taskId(eventId)) }
                if (found == null) Toast.makeText(activity, R.string.task_gone, Toast.LENGTH_SHORT).show()
                else if (!activity.supportFragmentManager.isStateSaved) {
                    val (task, list) = found
                    TaskDialog().apply {
                        arguments = bundleOf(ID to task.id, TITLE to task.title, MESSAGE to message(activity, task, list), COMPLETED to task.completed, READ_ONLY to task.readOnly)
                    }.show(activity.supportFragmentManager, TAG)
                }
            }
        }

        private fun complete(activity: FragmentActivity, id: Long, completed: Boolean) {
            activity.lifecycleScope.launch {
                if (inTasks(activity) { Tasks.complete(activity, id, completed); true } == null) Toast.makeText(activity, R.string.task_failed, Toast.LENGTH_SHORT).show()
            }
        }

        /** Null when Tasks.org fails, or may not be used any more. */
        private suspend fun <T> inTasks(context: Context, work: () -> T): T? = withContext(Dispatchers.IO) {
            runCatching(work).onFailure { Log.w(TAG, "Tasks.org failed", it) }.getOrNull()
        }

        private fun message(context: Context, task: Tasks.Task, list: Tasks.TaskList?): String {
            var flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY
            if (!task.allDay) flags = flags or DateUtils.FORMAT_SHOW_TIME or if (DateFormat.is24HourFormat(context)) DateUtils.FORMAT_24HOUR else 0
            val due = if (task.allDay) DateUtils.formatDateTime(context, task.due, flags) else Utils.formatDateRange(context, task.due, task.due, flags)
            return listOfNotNull(
                due + if (task.repeats) " · " + context.getString(R.string.task_repeats) else "",
                list?.title,
                task.notes.trim().ifEmpty { null }?.let { "\n$it" },
            ).joinToString("\n")
        }
    }
}
