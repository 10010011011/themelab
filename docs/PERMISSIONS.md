# Permissions

The list lives in `system/Permissions.kt` (`Perm`). The Permissions screen is drawn from it, with the reason, the state and one button for each.

## Given by the user

| Permission | How it is given | What needs it | Without it |
|---|---|---|---|
| Home app | Android's question | Being the home screen; apps' own shortcuts on long press | The start screen explains it |
| Notification access | System settings | Music, timers, calls, messages on the island; dots on icons; holding back notifications of paused apps | Those are missing; the music widget says so |
| Accessibility service | System settings | Drawing the island; locking on double tap; closing paused apps opened from elsewhere; a tap beside recent apps goes home | No island; a pause only holds inside ThemeLab |
| Run in the background | Android's question | Keeps battery saving from stopping the island | The island may vanish after a while |
| Nearby devices (`BLUETOOTH_CONNECT`) | Question in the app | Name and battery of Bluetooth devices | The island still shows connected audio outputs, without a battery reading |
| Calendar (`READ_CALENDAR`) | Question in the app | Next event under the clock, calendar widget, count-down | The calendar widget offers to turn it on |
| Phone calls (`ANSWER_PHONE_CALLS`) | Question in the app | Answering when the phone app's notification has no working button | The notification's own buttons are used |
| Timer notifications (`POST_NOTIFICATIONS`) | Question in the app (Android 13+) | High-priority notification with Stop button when Own timer finishes | Ringtone and vibration still fire when the timer finishes |
| Exact alarms (`SCHEDULE_EXACT_ALARM`) | System settings | Lets Own timer ring on time with the screen off | Falls back to `setAndAllowWhileIdle` (may ring slightly late in Doze) |
| Approximate location (`ACCESS_COARSE_LOCATION`) | Question in the app | Automatic local weather coordinates (optional; manual lat, lon works without it) | Enter coordinates manually or use Breezy Weather |
| Breezy Weather data (`org.breezyweather.READ_PROVIDER`) | Question in the app | Optional fallback weather read from the Breezy Weather app on the phone | Weather uses Open-Meteo or Google Weather API |
| Usage access | System settings | Today's screen time in the long-press menu | It is not shown |
| Widgets | Android's question, the first time one is added | Widgets of other apps | ThemeLab's own widgets still work |

A runtime permission that was refused twice is not asked for again by Android. ThemeLab notices that no question appeared and opens App info, where it can be switched on.

**Restricted settings.** On Android 13 and newer, apps that were not installed from a store may not have notification access or the accessibility service at first. Try to switch it on once, then App info -> three dots -> Allow restricted settings. The Permissions screen explains this when it applies.

**What the accessibility service reads.** Android grants "read the screen" to the whole service, so the system says it can. ThemeLab looks at which app is in front, and reads a layout only when that is the system's recent apps app, to find where no card or button is (`island/RecentsDismiss.kt`). The switch is under Dynamic Island.

## Given at install

`BIND_WALLPAPER` protects the optional wallpaper service so only Android can bind it. ThemeLab does not request that permission for itself. To use a gradient beyond the launcher, select one in Theme and icons and confirm it in the Android live wallpaper preview. No command silently changes the lock screen.

| Permission | Why |
|---|---|
| `INTERNET` | Weather data (Open-Meteo / optional Google Weather API) and optional HTML/JS Web Sandbox widget (offline by default; opt-in per widget). Notification and accessibility data never leave the device |
| `ACCESS_NETWORK_STATE` | To say that Wi-Fi connected |
| `VIBRATE` | Vibration alert when Own timer finishes |
| `EXPAND_STATUS_BAR` | Swipe down for notifications |
| `REQUEST_DELETE_PACKAGES` | Opens Android's uninstall question |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Opens the background question |
| `SET_WALLPAPER` | A theme's wallpaper, when the user applies it |
| `QUERY_ALL_PACKAGES` | A launcher lists every app, and widgets of apps without an icon. Google Play asks for a declaration for this one; launchers may have it |

## Left out on purpose

- Camera. The flashlight and the camera dot do not need it.
- Microphone. The dot comes from Android's list of recordings, which has no app names in it.
- Files. Backup, restore, wallpapers, HTML sandbox import, and Studio import and export use Android's picker. A Studio export includes a copy of the selected custom image if there is one. No other private file is exported.
- `USE_EXACT_ALARM`. Only optional user-granted `SCHEDULE_EXACT_ALARM` is used for Own timer; pauses still use inexact alarms.

## Rules for new features

1. Add the permission to `Perm` with a reason a user understands, and to this file.
2. Ask when the user switches on what needs it, never at start.
3. A feature that lacks its permission says so where it would be, with a way to turn it on.
