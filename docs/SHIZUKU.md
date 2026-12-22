# Shizuku (optional)

Shizuku lets an app run commands with shell (adb) rights once the user has started it, by wireless debugging or root. ThemeLab uses it to save steps and for one thing Android gives no other way to do. Everything else works without it.

| With Shizuku | Without it |
|---|---|
| All permissions in one step (Home settings > Permissions > Allow everything above) | Each is switched on by hand from the same screen |
| "Allow restricted settings" is done along the way (Android 13+) | App info > three dots > Allow restricted settings |
| Widgets are added without Android's question | Android asks the first time |
| Strict pause: Android itself refuses to open the app | The pause is held by ThemeLab's services |
| The end of a clock timer that the notification does not tell | The timer shows without its time |
| Lock and notification shade as a fallback | The accessibility service does both |

## How it is built

- `system/ShizukuStatus.kt`: the state, and `ShizukuCommands`, the complete list of commands. Each is a fixed list of arguments; no shell reads them. The only outside text that gets in is a package name, and only when it is a valid one (`AppBooksTest` tries to break that).
- `system/ShizukuBridge.kt`: the link. `run` waits and must not be called on the main thread; `async` reports back on it.
- `newProcess` is private in the Shizuku API since version 13 and is reached by name, as other Shizuku apps do. `proguard-rules.pro` keeps the name.

## Strict pause

`pm suspend` holds an app until `pm unsuspend`, across restarts, and only the shell may call it. So:

- It is off until the user switches it on, and the switch says that Shizuku is also needed to lift it.
- `PauseBook.suspended` remembers what is held. It is not forgotten when the pause ends.
- Whenever Shizuku comes back, everything whose pause is over is released.

If ThemeLab is removed while an app is held: `adb shell pm unsuspend <package>`.

## Adding a command

Add a function to `ShizukuCommands` and a test. Never put text from a user or another app into a command without a check like `pkg()`. Say on the Permissions screen what it is for, and make sure there is a way without it.
