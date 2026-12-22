# Changelog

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
