# Agent instructions

Read `docs/THEMELAB.md` first (goal, decisions, stages, code map, rules). `docs/PHASE-ONE.md` says what still needs a phone.

Verify in two steps:

1. Here, when Java 21 and Gradle 9.6.1 can be had: `gradle :app:testDebugUnitTest :app:lintDebug`. The UI tests drive the real home screen, and `app/build/shots` holds a picture of every screen. Look at the pictures after a UI change.
2. In CI: push to `main`, then read Releases -> `ci-status` (result, compile errors, failed checks) and Releases -> `latest` (last green APK, `screens.zip`, emulator screenshots).

A drag, a drop or a layout rule that changes needs a test in `HomeDragTest`, `HomeOpsTest` or `DragMathTest`.
