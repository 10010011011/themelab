# Changelog

## Unreleased

- New theme, Manga Panels: your own pages, from a zip or pictures, turn behind black and white lettering boxes and balloons, with inked icons. Choose when they turn (coming back, every touch, every swipe, on a timer) and how (page turn, quick fade, none). No panels ship with the app.
- New theme, Freefall: a widgets-only first page, then every home icon packed round the wallpaper's subject and kept off what you mark, then ordinary pages; the icons move between them as you swipe, and groups stay groups. Set your own picture as the wallpaper. Long-press the home screen to paint the clear area or to gather every installed app.
- New theme, Launchpad: a chrome rocket on grid paper with a header bar, a console card (clock, weather, battery, memory, alarm, reminders, player), a signal line, a dot board counting down to your next event, and Oxanium type. It has no dock and hides the status bar on the home screen.
- A theme can lay a texture over any wallpaper (`texture` in its pack).
- New theme, Window Seat: ruled Nord cards on a city-window wallpaper, a sky timeline with sunrise and sunset worked out on the phone, a day and weather card, a system card, a command bar under an eight-icon dock, and icons on dark discs.
- Weather comes from Breezy Weather's data sharing, so ThemeLab still has no internet permission.
- A theme can set a ruled border, the gap around widgets, up to 12 rows and the dock's size. Widgets and places keep their size on screen when moving to or from such a grid.

## 0.4.1

- Tapping beside the cards in recent apps goes home by default (the accessibility service reads that one screen).
- Live activities and alerts use a long pill with their halves at its ends; it can be turned off.
- Timer card: buttons on the left, label and large time on the right.
- Smoother: no recomposition of the home screen on every frame of drawer and left-page swipes; the home window is opaque except while blurring; a baseline profile; one compile through Shizuku after each update.

## 0.4.0

- Twelve separate device designs with selectable wallpaper, widget layout, clock faces, dock opacity, appearance, hex accents and icon treatment. The home role screen now lets you choose your starting theme.
- Six independent island styles with glass finish, compact art and bubble placement settings, a live preview, and adjustable alert duration. Device and mode indicators persist independently of transient alerts.
- Quick actions and focus timer widgets. Start, pause, resume or end a session from the widget or the island. No exact-alarm permission.
- Five optional live gradients, the Android live wallpaper picker, and custom image/GIF support with size limits.
- Import and export portable Studio presets with the Android document picker. No app lists, permission switches or notification contents are included.

## 0.3.0

**New**
- Swipe right on the first page: Google's own feed panel where Google allows it (since Google app 17.82 only for launchers built into the system), otherwise ThemeLab's page with the date, battery, next event, waiting and often used apps slides in under your finger. A swipe never opens an app. Can be turned off.
- Select multiple apps, from the long-press menu of the wallpaper or of an icon. Draw a box with your finger, tap to add or drop icons, drag the picked group anywhere (holding at an edge turns the page), or use Move here, Folder, Remove and New page. Done keeps the result with Undo, Cancel puts everything back.
- Empty pages stay until you remove them. Edit pages: add, reorder, remove. "Remove empty pages automatically" brings the old behaviour back.
- The taskbar can be turned off; its icons are kept.
- Dynamic Island: width, extra height, corners and side padding of the opened island, with a live preview and ready-made sizes.
- Material 3 Expressive touches: segmented settings lists, connected choice buttons and buttons that change shape, a check mark in switches, a wave for the played part of music, cookie, clover and sunny icon shapes.

**Fixed**
- A page that was emptied disappeared by itself and moved everything after it.
- The swipe to and from the left page measured the finger against the page that was moving under it.
- An APK built on your own computer would not install over GitHub's (another signing key and a lower version number).

**Also in 0.3.0**
- Theme "Expressive": backgrounds, text and accent from the wallpaper, cookie icons. A flower icon shape.
- A main page for the Home button (star in Edit pages). Pinch with two fingers, or long-press the page dots, to edit pages.
- Selection toolbar: "All", and buttons that change shape when pressed.
- Wavy ring on the battery widget.

## 0.2.0

Phase one: the home screen and the island are complete enough for daily use.

**Home screen**
- Dragging to another page works. The old code lost the drag when the page it began on scrolled away.
- Icons in the way move aside. Dropping an icon on the middle of another one makes a folder.
- The dock can be changed: drag icons and folders in, out and around.
- Drag straight from the app drawer, out of a folder, or a shortcut out of a long-press menu.
- The target cell is outlined during a drag, the page edge shows when it will turn, and the icon glides to its place.
- Remove and Uninstall targets on top. Removing can be undone.
- Folders: names, two sizes, reorder inside, take apart, pause all.
- Icon size, 6 columns, 8 rows, locked layout, notification dots, new apps on the home screen.
- Gestures: swipe down and double tap, each with a choice of actions.

**Long press**
- App info, Pause today, Widgets, and the app's own shortcuts.
- Rename, hide from the drawer, uninstall. With usage access the menu shows today's screen time.

**Widgets**
- Widgets of every app, with live previews, setup screen, resizing and later changes.
- New widgets drawn by ThemeLab: calendar, music, battery, search.
- "Add to home screen" from other apps (shortcuts and widgets) is answered.

**Dynamic Island**
- Reply to messages, with quick answers or the keyboard.
- Microphone dot, flashlight with an off button, Do Not Disturb, battery saver, aeroplane mode.
- Name and battery level of Bluetooth devices. Count-down to the next calendar event.
- Hides in full-screen apps. Date and battery on the resting pill.
- Clock timers that cannot be read from the notification are shown all the same (this was written before but not connected).
- Fixed: with an activity switched off in settings, swiping between cards could stop at an empty place.

**Under the hood**
- Theme packs: a folder with a `theme.json`. Icon shapes, one-colour icons and icon packs.
- One permission screen that says what each permission is for.
- Backup and restore in one text file.
- An icon is no longer lost while its app is being updated or its work profile is paused.
- UI tests with a real finger, lint, and pictures of every screen in every build.

## 0.1.0

Home role, clock, dock, drawer, pages, drag within a page, three drawer styles, Dynamic Island with real sources.
