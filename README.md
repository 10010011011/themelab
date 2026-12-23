# ThemeLab

An Android home screen (Android 12 and newer) with a Dynamic Island. It replaces the stock launcher and is built to carry whole themes.

Version 0.2.0 finishes phase one: the launcher and the island work as a daily home screen. Phase two adds the theme designs; the format they use is ready (`docs/THEMES.md`).

## What it does

- **Home screen.** Drag icons, folders, shortcuts and widgets anywhere: across pages, into the dock, out of a folder, straight from the drawer. Others make room, and removing can be undone.
- **Several at once.** Long-press the wallpaper, Select multiple apps, draw a box over the icons and carry them together.
- **Pages.** Empty pages stay until you remove them (or turn on automatic removal). The taskbar can be turned off.
- **Left page.** Swipe right on page one. Google's feed panel appears only if Google allows it (launchers built into the phone); otherwise ThemeLab's own glance page slides in.
- **Long press.** App info, pause for today, widgets, and what the app itself offers (Search, New chat, Inbox). A shortcut can be dragged onto the home screen.
- **Widgets.** Every widget on the phone, with previews, the app's own setup screen, resizing and later changes. ThemeLab's own clock, calendar, music, battery and search widgets follow the theme.
- **Dynamic Island size.** Width, height, corners and padding of the opened island.
- **Dynamic Island.** Music, calls, timers, navigation, messages with reply, calendar, connections with battery level, camera and microphone dots, flashlight, Do Not Disturb.
- **The rest of a launcher.** Drawer with search, suggestions and work apps, folders in two sizes, icon shapes, icon packs, notification dots, gestures, hidden apps, backup.

ThemeLab has no internet permission, so nothing it reads can leave the phone. The build fails if a library tries to add it.

## Install

1. Releases -> `latest` -> `ThemeLab.apk`. Updates install over the old build and keep your layout.
2. Open ThemeLab -> Set as home app.
3. Home settings -> Permissions shows what each permission is for. The home screen works without any.

Switch back any time: Settings -> Apps -> Default apps -> Home app.

## Build

Java 21 and Gradle 9.6.1 (there is no wrapper in the repo):

```
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The tests also save a picture of every screen in `app/build/shots`, so a change can be looked at without a phone.

## Notes

| File | What is in it |
|---|---|
| `docs/THEMELAB.md` | Goal, decisions, stages, code map, rules. Start here |
| `docs/PHASE-ONE.md` | What phase one changed and why, what was checked, what still needs a phone |
| `docs/THEMES.md` | How to add a theme |
| `docs/PERMISSIONS.md` | Every permission, and what works without it |
| `docs/GITHUB.md` | The workflows, and how to publish a version |
| `docs/ISLAND-V2.md`, `docs/SHIZUKU.md` | The island and the optional Shizuku link in detail |

## Licence

GNU GPL v3, see `LICENSE`. Parts of the island's camera reading come from Smart Island by Animesh Gupta (GPL-3.0); see `NOTICE.md`.
