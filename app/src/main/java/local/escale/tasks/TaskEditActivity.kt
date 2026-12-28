// SPDX-License-Identifier: GPL-3.0-or-later
package local.escale.tasks

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.os.BundleCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.android.calendar.Utils
import com.android.calendar.recurrencepicker.RecurrencePickerDialog
import com.android.calendar.settings.GeneralPreferences
import com.android.calendar.theme.applyTheme
import com.google.android.material.chip.Chip
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.escale.theme.EscaleGroup
import ws.xsoh.etar.R
import ws.xsoh.etar.databinding.TaskEditActivityBinding
import ws.xsoh.etar.databinding.EditReminderItemBinding
import ws.xsoh.etar.databinding.TaskSubtaskBinding
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone

/** The form of a task, a new one or one that is there. Nothing is written before it is saved. */
class TaskEditActivity : AppCompatActivity() {
    private lateinit var binding: TaskEditActivityBinding
    private var task = Task()

    /** The subtasks right below it, with new ones that have no id. Those that were taken out are gone from here. */
    private var subtasks = emptyList<Task>()

    /** How it was opened, to tell whether something was changed. */
    private var original = Task() to emptyList<Task>()
    private var lists = emptyList<TaskList>()
    private var ready = false
    private var saving = false

    private val preferences by lazy { GeneralPreferences.getSharedPreferences(this)!! }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyTheme()
        binding = TaskEditActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.include.toolbar)
        binding.include.toolbar.isTitleCentered = false
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeAsUpIndicator(R.drawable.sym_close)
        val id = intent.data?.lastPathSegment?.toLongOrNull() ?: 0
        setTitle(if (id == 0L) R.string.task_new else R.string.task_edit)
        onBackPressedDispatcher.addCallback(this) { leave() }
        listen()
        binding.taskForm.isVisible = false
        lifecycleScope.launch { if (load(id, savedInstanceState)) show() else finish() }
    }

    /** False when the task is gone, or nobody may change it. */
    private suspend fun load(id: Long, saved: Bundle?): Boolean {
        val store = TaskStore.of(this)
        val found = withContext(Dispatchers.IO) {
            val task = if (id == 0L) Task(list = store.listForNew(intent.getLongExtra(LIST, 0).takeIf { it != 0L } ?: preferences.getLong(KEY_LIST, 0)).id) else store.task(id)
            Triple(task, if (id == 0L) emptyList() else store.tasks("parent_id=?", id.toString()), store.lists())
        }
        lists = found.third
        task = found.first ?: return false
        if (lists.find { it.id == task.list }?.readOnly != false) return false
        lists = lists.filter { !it.readOnly }
        subtasks = found.second
        val day = intent.getLongExtra(DAY, 0)
        if (id == 0L && day != 0L) setDue(TaskDate.of(LocalDate.ofInstant(Instant.ofEpochMilli(day), ZoneId.systemDefault())))
        original = task to subtasks
        if (saved != null) {
            BundleCompat.getParcelable(saved, TASK, ContentValues::class.java)?.let { task = Task.of(it) }
            BundleCompat.getParcelableArrayList(saved, SUBTASKS, ContentValues::class.java)?.let { all -> subtasks = all.map(Task::of) }
        }
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!ready) return
        outState.putParcelable(TASK, task.toValues())
        outState.putParcelableArrayList(SUBTASKS, ArrayList(subtasks.map { it.toValues() }))
    }

    // ---- The form ----

    private fun listen() = with(binding) {
        taskTitle.doAfterTextChanged { if (ready) task = task.copy(title = it.toString()) }
        taskNotes.doAfterTextChanged { if (ready) task = task.copy(notes = it.toString()) }
        taskList.setOnClickListener { chooseList() }
        taskDue.setOnClickListener { pickDay(task.due?.day ?: LocalDate.now()) { day -> change { setDue(task.due?.takeIf { !it.allDay }?.let { TaskDate.of(day.atTime(it.local.toLocalTime())) } ?: TaskDate.of(day)) } } }
        taskTime.setOnClickListener {
            pickTime(task.due?.takeIf { !it.allDay }?.local?.toLocalTime() ?: LocalTime.of(9, 0)) { time -> change { setDue(TaskDate.of((task.due?.day ?: LocalDate.now()).atTime(time))) } }
        }
        taskDueClear.setOnClickListener {
            // First the time goes, then the day.
            change { setDue(task.due?.takeIf { !it.allDay }?.let { TaskDate.of(it.day) }) }
        }
        taskReminderAdd.setOnClickListener { addReminder() }
        taskRepeat.setOnClickListener { pickRepeat() }
        taskPriority.setOnCheckedChangeListener { _, id -> if (ready) task = task.copy(priority = PRIORITIES.indexOf(id)) }
        taskTag.setOnEditorActionListener { _, action, _ -> (action == EditorInfo.IME_ACTION_DONE).also { if (it) addTag() } }
        taskTag.setOnItemClickListener { _, _, _, _ -> addTag() }
        taskTag.setOnFocusChangeListener { _, focused -> if (!focused && ready) addTag() }
        taskSubtaskAdd.setOnClickListener {
            subtasks = subtasks + Task()
            showSubtasks(focusLast = true)
        }
    }

    private fun change(work: () -> Unit) {
        work()
        show()
    }

    /** Puts the task into the form. */
    private fun show() = with(binding) {
        ready = false
        if (taskTitle.text.toString() != task.title) taskTitle.setText(task.title)
        if (taskNotes.text.toString() != task.notes) taskNotes.setText(task.notes)
        val due = task.due
        taskList.text = lists.find { it.id == task.list }?.title
        taskDue.text = due?.let { TaskText.day(this@TaskEditActivity, it.day) } ?: getString(R.string.task_due)
        taskTime.text = due?.takeIf { !it.allDay }?.let { TaskText.time(this@TaskEditActivity, it.local.toLocalTime()) } ?: getString(R.string.task_time)
        taskDueClear.isVisible = due != null
        showReminders()
        val (text, known) = TaskText.repeat(this@TaskEditActivity, task.recurrence, from())
        taskRepeat.text = text
        taskRepeat.isEnabled = known
        taskPriority.check(PRIORITIES[task.priority.coerceIn(0, 3)])
        showTags()
        showSubtasks()
        taskForm.isVisible = true
        ready = true
        invalidateOptionsMenu()
        if (task.id == 0L && task.title.isEmpty()) taskTitle.requestFocus()
        loadTags()
    }

    // A group's last row adds one more.
    private fun clear(group: EscaleGroup) = group.removeViews(0, group.childCount - 1)
    private fun add(group: EscaleGroup, row: View) = group.addView(row, group.childCount - 1)

    private fun showReminders() {
        clear(binding.taskReminders)
        for (reminder in task.reminders) {
            val row = EditReminderItemBinding.inflate(layoutInflater, binding.taskReminders, false)
            row.reminderValue.text = TaskText.reminder(this, reminder, task.due, task.start)
            row.reminderRemove.setOnClickListener { change { task = task.copy(reminders = task.reminders - reminder) } }
            add(binding.taskReminders, row.root)
        }
    }

    private fun showTags() {
        val group = binding.taskTags
        group.removeAllViews()
        group.isVisible = task.tags.isNotEmpty()
        for (tag in task.tags) group.addView(Chip(this).apply {
            text = "#$tag"
            isCloseIconVisible = true
            setOnCloseIconClickListener { change { task = task.copy(tags = task.tags - tag) } }
        })
    }

    private var tagsLoaded = false
    private fun loadTags() {
        if (tagsLoaded) return
        tagsLoaded = true
        lifecycleScope.launch {
            val tags = withContext(Dispatchers.IO) { TaskStore.of(this@TaskEditActivity).tasks("tags<>'[]'").flatMap { it.tags }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() } }
            binding.taskTag.setAdapter(ArrayAdapter(this@TaskEditActivity, android.R.layout.simple_dropdown_item_1line, tags))
            binding.taskTag.threshold = 1
        }
    }

    private fun addTag() {
        val tag = binding.taskTag.text.toString().trim().removePrefix("#")
        if (tag.isEmpty()) return
        binding.taskTag.setText("")
        if (task.tags.none { it.equals(tag, ignoreCase = true) }) change { task = task.copy(tags = task.tags + tag) }
    }

    private fun showSubtasks(focusLast: Boolean = false) {
        val group = binding.taskSubtasks
        clear(group)
        subtasks.forEachIndexed { i, _ ->
            val row = TaskSubtaskBinding.inflate(layoutInflater, group, false).also { add(group, it.root) }
            // Android would give every row the state of the last one.
            row.subtaskTitle.isSaveEnabled = false
            row.subtaskDone.isSaveEnabled = false
            row.subtaskTitle.setText(subtasks[i].title)
            row.subtaskDone.isChecked = subtasks[i].done
            fun put(change: Task.() -> Task) { subtasks = subtasks.toMutableList().also { it[i] = it[i].change() } }
            row.subtaskTitle.doAfterTextChanged { put { copy(title = it.toString()) } }
            row.subtaskDone.setOnCheckedChangeListener { _, checked -> put { copy(completed = if (checked) System.currentTimeMillis() else 0) } }
            row.subtaskRemove.setOnClickListener {
                subtasks = subtasks.filterIndexed { at, _ -> at != i }
                showSubtasks()
            }
            row.subtaskTitle.setOnEditorActionListener { _: TextView, action, _ ->
                (action == EditorInfo.IME_ACTION_NEXT && i == subtasks.lastIndex && subtasks[i].title.isNotBlank()).also { if (it) binding.taskSubtaskAdd.performClick() }
            }
            if (focusLast && i == subtasks.lastIndex) row.subtaskTitle.requestFocus()
        }
    }

    // ---- What the buttons ask ----

    private fun chooseList() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.preferences_tasks_category)
            .setSingleChoiceItems(lists.map { it.title }.toTypedArray(), lists.indexOfFirst { it.id == task.list }) { dialog, i ->
                change { task = task.copy(list = lists[i].id) }
                dialog.dismiss()
            }
            .show()
    }

    private fun pickDay(day: LocalDate, then: (LocalDate) -> Unit) {
        val picker = MaterialDatePicker.Builder.datePicker()
            .setSelection(TaskDate.of(day).millis)
            .setCalendarConstraints(CalendarConstraints.Builder().setFirstDayOfWeek(Utils.getFirstDayOfWeekAsCalendar(this)).build())
            .setTitleText(R.string.task_due)
            .build()
        picker.addOnPositiveButtonClickListener { then(TaskDate(it, true).day) }
        picker.show(supportFragmentManager, "day")
    }

    private fun pickTime(time: LocalTime, then: (LocalTime) -> Unit) {
        val picker = MaterialTimePicker.Builder().setHour(time.hour).setMinute(time.minute)
            .setTimeFormat(if (DateFormat.is24HourFormat(this)) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H)
            .setInputMode(MaterialTimePicker.INPUT_MODE_CLOCK).build()
        picker.addOnPositiveButtonClickListener { then(LocalTime.of(picker.hour, picker.minute)) }
        picker.show(supportFragmentManager, "time")
    }

    /** Sets or clears the date, and takes along what depends on it. */
    private fun setDue(due: TaskDate?) {
        val before = task.due
        val others = task.reminders.filter { it.kind != TaskReminder.Kind.FromDue }
        val usual = TaskReminder(TaskReminder.Kind.FromDue, if (due?.allDay == true) MORNING else 0)
        val start = task.start
        task = task.copy(
            due = due,
            // It starts as long before as it did.
            start = if (due == null || before == null || start == null) start else java.time.Duration.between(before.local, due.local).let { by ->
                start.local.plus(by).let { if (start.allDay) TaskDate.of(it.toLocalDate()) else TaskDate.of(it) }
            },
            reminders = when {
                due == null -> others
                before == null -> task.reminders.ifEmpty { listOf(usual) }
                // Minutes before a time say nothing about a day.
                before.allDay != due.allDay -> others + if (task.reminders.size > others.size) listOf(usual) else emptyList()
                else -> task.reminders
            },
            recurrence = if (due == null && start == null) "" else task.recurrence,
        )
    }

    private fun addReminder() {
        val due = task.due
        val offsets = if (due == null) emptyList() else if (due.allDay) listOf(MORNING, MORNING - DAY_LENGTH, MORNING - 2 * DAY_LENGTH, MORNING - 7 * DAY_LENGTH) else listOf(0L, -10 * MINUTE, -30 * MINUTE, -60 * MINUTE, -DAY_LENGTH)
        val choices = offsets.map { TaskReminder(TaskReminder.Kind.FromDue, it) }.filter { it !in task.reminders }
        if (choices.isEmpty()) return pickReminder()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.task_reminder_add)
            .setItems((choices.map { TaskText.reminder(this, it, due, null) } + getString(R.string.task_reminder_pick)).toTypedArray()) { _, i ->
                choices.getOrNull(i)?.let(::addReminder) ?: pickReminder()
            }
            .show()
    }

    private fun addReminder(reminder: TaskReminder) = change { task = task.copy(reminders = (task.reminders + reminder).distinct()) }

    private fun pickReminder() = pickDay(task.due?.day ?: LocalDate.now()) { day ->
        pickTime(LocalTime.of(9, 0)) { time -> addReminder(TaskReminder(TaskReminder.Kind.At, TaskDate.of(LocalDateTime.of(day, time)).millis)) }
    }

    /** What a repeating task repeats from. */
    private fun from() = task.due ?: task.start ?: TaskDate.of(LocalDate.now())

    private fun pickRepeat() {
        val picker = RecurrencePickerDialog()
        picker.arguments = Bundle().apply {
            putLong(RecurrencePickerDialog.BUNDLE_START_TIME_MILLIS, TaskDate.of(from().local).millis)
            putString(RecurrencePickerDialog.BUNDLE_TIME_ZONE, TimeZone.getDefault().id)
            putString(RecurrencePickerDialog.BUNDLE_RRULE, task.recurrence.ifEmpty { null })
        }
        listen(picker)
        picker.show(supportFragmentManager, REPEAT)
    }

    private fun listen(picker: RecurrencePickerDialog) = picker.setOnRecurrenceSetListener { rule ->
        change {
            if (!rule.isNullOrEmpty() && task.due == null) setDue(from())
            task = task.copy(recurrence = rule.orEmpty())
        }
    }

    override fun onStart() {
        super.onStart()
        // After the screen was made again, as when it was turned.
        (supportFragmentManager.findFragmentByTag(REPEAT) as? RecurrencePickerDialog)?.let(::listen)
    }

    // ---- The end ----

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.task_edit, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.task_delete).isVisible = ready && task.id != 0L
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.task_save -> save()
            R.id.task_delete -> MaterialAlertDialogBuilder(this).setMessage(R.string.task_delete_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete_label) { _, _ -> write { TaskActions.delete(this, task.id) } }
                .show()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onSupportNavigateUp(): Boolean {
        leave()
        return true
    }

    private fun leave() {
        if (!ready || original == task to subtasks) return finish()
        MaterialAlertDialogBuilder(this).setMessage(R.string.discard_event_changes)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.discard) { _, _ -> finish() }
            .show()
    }

    private fun save() {
        if (!ready) return
        addTag()
        val task = task.copy(title = task.title.trim(), notes = task.notes.trimEnd())
        val wanted = subtasks.map { it.copy(title = it.title.trim()) }.filter { it.id != 0L || it.title.isNotEmpty() }
        // Nothing to keep.
        if (task.id == 0L && task.title.isEmpty() && task.notes.isEmpty() && wanted.isEmpty()) return finish()
        val (was, before) = original
        preferences.edit { putLong(KEY_LIST, task.list) }
        write {
            // It may have been synced or completed while it was open here: only what was changed here is written.
            val now = if (task.id == 0L) Task() else task(task.id) ?: Task()
            val merged = if (now.id == 0L) task.copy(id = 0) else now.with(was, task)
            // A subtask that goes to another list leaves its task.
            val id = save(if (merged.list != now.list && now.id != 0L) merged.copy(parent = 0) else merged)
            for (gone in before.filter { old -> wanted.none { it.id == old.id } }) TaskActions.delete(this, gone.id)
            for (subtask in wanted) {
                val old = before.find { it.id == subtask.id }
                when {
                    old == null -> save(subtask.copy(id = 0, list = merged.list, parent = id))
                    old != subtask -> {
                        task(subtask.id)?.takeIf { it.title != subtask.title }?.let { save(it.copy(title = subtask.title)) }
                        if (subtask.done && !old.done) TaskActions.complete(this, subtask.id)
                        if (!subtask.done && old.done) task(subtask.id)?.let { save(it.copy(completed = 0)) }
                    }
                }
            }
            for (part in below(id)) if (part.list != merged.list) save(part.copy(list = merged.list))
        }
    }

    /** This task with what differs between [was] and [edited]. */
    private fun Task.with(was: Task, edited: Task): Task {
        fun <T> pick(field: (Task) -> T) = if (field(edited) != field(was)) field(edited) else field(this)
        return copy(
            list = pick { it.list }, title = pick { it.title }, notes = pick { it.notes }, priority = pick { it.priority }, due = pick { it.due }, start = pick { it.start },
            recurrence = pick { it.recurrence }, tags = pick { it.tags }, reminders = pick { it.reminders },
        )
    }

    private fun write(work: TaskStore.() -> Unit) {
        if (saving) return
        saving = true
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { TaskStore.of(this@TaskEditActivity).all(work) }
            Tasks.changed(this@TaskEditActivity)
            finish()
        }
    }

    companion object {
        private const val LIST = "list"
        private const val DAY = "day"
        private const val TASK = "task"
        private const val SUBTASKS = "subtasks"
        private const val REPEAT = "repeat"

        /** The list that the last task was saved in. */
        private const val KEY_LIST = "tasks_last_list"
        private const val MINUTE = 60_000L
        private const val DAY_LENGTH = 24 * 60 * MINUTE

        /** 9 o'clock, when a day reminds. */
        private const val MORNING = 9 * 60 * MINUTE
        private val PRIORITIES = listOf(R.id.task_priority_none, R.id.task_priority_low, R.id.task_priority_medium, R.id.task_priority_high)

        fun edit(context: Context, id: Long): Intent = Intent(Intent.ACTION_EDIT, Tasks.CONTENT.buildUpon().appendPath("tasks").appendPath(id.toString()).build(), context, TaskEditActivity::class.java)

        fun create(context: Context, list: Long): Intent = Intent(context, TaskEditActivity::class.java).setAction(Intent.ACTION_INSERT).putExtra(LIST, list)

        /** A new task that is due on the day of [time]. */
        @JvmStatic
        fun createOn(context: Context, time: Long): Intent = Intent(context, TaskEditActivity::class.java).setAction(Intent.ACTION_INSERT).putExtra(DAY, time)
    }
}
