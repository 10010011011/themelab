# Shizuku (optional)

Shizuku is a separate app that, once started (wireless debugging or root), lets other apps run commands with shell (adb) rights. ThemeLab has a basic link to it. Nothing in ThemeLab needs it.

## What is in

- Dependencies: `dev.rikka.shizuku:api` and `:provider`, 13.1.5 (`gradle/libs.versions.toml`).
- `ShizukuProvider` in the manifest (Shizuku hands its binder to the app through it), and a `<queries>` entry for `moe.shizuku.privileged.api` so the app can tell whether Shizuku is installed.
- `system/ShizukuStatus.kt` (pure, tested): the six states (not installed, not running, too old, needs permission, denied, ready) and `ShizukuCommands`, the only commands ThemeLab sends.
- `system/ShizukuBridge.kt`: the state as a flow, the permission request, opening Shizuku (or its download page), `run(args)` for one command, and `enableIsland`.
- Settings > Dynamic Island > Shizuku: shows the state and the next step. When ready, one button switches on the island's accessibility service and notification access (`settings put secure enabled_accessibility_services`, `cmd notification allow_listener`), the two steps otherwise done by hand.

## Rules

- Only fixed argument lists from `ShizukuCommands` are run, with no shell and no text from users or other apps in them.
- `Shizuku.newProcess` is private since API 13, so `ShizukuBridge` reaches it by reflection, as other Shizuku apps do. `proguard-rules.pro` keeps `rikka.shizuku.**` for that. A later step can move to a Shizuku UserService.
- Add a command for a new feature in `ShizukuCommands` with a test, then call `ShizukuBridge.run` from a background thread.

## For themes later

The same channel can run `cmd overlay` (theme overlays), `settings put system font_scale` and similar. Whether a given command works depends on the Android version and the phone maker; try it with `run` first and read the result text.

## Not verified

The build compiles and the pure parts are tested (`ShizukuStatusTest`). The link itself, the reflection call and the two commands have not been tried on the phone.
