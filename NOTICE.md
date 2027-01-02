# Notices

ThemeLab is free software under the GNU General Public License, version 3 (https://www.gnu.org/licenses/gpl-3.0.html).

## Smart Island

Parts of the island's camera reading are derived from Smart Island (https://github.com/agupta07505/SmartIsland), copyright Animesh Gupta, licensed under the GNU GPL v3. Its notice is kept at the top of each derived file:

> Smart Island (2026) © Animesh Gupta — github.com/agupta07505. Licensed under the GNU GPL v3 License. Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5

Derived files, both changed for ThemeLab (the changes are described in each file header):

- `app/src/main/java/app/themelab/launcher/island/CutoutPick.kt`, from Smart Island's `util/CutoutPick.kt`
- `app/src/main/java/app/themelab/launcher/island/CutoutReader.kt`, from `detect()` in Smart Island's `util/CameraCutoutDetector.kt`

Smart Island bundles fonts under the SIL Open Font License; ThemeLab uses none of them.

## Other references

ThemeLab's other island code is written fresh. Ideas, not code, came from ajitpal/dynamic-island-android (MIT), hrxhit/Dynamic-Island (MIT), Droidbubble (MIT) and Apple's Human Interface Guidelines for Live Activities.

## Icons

The icons of the menus and settings (`ui/UiIcons.kt`), and the phone and bell pictures of the island (`island/GlyphIcon.kt`), are Material Icons by Google, licensed under the Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0). They are copied as path data; no icon library is bundled.

## Google overlay interface

`app/src/main/aidl/com/google/android/libraries/launcherclient/` comes from Lawnchair (https://github.com/LawnchairLauncher/lawnchair), Apache License 2.0.

## Fonts

The Launchpad theme ships Oxanium (Copyright 2019 The Oxanium Project Authors, https://github.com/sevmeyer/oxanium), licensed under the SIL Open Font License 1.1; the licence lies beside the font in `app/src/main/assets/themes/launchpad/OFL.txt`.

The Freefall theme ships Sora (Copyright 2019 The Sora Project Authors, https://github.com/sora-xor/sora-font), under the same licence; see `app/src/main/assets/themes/freefall/OFL.txt`.

The Manga Panels theme ships Bangers (Copyright 2010 The Bangers Project Authors) and Comic Neue (Copyright 2014 The Comic Neue Project Authors), under the same licence; see `OFL.txt` and `OFL-ComicNeue.txt` in `app/src/main/assets/themes/manga/`.
