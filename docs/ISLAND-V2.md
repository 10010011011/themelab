# Island v2 (placement, design, real sources)

The result of each push is in the ci-status release. This note says what the series of commits does and what is and is not verified, so a later session can pick up from it.

## What changed

- **Placement.** Some phones report the punch-hole as a rectangle that starts at the top edge and is taller than wide (the hole plus the margin above it). The pill was centred on that rectangle, which put it too high. `CutoutShape.hole` now takes the square at the bottom of such a rectangle. A setting (Camera shape: Smart / As reported) turns the correction off. The pill is always centred on the hole; when it would reach above the screen it gets shorter instead of moving down. Offsets saved by older builds are reset once (`layoutRev=2` in island.txt).
- **Placement guide.** Settings > Placement guide > Guide on shows a light grey pill, so the black camera hole is visible inside it and can be centred with the offsets. The detection text lists the reported rectangle, the corrected one and the status bar height.
- **Design.** Sizes follow Apple's Live Activities guidance (card 11 dp from each side, compact pill about 30-37 dp, content snug against the camera). Spring morph between states, content fades in after the shape. Cards per kind: music (art, title, seek bar, controls), timer (big clock, buttons), call (Answer and Decline), live and navigation (icon, text, progress, buttons), message peek (avatar, name, two lines). Tap outside collapses an open card. With one music player, a sideways swipe on the compact pill skips tracks.
- **Real sources.** `IslandNotificationListener` turns notifications into activities. `NotifClassifier` (pure Kotlin, unit tested) holds every rule: clock-app timers and stopwatches, calls (CallStyle and button names), navigation, ongoing live updates, messages (MessagingStyle), downloads, other notifications. `MediaSource` follows every media session, so music from any app shows with art, progress and controls (needs notification access).
- **Clock timers.** Clock apps may draw the timer in custom views (a Chronometer in a RemoteViews) instead of the notification's extras. `RemoteChrono` inflates those views and reads the chronometer, so such a timer is seen. Found by CI: the emulator's Clock posted a timer with no text and no chronometer extras, and it was first misread as an alarm.
- **Control.** Settings has switches per kind, a notification-access row, per-app rules, a preview row (message, call, timer, navigation) and a list of the last decisions, so a missing message can be explained.

## Decisions

- Timers draw their own clock from the chronometer base, so a running timer needs no update per second.
- Screen content is never read. Only notification data and media sessions are used.
- A paused clock is recognised by a Resume or Start button (English titles); other languages show it as running.

## References and licences

- ajitpal/dynamic-island-android (MIT): ideas for notification categories. Code here is written fresh.
- agupta07505/SmartIsland (GPL-3.0): the camera reading (`CutoutPick`, `CutoutReader`) is derived from its code, with its notice kept in those files. That makes ThemeLab a GPL-3.0 work (the owner agreed): see `NOTICE.md`. Everything else is still written fresh.
- Apple Human Interface Guidelines, Live Activities: sizes and behaviour.
- Shizuku API 13.1.5 (Apache-2.0): see `docs/SHIZUKU.md`.

## v3: camera reading, marker, editor

- **Camera reading.** `CutoutReader` asks the display itself for its cutout (the way Smart Island does) and cuts the reserved box down to the bounds of the cutout path, which is the hole. When that works the Smart / As reported correction is skipped (`exact`). The window insets are the fallback. The detection text in settings says which one was used.
- **Marker.** `NotifIndicator` turns ordinary notifications into one persistent activity: a count and the app names, never the text. Tapping it opens the notification shade and clears the marker. The island never dismisses a notification. What already waits when the listener connects is not counted.
- **Editor.** Settings > Edit position and size opens a second accessibility window over the whole screen, which freezes what is behind it. Drag anywhere to move the island (up to 60 dp), two sliders set the resting width and the height (0 = automatic), four buttons nudge it 1 dp, Reset sets everything back to automatic, Save writes `offsetX`, `offsetY`, `pillW` and `pillH` to island.txt. It closes itself after 5 minutes and in landscape.
- **Tap order.** A tap on the pill or on a message peek expands the island; only a tap on the open card opens the app. A tapped peek stays as a normal activity for 20 s.
- **Music.** A player stuck in buffering or skipping leaves after 30 s, a paused one after 45 s, and the check is repeated when the screen comes on (timers do not run while the phone sleeps). The expanded card shows the album art (or the player's icon) as a 56 dp tile.

## v4: notification policy, system indicators, Shizuku

- **Pop-ups only where they belong.** Messages no longer pop up by default (Settings: Messages pop up). They count in the marker. Calls, alarms, timers and charging still pop up. Priority apps always pop up, whatever the importance of the notification.
- **Silent notifications count.** The marker counts silent (low importance) and Do-Not-Disturb notifications too; only minimised ones are left out.
- **Quiet chips for apps at work.** An ongoing notification of an app (Gemini working on a request, a download, a sync) shows as an `ACTIVE` chip with the app's icon and never pops up. A tap expands it, a second tap opens the app. Switch: Quiet chip for apps working in the background. System, status, media, navigation and minimised notifications are left out.
- **App rules.** Settings > App rules: tap an app to go through Default, Priority, Silent, Ignored (`AppRules`, three sets in island.txt: `liveApps`, `silentApps`, `blocked`). Priority: pops up, ongoing notifications become live cards. Silent: never pops up, still counts and shows quiet chips. Ignored: nothing.
- **Wi-Fi, Bluetooth and headphones.** `ConnectivitySource` shows a 3.5 s pop-up when a Wi-Fi network, a Bluetooth audio device or a headset connects (needs only ACCESS_NETWORK_STATE; Bluetooth comes from the audio outputs, so a watch or keyboard is not seen). What is connected at start-up is ignored, and the same kind is announced at most every 20 s.
- **Camera.** `PrivacySource` shows a green dot chip while any app has a camera open. The microphone is not covered: Android gives no app a way to see another app record.
- **Clock timers, again.** A clock that reposts the time as text (no chronometer) is now a timer, and any package named like a clock app is treated as one. The Recent decisions list is 30 lines long and an identical line in a row is kept once.
- **Shizuku.** Optional, see `docs/SHIZUKU.md`.
- Unit tests: `NotifPolicyTest`, `MediaExpiryTest`, `ShizukuStatusTest` and the older ones: 74 in all.

## Not done yet

- Inline reply to messages, idle widgets (clock, date, battery), hiding the island in games and video, backup and restore of settings. Smart Island has all of these; the GPL-3.0 is accepted, so port from it.
- The microphone indicator (needs a system permission, or Shizuku and polling).
- The GPL-3.0 licence text file (`LICENSE`) is not in the repo yet: add it with GitHub's licence template, or push it with the next batch.
- Not yet checked on the phone: everything in v3 and v4.

## Checks on the phone

1. Grant notification access (Settings > Dynamic Island > Notification access), or use the Shizuku button.
2. Start a timer and a stopwatch in the Clock app. If nothing shows, open Settings > Dynamic Island > Recent decisions: the lines that start with `skip Clock` or `no text in Clock` say why.
3. Send yourself a message: no pop-up, the marker counts it. Mark the app Priority and send another: it pops up.
4. Start Gemini on a request and leave the app: a quiet chip with its icon appears.
5. Connect headphones or Bluetooth, switch Wi-Fi off and on: a short pop-up each. Open the camera: a green dot while it is open.
6. If the pill still sits off, open Settings > Edit position and size and drag it onto the camera; send the detection text if it is still wrong.
