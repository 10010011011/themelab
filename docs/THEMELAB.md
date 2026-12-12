# ThemeLab

An Android home-screen launcher (Android 12+) that replaces the stock launcher and applies a whole look: themes, native widgets, Dynamic Island, air gestures, timed tasks, offline web space.

## ADR-0003: write our own launcher

Status: Accepted. Date: 2026-12-11. Decider: Arav. Replaces the Lawnchair plan and the ColorBlendr plan.

Context (user reports): the first ThemeLab attempt and Lawnchair stayed inside their own app while the Moto launcher kept running the home screen. Nothing Launcher replaces the home screen but hit "not responding" on the phone. ColorBlendr changes system colors only and has no home screen.

Decision: a fresh Kotlin + Compose launcher, minSdk 31, that asks for Android's HOME role on first run. Opened before it holds the role, it shows an onboarding screen instead of acting like a normal app.

| Option | License | Verdict |
|---|---|---|
| Own launcher | ours | Chosen: no inherited bugs, light enough to avoid ANRs |
| Lawnchair 16-dev | Apache-2.0 | Heavy; stayed inside its app on the phone. Read for details only (HOME activity flags, wallpaper theme) |
| ColorBlendr | GPL-3.0 | System colors only. Fork kept as an optional companion (github.com/10010011011/ColorBlendr) |
| Nothing Launcher | Proprietary | Not forkable; ANR on the phone |

Risks:

- Gesture navigation with third-party launchers is reported as flaky or disabled on some phones (Xiaomi; an older Motorola thread). Recents stay with the OEM. Test on the target phone early.
- Android 13+ may need extra steps for accessibility services on sideloaded apps (island, gestures).

## Verification (every push to main)

1. JVM unit tests, debug APK.
2. APK signer must equal the stable key, so updates install over each other.
3. Android 12 emulator: opened as an app it shows onboarding; after the HOME role is set and Home is pressed it shows the home screen; swipe up opens the drawer; Home closes it; no crash or ANR in logcat.
4. Screenshots and verdict are attached to Releases -> `latest`. The newest result, with compile errors if any, is Releases -> `ci-status`.

## Stages

| # | Stage | Notes |
|---|---|---|
| A | Real home | HOME role, onboarding, big clock, dock, app drawer + search |
| B | Home editing | drag-and-drop icons, pages, folders, grid size; drawer styles: swipe-up, side slide tray, no drawer |
| C | Theme packs | JSON packs, first pack Mono (embossed monochrome icons), wallpaper apply |
| D | Native widgets | clock, tasks, weather, calendar, music drawn by the launcher, pre-placed by the theme; optional hosted widgets |
| E | Timed tasks + timer | play/pause only, 05:00 reset, week to year history, JVM tests |
| F | Dynamic Island | accessibility overlay centered on the camera cutout (reference: Droidbubble, MIT) |
| G | Air gestures | Jarvis-Air classifier, double volume-press trigger, 5 s camera window |
| H | Web space | zero-permission sandboxed WebView, offline CDN cache |
| I | System colors (optional) | companion ColorBlendr fork via Shizuku |

## Rules

1. Work on `main`; every push builds. `latest` is the last green APK.
2. Logic that can be pure goes in `logic/` with JVM tests.
3. Never block the main thread (ANR): load in the background, keep composition cheap.
4. UI changes are checked against the CI screenshots.
5. `ci/themelab.p12.b64` is a public debug key, not a secret.
