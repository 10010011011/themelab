# Island v2 (placement, design, real sources)

The result of each push is in the ci-status release. This note says what the series of commits is meant to do, so a later session can check it.

## What changed

- **Placement.** Some phones report the punch-hole as a rectangle that starts at the top edge and is taller than wide (the hole plus the margin above it). The pill was centred on that rectangle, which put it too high. `CutoutShape.hole` now takes the square at the bottom of such a rectangle. A setting (Camera shape: Smart / As reported) turns the correction off. The pill is always centred on the hole; when it would reach above the screen it gets shorter instead of moving down. Offsets saved by older builds are reset once (`layoutRev=2` in island.txt).
- **Placement guide.** Settings > Camera position > Guide on shows a light grey pill, so the black camera hole is visible inside it and can be centred with the offsets. The detection text now lists the reported rectangle, the corrected one and the status bar height.
- **Design.** Sizes follow Apple's Live Activities guidance (card 11 dp from each side, compact pill about 30-37 dp, content snug against the camera). Spring morph between states, content fades in after the shape. Cards per kind: music (art, title, seek bar, controls), timer (big clock, buttons), call (Answer and Decline), live and navigation (icon, text, progress, buttons), message peek (avatar, name, two lines). Tap outside collapses an open card.
- **Real sources.** `IslandNotificationListener` turns notifications into activities. `NotifClassifier` (pure Kotlin, unit tested) holds every rule: clock-app timers and stopwatches (chronometer notifications), calls (CallStyle and button names), navigation, ongoing live updates, messages (MessagingStyle), downloads (off by default), other notifications (off by default). `MediaSource` follows every media session, so music from any app shows with art, progress and controls.
- **Control.** Settings has switches per kind, a notification-access row, per-app rules (default, live, blocked), a preview row (message, call, timer, navigation) and a list of the last decisions, so a missing message can be explained.

## Decisions

- Timers draw their own clock from the notification's chronometer base, so a running timer needs no update per second.
- Messages peek only when new (under 15 s old), not silenced by Do Not Disturb, importance default or higher. Unchanged reposts are not shown twice.
- Downloads and uploads are off by default: they run for a long time and would hold the island.
- Dynamic content is never read from the screen. Only notification data and media sessions are used.

## References and licences

- ajitpal/dynamic-island-android (MIT): ideas for notification categories. Code here is written fresh.
- agupta07505/SmartIsland (GPL-3.0): feature list from its README only. No code was read or copied; copying would put ThemeLab under the GPL.
- Apple Human Interface Guidelines, Live Activities: sizes and behaviour.

## Not done yet

- Inline reply to messages, idle widgets (clock, date, battery), more system events (Wi-Fi, Bluetooth, headphones), hiding the island in games and video, backup and restore of settings.

## Checks on the phone

1. Grant notification access (Settings > Dynamic Island > Notification access).
2. Start a timer and a stopwatch in the Clock app.
3. Send yourself a message.
4. Play music in another app.
5. If the pill still sits off, turn the placement guide on and use the offsets; send the detection text if it is still wrong.
