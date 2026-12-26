// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.android.calendar.Utils
import java.time.Duration

/** Draws the widgets again when something changed in Tasks.org, then waits for the next change. */
class TasksWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        if (Tasks.isShown(applicationContext)) {
            Utils.sendUpdateWidgetIntent(applicationContext)
            wait(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "tasks"

        /** After tasks were turned on or off. */
        fun update(context: Context) {
            if (Tasks.isShown(context)) wait(context, ExistingWorkPolicy.REPLACE) else WorkManager.getInstance(context).cancelUniqueWork(NAME)
            Utils.sendUpdateWidgetIntent(context)
        }

        private fun wait(context: Context, policy: ExistingWorkPolicy) {
            val change = Constraints.Builder().addContentUriTrigger(Tasks.CONTENT, true)
                .setTriggerContentUpdateDelay(Duration.ofSeconds(2)).setTriggerContentMaxDelay(Duration.ofSeconds(30)).build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, policy, OneTimeWorkRequestBuilder<TasksWorker>().setConstraints(change).build())
        }
    }
}
