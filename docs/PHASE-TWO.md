# ThemeLab 0.4.0

## Try it

1. Choose ThemeLab as your Android home app. Long-press a blank area, open Home settings, then Theme and icons.
2. Swipe through Default, Material 3 Expressive, Liquid Glass, One UI 9.5, the One UI 10 concept, Focus, Nord, Bloom, Matcha, Dune, Nocturne and Paper. Tap Apply. Applying an optional widget arrangement reflows existing icons; it does not clear the layout. The device theme never selects an island theme.
3. In the same screen, tune light/dark/system appearance, accent, text, clock, dock, icon style, wallpaper and effects. Material You uses Android's palette. Photos and GIFs are selected with Android's document picker. They stay in private launcher storage unless you explicitly export a Studio design. No photo-library or network permission is needed.
4. Dynamic Island has its own style, accent, controls, size presets and camera guide. Choose Default, Material 3 Expressive, Liquid Glass, One UI, Focus or Aurora. Tap the sample to toggle the second activity. Glass can be applied to any style and is ignored while the alignment guide is on.
5. Turn on the island and grant accessibility access. Use notification access for the real player, timers, calls and Do Not Disturb. Nearby devices enables Bluetooth details if supplied by the hardware. Hidden system APIs may not expose a battery level on every phone.

## Widgets and wallpaper

- Long press home, select Widgets and look under ThemeLab. Quick actions gives one-tap access to flashlight, notification shade, lock and quick settings. Lock and some system panels may require accessibility access. Focus and Dune include this widget in their optional layouts.
- Use the Focus timer widget or the timer in Dynamic Island settings. Tap the duration to cycle through 5, 15, 25 and 45 minutes. Start, pause, resume and end the same session on the island or from home. A deadline based on elapsed time includes sleep. The timer is visual, not an alarm. It does not wake the device. The launcher restores unexpired sessions after a process restart on the same boot.
- Choose a digital, split, stacked, analog or serif clock and set the date and time format. If you select Theme, the active pack chooses the face.
- Choose Aurora, Sunset, Ink, Mint or Ember under Live gradients. Adjust accent, saturation and dimming; enable Drift to move the highlights with time and page changes. To use it as an Android wallpaper, choose Set as live wallpaper and confirm in the system picker. Lock-screen availability depends on the device. The renderer stops requesting frames while hidden and renders static designs without a continuous animation loop.

## Studio exchange

Save theme in the web studio saves a design locally. Use on Android, available in Save theme and My themes, exports `themelab-studio-v1` JSON. Copy this file to the phone, then choose **Import Studio theme** in Theme and icons. To send a design back, choose **Export Studio theme** on Android and **My themes > Import theme** in the editor. This is a partial settings import, not an installation or a full launcher backup. Nothing is uploaded. A custom photo/GIF is included in the exported file; the Android system wallpaper is never read or copied.

- `device` contains the base ID, icon shape and style, icon and clock scales, clock face, time format, date style, weight, text, colours, dock opacity and wallpaper settings. The twelve base IDs also identify their wallpapers. `orbit`, `cove` and `dusk` are extra wallpapers, `gradient:<aurora|sunset|ink|mint|ember>` selects a reactive gradient, and `custom` requires an embedded image data URL in top-level `image`.
- `island` contains independent theme, accent, finish, display filters and geometry, `alertMs` (1500-8000), `bubbleSide` (`AUTO`, `LEFT`, `RIGHT`) and `mediaArt`. Only known preference keys are read. Imports cannot enable accessibility, enable the island, change app lists or enable Recents overlays. Check position against the real camera in the phone editor.
- The document limit is 17 MiB. A custom wallpaper is limited to 12 MiB and 48 megapixels, verified with ImageDecoder and downsampled. Animation stops when the launcher is hidden. Home backups record a local wallpaper identifier, not a copy of its bytes. Keep the original or the Studio JSON to move it to another phone.
- Android controls the secure lock screen, other apps, the notification shade and system settings. The lock screen, weather data, app contents and sample events in the browser are previews, not system replacements. The launcher styles its own home, drawer, widgets, settings, menus and overlay. System wallpaper installation is a separate, explicit action for built-in static images.

## What to check on hardware

- Connect earbuds before and after enabling the service. A normal connection alert becomes a persistent battery ring (or an on indicator). Disconnect, then reconnect. Check Hide lasts until disconnection. Airplane, saver and DND are active until turned off. A short alert should not interrupt an expanded reply or change cards under the finger.
- Enable a timer plus a player. The main camera pill and detached circle have separate taps. Swipe between expanded activities. A known incoming caller should use their notification image or an initial.
- On a compatible API 33+ rear camera with multiple torch levels, open the flashlight and drag or tap the slider. The readback is the nearest hardware step. Other phones show a simple on/off control. Test ringer mode changes and unlocking without duplicate alerts.
- Recents tap-to-home is opt-in and requires ThemeLab as the home app. Check task taps, swipe-away, the system navigation area, clear-all, notification shade, home settings, rotation and screen-off on each OEM. Unsupported layouts should not receive overlays.
- Test Android's wallpaper picker, screen-off and power-saving behaviour, the session timer after sleep, and the hardware actions in the Quick actions widget.

## Design references

These are original interpretations, not OEM releases. The One UI 10 concept is not a verified specification.

- [Google Design: expressive design research](https://design.google/library/expressive-material-design-google-research), [Compose MotionScheme](https://developer.android.com/reference/kotlin/androidx/compose/material3/MotionScheme): visual hierarchy, tonal containment, connected shapes, variable emphasis and separate spatial/effect springs.
- [Apple: Live Activities](https://developer.apple.com/design/human-interface-guidelines/live-activities), [Live Activities essentials](https://developer.apple.com/videos/play/wwdc2026/223/), [Liquid Glass refinements](https://developer.apple.com/videos/play/wwdc2026/251/): compact and detached states, controls layered over content and a specular edge. The overlay uses gradients instead of recording the display.
- [Samsung: basic layout](https://developer.samsung.com/one-ui/layout/basic.html), [One UI design guidelines](https://design.samsung.com/global/contents/one-ui/download/oneui_design_guide_eng.pdf), [One UI 9.5 preview](https://www.sammyfans.com/2026/11/19/samsung-one-ui-9-5-lock-screen-now-brief-wallpaper-blend/) and [One UI 10 concept reporting](https://www.sammobile.com/news/samsung-one-ui-10-everything-to-know/): viewing and interaction areas, rounded focus blocks, ambient colouring and fluid surfaces.
- [CameraManager torch levels](https://developer.android.com/reference/kotlin/android/hardware/camera2/CameraManager.html) and [ImageDecoder](https://developer.android.com/reference/android/graphics/ImageDecoder).