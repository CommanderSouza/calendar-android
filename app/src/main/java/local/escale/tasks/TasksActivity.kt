// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.database.ContentObserver
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.view.Menu
import android.view.MenuItem
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.edit
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.android.calendar.AllInOneActivity
import com.android.calendar.settings.GeneralPreferences
import com.android.calendar.theme.applyTheme
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.escale.theme.EscaleShapes
import local.escale.theme.showIcons
import ws.xsoh.etar.R
import ws.xsoh.etar.databinding.TaskListDialogBinding
import ws.xsoh.etar.databinding.TasksActivityBinding

/** The tasks of every list or of one, by when they are due. The title's menu chooses the list. */
class TasksActivity : AppCompatActivity() {
    private lateinit var binding: TasksActivityBinding
    private val adapter: TaskAdapter = TaskAdapter(::open, ::tick)
    private val preferences by lazy { GeneralPreferences.getSharedPreferences(this)!! }
    private var lists = emptyList<TaskList>()
    private var loading: Job? = null

    /** The list that is shown, or 0 for all of them. */
    private var shown: Long
        get() = preferences.getLong(KEY_LIST, 0)
        set(id) = preferences.edit { putLong(KEY_LIST, id) }

    private val changes = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(self: Boolean) = load()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The page is one of the calendar's views: it comes and goes as they do, without sliding in from the side.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        applyTheme()
        binding = TasksActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        binding.tasksTitle.setOnClickListener { chooseList() }
        binding.views.selectedItemId = R.id.view_tasks
        binding.views.setOnItemSelectedListener {
            if (it.itemId != R.id.view_tasks) {
                startActivity(AllInOneActivity.showView(this, it.itemId))
                finish()
            }
            true
        }
        binding.tasksList.adapter = adapter
        binding.tasksNew.setOnClickListener { startActivity(TaskEditActivity.create(this, list = shown)) }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) overridePendingTransition(0, 0)
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(Tasks.CONTENT, true, changes)
        load()
    }

    override fun onStop() {
        contentResolver.unregisterContentObserver(changes)
        super.onStop()
    }

    private fun load() {
        loading?.cancel()
        loading = lifecycleScope.launch {
            while (true) {
                val store = TaskStore.of(this@TasksActivity)
                val (all, tasks) = withContext(Dispatchers.IO) {
                    val all = store.lists()
                    if (all.none { it.id == shown }) shown = 0
                    all to if (shown == 0L) store.tasks() else store.tasks("list_id=?", shown.toString())
                }
                lists = all
                binding.tasksTitle.text = all.find { it.id == shown }?.title ?: getString(R.string.task_list_all)
                adapter.readOnly = all.filter { it.readOnly }.map { it.id }.toSet()
                val rows = TaskRow.of(tasks, if (shown == 0L && all.size > 1) all.associateBy { it.id } else emptyMap(), preferences.getBoolean(KEY_DONE, false), System.currentTimeMillis())
                adapter.submitList(rows)
                binding.tasksEmpty.isVisible = rows.isEmpty()
                invalidateOptionsMenu()
                // What is overdue or due today changes while the page is open.
                delay(DateUtils.MINUTE_IN_MILLIS)
            }
        }
    }

    // ---- Tasks ----

    private fun open(task: Task): Unit =
        if (task.list in adapter.readOnly) TaskDialog.showTask(this, task.id) else startActivity(TaskEditActivity.edit(this, task.id))

    private fun tick(task: Task) {
        lifecycleScope.launch {
            val store = TaskStore.of(this@TasksActivity)
            val (before, after) = withContext(Dispatchers.IO) {
                (if (task.done) TaskActions.reopen(store, task.id) else TaskActions.complete(store, task.id)) to store.task(task.id)
            }
            Tasks.changed(this@TasksActivity)
            if (task.done || before.isEmpty()) return@launch
            val moved = after?.takeIf { !it.done }?.due
            val message = if (moved == null) getString(R.string.task_done_message) else getString(R.string.task_moved_message, TaskText.date(this@TasksActivity, moved))
            Snackbar.make(binding.tasksPage, message, Snackbar.LENGTH_LONG).setAnchorView(binding.tasksNew).setAction(R.string.task_undo) {
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { store.restore(before) }
                    Tasks.changed(this@TasksActivity)
                }
            }.show()
        }
    }

    // ---- Lists ----

    private fun chooseList() {
        val menu = PopupMenu(this, binding.tasksTitle)
        menu.setForceShowIcon(true)
        menu.menu.add(0, 0, 0, R.string.task_list_all).setIcon(R.drawable.sym_task_alt)
        lists.forEachIndexed { i, list -> menu.menu.add(0, i + 1, 0, list.title).icon = dot(list.color) }
        menu.menu.add(0, NEW, 0, R.string.task_list_new).setIcon(R.drawable.sym_add)
        menu.setOnMenuItemClickListener {
            if (it.itemId == NEW) editList(null)
            else {
                shown = lists.getOrNull(it.itemId - 1)?.id ?: 0
                load()
            }
            true
        }
        menu.show()
    }

    /** The colour of a list, as big as an icon. */
    private fun dot(color: Int): android.graphics.drawable.Drawable {
        val density = resources.displayMetrics.density
        val square = GradientDrawable().apply { setColor(color or 0xFF000000.toInt()); setSize((16 * density).toInt(), (16 * density).toInt()); cornerRadius = resources.getDimension(R.dimen.escale_corner_extra_small) }
        return android.graphics.drawable.InsetDrawable(square, (4 * density).toInt())
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.tasks, menu)
        showIcons(menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.tasks_show_done).isChecked = preferences.getBoolean(KEY_DONE, false)
        // A list of a server has its name and its end there.
        val own = lists.find { it.id == shown }?.synced == false
        menu.findItem(R.id.tasks_list_edit).isVisible = own
        menu.findItem(R.id.tasks_list_delete).isVisible = own
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val list = lists.find { it.id == shown }
        when (item.itemId) {
            R.id.tasks_show_done -> {
                preferences.edit { putBoolean(KEY_DONE, !item.isChecked) }
                load()
            }
            R.id.tasks_list_edit -> list?.let(::editList)
            R.id.tasks_list_delete -> list?.let(::deleteList)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    /** Names a list and gives it a colour; a new one without [list]. */
    private fun editList(list: TaskList?) {
        val view = TaskListDialogBinding.inflate(layoutInflater)
        var color = list?.color ?: COLORS[lists.size % COLORS.size]
        val size = (32 * resources.displayMetrics.density).toInt()
        val swatches = (COLORS + color).distinct().take(COLORS.size + 1).map { choice ->
            choice to ImageView(this).apply {
                EscaleShapes.chip(this, choice)
                scaleType = ImageView.ScaleType.CENTER
                contentDescription = getString(R.string.preferences_calendar_color)
                setColorFilter(0xFFFFFFFF.toInt())
            }
        }
        fun mark() = swatches.forEach { (choice, swatch) ->
            swatch.setImageResource(if (choice == color) R.drawable.sym_check else 0)
            swatch.isSelected = choice == color
        }
        for ((choice, swatch) in swatches) {
            swatch.setOnClickListener { color = choice; mark() }
            // Each in the middle of its share of the row.
            view.listColors.addView(android.widget.FrameLayout(this).apply { addView(swatch, android.widget.FrameLayout.LayoutParams(size, size, android.view.Gravity.CENTER)) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        mark()
        view.listName.setText(list?.title)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (list == null) R.string.task_list_new else R.string.task_list_edit)
            .setView(view.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save_label) { _, _ ->
                val title = view.listName.text.toString().trim()
                write {
                    val values = (list ?: TaskList(0, "", 0)).copy(title = title, color = color).toValues()
                    if (list == null) shown = insertList(values) else updateList(list.id, values)
                }
            }
            .show()
        val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        save.isEnabled = !view.listName.text.isNullOrBlank()
        view.listName.doAfterTextChanged { save.isEnabled = !it.isNullOrBlank() }
    }

    private fun deleteList(list: TaskList) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.task_list_delete) + ": " + list.title)
            .setMessage(R.string.task_list_delete_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete_label) { _, _ -> write { deleteList(list.id) } }
            .show()
    }

    private fun write(work: TaskStore.() -> Unit) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { TaskStore.of(this@TasksActivity).work() }
            Tasks.changed(this@TasksActivity)
        }
    }

    companion object {
        private const val KEY_LIST = "tasks_page_list"
        private const val KEY_DONE = "tasks_page_completed"
        private const val NEW = Int.MAX_VALUE
        private val COLORS = listOf(0xFF3F7DD8, 0xFF2E8B8B, 0xFF4C9A5B, 0xFFB8860B, 0xFFB3541E, 0xFFC2445A, 0xFF9C4FA8, 0xFF6A4FBF).map { it.toInt() }
    }
}
