# ThemeLab

An Android home-screen launcher (Android 12+) that replaces the stock launcher and applies a whole look: themes, native widgets, Dynamic Island, air gestures, timed tasks and an offline web space.

## Decisions

### ADR-0003: write our own launcher

Status: Accepted. Date: 2026-12-11. Decider: Arav. Replaces the Lawnchair and ColorBlendr-as-base plans.

Context (user reports): the first ThemeLab attempt and Lawnchair stayed inside their own app while the Moto launcher kept running the home screen. Nothing Launcher replaces the home screen but hit "not responding" on the phone. ColorBlendr changes system colors only and has no home screen.

Decision: a fresh Kotlin + Compose launcher, minSdk 31, that asks for Android's HOME role on first run. Opened before it holds the role, it shows an onboarding screen instead of acting like a normal app.

| Option | License | Verdict |
|---|---|---|
| Own launcher | ours | Chosen: no inherited bugs, light enough to avoid ANRs |
| Lawnchair 16-dev | Apache-2.0 | Heavy; stayed inside its app on the phone. Read for HOME activity flags only |
| ColorBlendr | GPL-3.0 | System colors only. Kept as an optional companion (github.com/10010011011/ColorBlendr) |
| Nothing Launcher | Proprietary | Not forkable; ANR on the phone |

### ADR-0004: one owner for the drag

Status: Accepted, with 0.2.0. A drag is followed by one handler on the outermost box of the home screen; items only report the long press. A gesture that belongs to an item ends when the pager disposes the item's page, and that was the bug. Details in `PHASE-ONE.md`.

### ADR-0005: a pause works without Shizuku

Status: Accepted, with 0.2.0. Android can suspend an app only for the shell, so only Shizuku could set that and only Shizuku could lift it. The default pause is therefore enforced by ThemeLab's own services, and the suspension is a separate switch.

### ADR-0006: scoped internet permission (amended)

Status: Amended on 2027-01-02 by explicit user request. `android.permission.INTERNET` is now enabled strictly for weather fetching (Open-Meteo default, optional user-supplied Google Weather API key, Breezy Weather fallback) and the isolated HTML/JS Web Sandbox widget (which exposes no JS bridge or file/content access and includes an offline toggle). Notification and accessibility data never leave the device.

### Risks

- Gesture navigation with third-party launchers is flaky on some phones. It worked on the target phone with stage A.
- Android 13+ may need "Allow restricted settings" before accessibility services and notification access work on sideloaded apps. The Permissions screen explains it.
- The side-tray edge handle sits where the system back gesture lives. Tap it, or swipe from just inside the edge.

## Stages

| # | Stage | Status |
|---|---|---|
| A | Real home: HOME role, onboarding, big clock, dock, app drawer, search | done |
| B | Home editing: pages, drag and drop, folders, dock, grid, drawer styles, undo, backup | done in 0.2.0 |
| F | Dynamic Island: overlay, real sources, reply, privacy dots, phone events | done in 0.2.0; checks on the phone in `PHASE-ONE.md` |
| D | Widgets: every app's widgets, and native clock, calendar, music, battery, search | done in 0.2.0. Tasks come with stage E; weather needs internet, so it stays with weather apps |
| C | Theme packs | the engine and the format are done; the designs are phase two (`THEMES.md`). First pack planned: Mono (embossed monochrome icons) |
| E | Timed tasks: plain tasks and timed tasks (play/pause only, 05:00 reset, week to year history), own timer | not started |
| G | Air gestures: Jarvis-Air classifier, double volume-press trigger, 5 s camera window | not started |
| H | Web space: zero-permission sandboxed WebView, offline CDN cache | not started |
| I | System colors (optional): ColorBlendr companion via Shizuku | not started |

## Code map

- `Lab.kt`: the long-lived parts, shared by the home screen, the island service and the notification listener.
- `logic/`: pure Kotlin with JVM tests. `HomeLayout` (grid, making room), `HomeOps` (what a drop does, folders, keeping icons of updated apps), `DragMath` (what is under the finger, widget sizes), `HomeCodec`, `AppBooks` (pauses, launch counts, shortcut choice), `AppSearch`.
- `data/`: `AppRepository` (apps of all profiles, icons), `HomeStore` (layout, file `home.txt`), `ShortcutRepository`, `PauseManager`, `PhoneFacts` (calendar, screen time), `Backup`.
- `widgets/`: `WidgetController` (the widget host), `WidgetFlow` (permission and setup of a new widget).
- `theme/`: `ThemeSpec` (a theme, reading `theme.json`), `ThemeRepository` (packs in the assets), `IconFactory` (shapes, one-colour icons, icon packs).
- `system/`: `Permissions`, `SystemActions` (shade, lock, uninstall, flashlight), `ShizukuBridge` and `ShizukuStatus` (the only commands that are sent).
- `ui/`: `HomeRoot` (puts the home screen together), `Workspace` (pages, dock), `DragController`, `Items`, `Overlays` (menus, dialogs), `HomeMenus` (what a long press offers), `FolderView`, `WidgetPicker`, `AppDrawer`, `NativeWidgets`, `Theme` (tokens), `SettingsKit` (parts of settings screens), `HomeSettings`, `PermissionScreen`, `IslandSettingsScreen`, `Expressive` (Material 3 Expressive motion, toolbar, shape morphing).
- `island/`: pure logic (`IslandGeometry`, `IslandPresenter`, `IslandStack`, `IslandModel`, `NotifClassifier`, codec) and Android parts (`IslandWindowController`, `IslandOverlay`, `IslandHub`, the sources, `IslandAccessibilityService`, `IslandNotificationListener`).
- `ci/`: `smoke.sh` (emulator, release APK), `drive.py` (home editing), `drive_island.py` (island), `verify_signer.py`.

## Verification (every push to main)

1. Unit tests, UI tests (`ui/HomeDragTest`: a finger on the real home screen), lint, debug and release APKs. `ui/ScreensTest` saves a picture of every screen.
2. APK signers must equal the stable key, so updates install over each other. The APK must not have the internet permission.
3. Android 12 emulator, release APK: onboarding, HOME role, home, drawer, search; then the island driver and the home-editing driver. No crash or ANR in logcat.
4. Releases -> `latest`: APKs, `screens.zip`, emulator screenshots, logs, `verdict.txt`. Releases -> `ci-status`: the newest result, with compile errors, failed checks or crash lines if any.

Emulator: enabling Android's emulated cutout overlay (`cmd overlay enable ...hole`) crashed SystemUI in a loop on API 31. CI never enables it, so the pill is tested without a hole; the hole path is covered by the JVM tests.

## Rules

1. Work on `main`; every push builds. `latest` is the last green APK.
2. Logic that can be pure goes in `logic/` or `island/`, with JVM tests.
3. Never block the main thread (ANR): load in the background, keep composition cheap.
4. Screens take colours, corners and fonts from `LocalLab.current`, never their own.
5. A new permission goes into `Perm` and `docs/PERMISSIONS.md`, and is asked for when it is needed.
6. UI changes are checked against the pictures of `ScreensTest`.
7. `ci/themelab.p12.b64` is a public debug key, not a secret.
