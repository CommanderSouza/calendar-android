# Calendar

Calendar shows and edits the events of an Android phone. It is a fork of
[Etar](https://github.com/Etar-Group/Etar-Calendar), made to look and work as one with
[Escale](https://github.com/CommanderSouza/escale), a launcher. It does not use the network.

<img src="docs/screenshot.png" alt="Calendar: the agenda, and the month in the dark theme" width="480">

## Features

- **Month, week, day and agenda views**, over every calendar Android has: the ones synced by Escale or DAVx5, and
  offline calendars made in the app. Settings are grouped as in Escale.
- **Reminders** as notifications, with snooze and quick replies; event editing with repeats, guests and time zones.
- **Tasks** from the [Tasks.org](https://tasks.org) app (15.12 or newer) on the day they are due, in every view, the
  search and the widgets. Turn them on under Settings > General. A tap completes a task or opens it in Tasks.org.
- **Import and export** of `.ics` files, and sharing of events.
- **Widgets**: agenda, month and week.
- **Colours and corners** from Escale when it is the launcher, else the phone's dynamic colours. They change at
  once, in the widgets and notifications too. Light, dark or the system's theme.
- **Escale and Android's intents**: opens events, new events and calendar links the way a default calendar app
  should.

What differs from Etar: the look above, Material Symbols icons, a new name, a new icon with the day of the month,
and no colour themes, black mode or donation pages. Installs beside Etar. The rest follows its releases.

## Install

Add `https://github.com/CommanderSouza/calendar-android` to [Obtainium](https://obtainium.imranr.dev/): it installs
and updates the signed APK from the GitHub releases. Android 11 or newer. Calendar needs the calendar permission,
and notifications for reminders.

## Build

```sh
git clone https://github.com/CommanderSouza/calendar-android.git
cd calendar-android
mise exec -- gradle assembleDebug
```

`fish tools/release.fish` publishes the version in `gradle.properties`, signed with the key in `~/.secrets/`.
`fish tools/icon.fish name` fetches a Material Symbols icon as `sym_name.xml`.

## License

GPL-3.0-or-later. See [LICENSE](LICENSE); parts from the Android Open Source Project are under the Apache
License 2.0 ([LICENSE.apache2](LICENSE.apache2)).

## Credits

- [Etar](https://github.com/Etar-Group/Etar-Calendar) (GPL-3.0) by the Etar Project and everyone who helps:
  nearly all of this app.
- [Tasks.org](https://github.com/tasks/tasks) (GPL-3.0): keeps the tasks, and lets other apps show them.
- [Open Sans](https://github.com/googlefonts/opensans) (OFL-1.1): the day numbers in the launcher icon.
- [AOSP Calendar](https://android.googlesource.com/platform/packages/apps/Calendar/) (Apache-2.0) by the Android
  Open Source Project, where Etar began, and the
  [Free Software for Android](https://github.com/Free-Software-for-Android/Standalone-Calendar) team's standalone
  version of it.
- [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0): the icons.
- [Material Components for Android](https://github.com/material-components/material-components-android),
  [AndroidX](https://developer.android.com/jetpack/androidx) and
  [lib-recur](https://github.com/dmfs/lib-recur): the libraries it builds on.
