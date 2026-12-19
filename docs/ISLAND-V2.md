# Island v2 (placement, design, real sources)

The result of each push is in the ci-status release. This note says what the series of commits does and what is and is not verified, so a later session can pick up from it.

## What changed

- **Placement.** Some phones report the punch-hole as a rectangle that starts at the top edge and is taller than wide (the hole plus the margin above it). The pill was centred on that rectangle, which put it too high. `CutoutShape.hole` now takes the square at the bottom of such a rectangle. A setting (Camera shape: Smart / As reported) turns the correction off. The pill is always centred on the hole; when it would reach above the screen it gets shorter instead of moving down. Offsets saved by older builds are reset once (`layoutRev=2` in island.txt).
- **Placement guide.** Settings > Placement guide > Guide on shows a light grey pill, so the black camera hole is visible inside it and can be centred with the offsets. The detection text lists the reported rectangle, the corrected one and the status bar height.
- **Design.** Sizes follow Apple's Live Activities guidance (card 11 dp from each side, compact pill about 30-37 dp, content snug against the camera). Spring morph between states, content fades in after the shape. Cards per kind: music (art, title, seek bar, controls), timer (big clock, buttons), call (Answer and Decline), live and navigation (icon, text, progress, buttons), message peek (avatar, name, two lines). Tap outside collapses an open card. With one music player, a sideways swipe on the compact pill skips tracks.
- **Real sources.** `IslandNotificationListener` turns notifications into activities. `NotifClassifier` (pure Kotlin, unit tested) holds every rule: clock-app timers and stopwatches, calls (CallStyle and button names), navigation, ongoing live updates, messages (MessagingStyle), downloads (off by default), other notifications (off by default). `MediaSource` follows every media session, so music from any app shows with art, progress and controls (needs notification access).
- **Clock timers.** Clock apps may draw the timer in custom views (a Chronometer in a RemoteViews) instead of the notification's extras. `RemoteChrono` inflates those views and reads the chronometer, so such a timer is seen. Found by CI: the emulator's Clock posted a timer with no text and no chronometer extras, and it was first misread as an alarm.
- **Control.** Settings has switches per kind, a notification-access row, per-app rules (default, live, blocked), a preview row (message, call, timer, navigation) and a list of the last decisions, so a missing message can be explained.

## Verified

- CI: build, unit tests (pure logic: geometry, presenter sizes, codec, classifier, media logic) and the Android 12 emulator run.
- Emulator: the listener connects; a timer started in the Clock app is shown as a timer; a messaging-style notification gives a message card; a plain notification is skipped as intended.
- Not verifiable in CI: the real camera hole (the emulator has none), WhatsApp or other messengers, music apps, Maps, and how the Clock app on the phone draws its timer.

## Decisions

- Timers draw their own clock from the chronometer base, so a running timer needs no update per second.
- Messages peek only when new (under 15 s old), not silenced by Do Not Disturb, importance default or higher. Unchanged reposts are not shown twice.
- Downloads and uploads are off by default: they run for a long time and would hold the island.
- Screen content is never read. Only notification data and media sessions are used.
- A paused clock is recognised by a Resume or Start button (English titles); other languages show it as running.

## References and licences

- ajitpal/dynamic-island-android (MIT): ideas for notification categories. Code here is written fresh.
- agupta07505/SmartIsland (GPL-3.0): the camera reading (`CutoutPick`, `CutoutReader`) is derived from its code, with its notice kept in those files. That makes ThemeLab a GPL-3.0 work (the owner agreed): see `NOTICE.md`. Everything else is still written fresh.
- Apple Human Interface Guidelines, Live Activities: sizes and behaviour.

## v3: camera reading, marker, editor

- **Camera reading.** `CutoutReader` asks the display itself for its cutout (the way Smart Island does) and cuts the reserved box down to the bounds of the cutout path, which is the hole. When that works the Smart / As reported correction is skipped (`exact`). The window insets are the fallback. The detection text in settings says which one was used.
- **Marker.** Ordinary notifications no longer vanish. `NotifIndicator` turns the audible ones (not calls, timers, media, downloads or silent ones) into one persistent activity: a count and the app names, never the text. Tapping it opens the notification shade and clears the marker. The island never dismisses a notification. What already waits when the listener connects is not counted. Switch: Marker for other notifications. The text peek is now "Show the text of other notifications" and stays off by default.
- **Editor.** Settings > Edit position and size opens a second accessibility window over the whole screen, which freezes what is behind it. Drag anywhere to move the island (up to 60 dp), two sliders set the resting width and the height (0 = automatic), four buttons nudge it 1 dp, Reset sets everything back to automatic, Save writes `offsetX`, `offsetY`, `pillW` and `pillH` to island.txt. It closes itself after 5 minutes and in landscape.
- Unit tests: `IslandEditTest`, `NotifIndicatorTest`, `CutoutPickTest`.
- CI run 26: build, 59 unit tests and the Android 12 emulator smoke test passed.

## Not done yet

- Inline reply to messages, idle widgets (clock, date, battery), more system events (Wi-Fi, Bluetooth, headphones), hiding the island in games and video, backup and restore of settings. Smart Island has all of these; the GPL-3.0 is accepted, so port from it.
- The GPL-3.0 licence text file (`LICENSE`) is not in the repo yet: add it with GitHub's licence template, or push it with the next batch.
- Not yet checked on the phone: everything in v3.

## Checks on the phone

1. Grant notification access (Settings > Dynamic Island > Notification access).
2. Start a timer and a stopwatch in the Clock app. If nothing shows, open Settings > Dynamic Island > Recent decisions: a line starting `no text in Clock` describes how the notification is built.
3. Send yourself a message.
4. Play music in another app.
5. If the pill still sits off, open Settings > Edit position and size and drag it onto the camera; send the detection text if it is still wrong.
6. Get a notification from an ordinary app: the island shows a marker with a count. Tap it: the shade opens and the marker goes.
7. In the editor: drag, both sliders, Save, then look at the pill again.
