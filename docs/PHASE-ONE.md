# Phase one: what changed, and what still needs a phone

## The requests

| Asked for | What was done |
|---|---|
| Dragging to another page is glitchy and fails | Rebuilt. See "The drag" below |
| Long press shows too little | App info, Pause today, Widgets, the app's own shortcuts, rename, hide, uninstall |
| Widgets of other apps are missing | All of them, with previews, setup, resize and later changes |
| Complete what is incomplete | The clock safety net (part 2 of 2) is connected; the open list in `ISLAND-V2.md` is done (reply, idle info, full screen, backup, microphone, licence file) |
| Crucial features that are missing | Folders, dock editing, shortcuts from other apps, notification dots, gestures, hidden apps, icon packs, work profile, undo, suggestions |
| Themes must be easy to add later | A theme is a folder with a `theme.json`. No code changes. See `THEMES.md` |
| Handle permissions properly | One screen with reason, state and action for each; everything works in part without it. See `PERMISSIONS.md` |
| Use Shizuku, but do not depend on it | It gives all permissions in one step and allows a strict pause. Nothing else needs it |

Stages E (timed tasks), G (air gestures), H (web space) and I (system colours) of the plan are separate features and were not started. They are not half-done work that was left out.

## The drag

**Why it failed.** Each icon listened for its own drag, and the icon was part of its page. When the page turned, the pager threw the old page away, the icon with it, and the drag ended without a drop. A test that moves a finger over the old code shows it: within a page the drop arrives, across pages it never does.

**Now.** The icon only reports the long press. The finger is followed by one handler on the outermost box of the home screen (`dragOwner` in `ui/DragController.kt`), which never goes away. What is under the finger, and what a drop does, is decided by pure code with its own tests (`logic/DragMath.kt`, `logic/HomeOps.kt`).

If you change it, keep these:

- Items never handle a drag themselves. They call `drag.press(...)` and that is all.
- Page numbers change only when a drop is final (`compactPages`), never during a drag.
- A drop reads the finger's last position, not the outline that was shown, because the outline may be a moment behind.

## Pause for today

Three layers, each as far as it is allowed:

1. Always: the icon turns grey and ThemeLab does not open the app.
2. With notification access its notifications wait until midnight. With the accessibility service the app is closed when something else opens it.
3. Strict, off by default, needs Shizuku: Android itself suspends the app.

Strict is a choice because only Shizuku can lift it again. If Shizuku is not running at midnight the app stays paused until it is; ThemeLab then releases it by itself.

The phone app, Settings and ThemeLab cannot be paused. Notifications that were held back come back at midnight, also when the app is resumed earlier: Android gives no way to call them back.

## What was checked

- Unit tests and UI tests on the JVM, lint without errors, release build with R8. The numbers are in every CI run.
- The UI tests use the real screens: drag over one and two pages, back, onto a new page, into the dock, into and out of folders, from the drawer, with a locked layout, with a screen reader.
- The release APK is signed with the key in `ci/`, so it installs over earlier builds.

## What still needs a phone

These depend on Android or on other apps, and no test here can stand in for them:

1. Add a widget of another app (Google, Clock, Calendar). The first time Android asks for permission. Then resize it, and open its settings from the long-press menu if it has any.
2. Long-press Reddit, Claude or Maps: their own entries must show. Drag one onto the home screen.
3. Pause an app, open it from a notification or from the recent apps: it must close.
4. Answer a message from the island with the keyboard. If the keyboard does not come up, the quick answers still work.
5. Open a game or a full-screen video: the island must hide.
6. Swipe down for notifications without the accessibility service. Android may block this on some phones; with the service it always works.
7. With Shizuku: Permissions, Allow everything above.
8. The updated emulator scripts (`ci/drive.py`, `ci/drive_island.py`) have not run yet; the first push will tell. A failed check there does not stop the build.
