# ThemeLab

An Android home-screen launcher (Android 12+) that replaces the stock launcher and applies a whole look: themes, native widgets, Dynamic Island, air gestures, timed tasks and an offline web space.

## ADR-0003: write our own launcher

Status: Accepted. Date: 2026-12-11. Decider: Arav. Replaces the Lawnchair and ColorBlendr-as-base plans.

Context (user reports): the first ThemeLab attempt and Lawnchair stayed inside their own app while the Moto launcher kept running the home screen. Nothing Launcher replaces the home screen but hit "not responding" on the phone. ColorBlendr changes system colors only and has no home screen.

Decision: a fresh Kotlin + Compose launcher, minSdk 31, that asks for Android's HOME role on first run. Opened before it holds the role, it shows an onboarding screen instead of acting like a normal app.

| Option | License | Verdict |
|---|---|---|
| Own launcher | ours | Chosen: no inherited bugs, light enough to avoid ANRs |
| Lawnchair 16-dev | Apache-2.0 | Heavy; stayed inside its app on the phone. Read for HOME activity flags only |
| ColorBlendr | GPL-3.0 | System colors only. Kept as an optional companion (github.com/10010011011/ColorBlendr) |
| Nothing Launcher | Proprietary | Not forkable; ANR on the phone |

Risks:

- Gesture navigation with third-party launchers is flaky on some phones. It worked on the target phone with stage A.
- Android 13+ may need "Allow restricted settings" before accessibility services work on sideloaded apps (island, gestures).
- The side-tray edge handle sits where the system back gesture lives. Tap it, or swipe from just inside the edge.

## Dynamic Island (stage F)

- Drawn by an accessibility overlay (TYPE_ACCESSIBILITY_OVERLAY). No overlay permission. The service cannot read screen content (canRetrieveWindowContent=false).
- Pure logic in `island/`, with JVM tests: `IslandGeometry` (camera clearance), `IslandPresenter` (what is shown and the window size), `IslandStack` (priority and slots).
- The camera hole is read from WindowMetrics. If Android reports none, the pill sits at the top centre. The settings screen shows what was detected and has position, offset, clearance and size controls.
- F1 (built): pill around the camera. Tap opens the active app; long-press or swipe down expands; swipe up or sideways hides to a dot; tap the dot to bring it back. Two activities sit side by side, more show as a count. Charging, battery-low, silent and vibrate alerts. A timer and music demo.
- F2 (next): notification access for real calls, music with transport controls (MediaSession), and ongoing notifications (timers, navigation, rides, deliveries) as the Android version of Live Activities.
- F3: flashlight state; camera and microphone privacy dots (CameraManager and AudioManager callbacks).
- Not possible from an app: the lock screen, Face ID and payment animations, satellite SOS, the system status bar.
- Emulator: enabling Android's emulated cutout overlay (`cmd overlay enable ...hole`) crashed SystemUI's ScreenDecorations in a loop on API 31 (CI run 10). CI never enables it, so the pill is tested without a hole; the hole path is covered by the JVM tests.
- References (licences checked before reading): hrxhit/Dynamic-Island (MIT) and Droidbubble (MIT), for the overlay window and lifecycle setup. The code here is written fresh. Material You Dynamic Island has no licence and was not used.

## Stages

| # | Stage | Status |
|---|---|---|
| A | Real home: HOME role, onboarding, big clock, dock, app drawer, search | done, works on the phone |
| B | Home editing: pages, drag and drop, add from drawer, grid size, labels, drawer styles, persistence | done, emulator-verified |
| F | Dynamic Island | F1 under test; F2 and F3 next |
| E | Timed tasks: plain tasks and timed tasks (play/pause only, 05:00 reset, week to year history), own timer | next |
| C | Theme packs: JSON packs, first pack Mono (embossed monochrome icons), wallpaper apply | |
| D | Native widgets: tasks, weather, calendar, music drawn by the launcher and pre-placed by the theme | |
| G | Air gestures: Jarvis-Air classifier, double volume-press trigger, 5 s camera window | |
| H | Web space: zero-permission sandboxed WebView, offline CDN cache | |
| I | System colors (optional): ColorBlendr companion via Shizuku | |

## Code map

- `logic/`: pure Kotlin with JVM tests. `AppSearch`, `HomeLayout` (grid rules), `HomeCodec`, `HomeModel`.
- `island/`: pure island logic (`IslandGeometry`, `IslandPresenter`, `IslandStack`, `IslandModel`, codec) and Android parts (`IslandWindowController`, `IslandOverlay`, `IslandHub`, `IslandSources`, `IslandAccessibilityService`).
- `data/`: `AppRepository` (apps, dock, package changes), `HomeStore` (layout and settings, file `home.txt`).
- `ui/`: `HomeRoot` (overlays, pager, drawers), `Workspace`, `AppDrawer` and `SideTray`, `Overlays` (menus, home settings), `IslandSettingsScreen`, `NativeWidgets`.
- `ci/`: `smoke.sh` (emulator, release APK), `drive.py` (home editing), `drive_island.py` (island), `verify_signer.py`.

## Verification (every push to main)

1. JVM unit tests, debug and release APKs.
2. APK signers must equal the stable key, so updates install over each other.
3. Android 12 emulator, release APK: onboarding, HOME role, home, drawer, search; then the island driver (pill, expand, collapse, hide, restore, charging) and the home-editing driver. No crash or ANR in logcat.
4. Releases -> `latest`: APKs, screenshots, `drive-island.txt`, `drive.txt`, `island-log.txt`, `errors.txt`, `verdict.txt`. Releases -> `ci-status`: the newest result, with compile errors or crash lines if any.

## Rules

1. Work on `main`; every push builds. `latest` is the last green APK.
2. Logic that can be pure goes in `logic/` or `island/`, with JVM tests.
3. Never block the main thread (ANR): load in the background, keep composition cheap.
4. UI changes are checked against the CI screenshots.
5. `ci/themelab.p12.b64` is a public debug key, not a secret.
