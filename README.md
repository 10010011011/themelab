# ThemeLab

An Android home screen (Android 12 and newer) with a Dynamic Island. It replaces the stock launcher and is built to carry whole themes.

Version 0.4.0 includes 12 launcher designs, 6 independent island styles, 5 clock faces, persistent device and system indicators, interactive widgets, image/GIF wallpapers and live gradients. [Setup, Studio file exchange and hardware checks](docs/PHASE-TWO.md).

## What it does

- **Home screen.** Drag icons, folders, shortcuts and widgets anywhere: across pages, into the dock, out of a folder, straight from the drawer. Others make room, and removing can be undone.
- **Several at once.** Long-press the wallpaper, Select multiple apps, draw a box over the icons and carry them together.
- **Pages.** Empty pages stay until you remove them (or turn on automatic removal). The taskbar can be turned off.
- **Left page.** Swipe right on page one. Google's feed panel appears only if Google allows it (launchers built into the phone); otherwise ThemeLab's own glance page slides in.
- **Long press.** App info, pause for today, widgets, and what the app itself offers (Search, New chat, Inbox). A shortcut can be dragged onto the home screen.
- **Widgets.** Every widget on the phone, with previews, the app's own setup screen, resizing and later changes. ThemeLab includes clock, calendar, music, battery, daily brief, quick actions, focus timer and search widgets — plus optional addable widgets (never placed by themes by default): Sonora player, standalone weather card, Tasks & Timed tasks (05:00 day boundary, 7–365 day history, Dynamic Island timer), Own timer, Habit streaks, Quick note, and an isolated HTML/JS Web Sandbox.
- **Widget & app links.** Link any app to music (defaults to Sonora when installed), weather (defaults to Google Weather), clock, calendar, battery, and search widgets.
- **Dynamic Island size.** Width, height, corners and padding of the opened island.
- **Dynamic Island.** Music, calls, timers, navigation, messages with reply, calendar, connections with battery level, camera and microphone dots, flashlight, Do Not Disturb.
- **The rest of a launcher.** Drawer with search, suggestions and work apps (kept enabled alongside all apps on pages by default), folders in two sizes, icon shapes, icon packs, notification dots, gestures, hidden apps, backup.

Internet access is used strictly for weather data (Open-Meteo default, optional Google Weather API key, Breezy Weather fallback) and the optional HTML/JS Web Sandbox widget (which includes an offline toggle). Notification and accessibility data never leave the phone. Studio exports are written only to the document you choose using the Android file picker.

## Install

1. Download the ThemeLab APK from the Studio header. This build uses the repository's public development signing certificate. Install only a copy from a trusted source.
2. Open ThemeLab -> Set as home app.
3. Home settings -> Permissions shows what each permission is for. The home screen works without any.

Switch back any time: Settings -> Apps -> Default apps -> Home app.

## Build

Java 21 and Gradle 9.6.1 (there is no wrapper in the repo):

```
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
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
