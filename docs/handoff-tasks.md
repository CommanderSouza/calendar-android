# Handoff: tasks, and no experimental settings

By a Duet session, on `duet/tasks`. The other half, syncing tasks with a server, is `docs/handoff-tasks.md` on the
branch of the same name in `escale`. Either works without the other.

## Finished

- **The experimental settings are gone**, with what they did: the reminders filter for events not answered, the hidden
  copy of the calendar database, and the switch that silenced the battery warning. The warning (the icon in the top bar)
  now shows until the battery optimisation is off for Calendar.
- **Tasks from Tasks.org** (15.12 or newer) on the day they are due: agenda, day, week and month, the search and the three
  widgets. The code is in `local/escale/tasks`; `Tasks.add` puts tasks as rows among those of Android's calendar store, so
  the views draw them as they draw events.
  - Off until turned on under Settings > General > Tasks, which asks for Tasks.org's permission. A second switch hides
    completed tasks.
  - A task has a ○ before its title, a completed one a ✓ and is struck through. It has the colour of its list.
  - A tap shows the task, to complete it or to open it in Tasks.org, where everything else is edited.
  - "New task" in the menu opens Tasks.org's own.
  - A widget that is set to some calendars only shows no tasks.

## Decided here, easy to change

- Tasks stay in Tasks.org: Calendar has no task editor and no sync of its own.
- Only tasks with a due date appear, on that date. Overdue ones are not moved to today, and one that repeats appears on its
  next date only, as Tasks.org keeps just that one.

## How it was tested

On an emulator with Android 12, with a small app that stands in for Tasks.org after its documentation (the real one was not
tried): the settings, the agenda, week and month, the search in the dark theme, and completing a task from its window were
looked at and work. The new menu entry shows, but there was no Tasks.org for it to open.

Not tried: the widgets, the day view with tasks in it, the pt-BR texts on the screen, and a release build.

The Robolectric tests did not run here: Maven Central refused the Android image that they need. That leaves `ScreensTest`,
now with sample tasks, and the new `MergedCursorTest` compiled but never run. The older tests in `com.android.calendar` give
the same results as on `main`, where 223 of 251 fail because they need a real Android.

## Found on the way

Calendar closes at once on Android 11, though it says it supports it (`minSdk` 30): `device_colors.xml` uses Material's
dynamic colours, which need Android 12. This branch does not touch that file, so `main` should do the same. Either raise
`minSdk` to 31 or give Android 11 fixed colours.

## To test on a phone

1. With Tasks.org 15.12 or newer installed, turn on Settings > General > Tasks and allow the access. Then look at tasks
   due today, at a time and all day, in the four views and the three widgets.
2. Complete a task from Calendar, one that repeats too, and undo it. Tasks.org should show the same at once.
3. Complete or move a task in Tasks.org with Calendar open, and with only a widget on the home screen. The widget follows
   within half a minute.
4. Take the permission away in Android's settings: the tasks vanish, and the switch is off.
5. Without Tasks.org, the switch is grey and says what is missing.
6. Try the release build too: the widgets' update runs in WorkManager.

## Next step

Run `gradle :app:testDebugUnitTest :app:recordRoborazziDebug` and look at the pictures. They now have tasks in them, a new
one shows a tapped task, and the ones in the repository are still the old ones. Then merge.
