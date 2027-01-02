# Adding a theme

A theme is a folder in `app/src/main/assets/themes`. No code changes, and nothing has to be registered.

```
app/src/main/assets/themes/
  mono/
    theme.json        required
    wallpaper.jpg     optional
    preview.jpg       optional, shown in the theme list
    font.ttf          optional
```

1. Copy `docs/theme-template` to `app/src/main/assets/themes/<id>` and change the `id` in `theme.json`.
2. Change what you want. Leave out what you do not: it keeps the value of the Stock look.
3. Run the tests. `ThemeJsonTest` reads every pack and names what is wrong. `ScreensTest` saves pictures of every screen in `app/build/shots`.
4. Push. The theme is under Home settings -> Theme and icons.

A mistake in one value never breaks the app: that value keeps its default, and the message shows on the theme screen.

## theme.json

Colours are `#RRGGBB` or `#AARRGGBB` (the first two digits are the opacity). Corners are in dp, 0 to 60.

| Part | Keys |
|---|---|
| top level | `schema` (1), `id` (lower-case letters, digits, `-`, `_`), `name`, `author`, `about`, `wallpaper`, `preview` |
| `colors` | `accent` (a colour, or `"wallpaper"` for Material You), `onAccent`, `sheet`, `card`, `cardHigh`, `text`, `textDim`, `homeText`, `dock`, `folder`, `scrim`, `good`, `warn`, `danger`, `border` (a ruled edge on cards, dock and menus; left out draws none) |
| `shapes` | `card`, `chip`, `menu`, `folder`, `dock`, `widget`, `gap` (0 to 12, space around a widget inside its cells; 6 if left out) |
| `icons` | `shape`: `system`, `circle`, `squircle`, `rounded`, `square`, `teardrop`, `cookie`, `clover`, `flower`, `sunny`. `look`: `original`, `mono`, `glass`, `plate` (the glyph in its own colour on a dark disc), `ink` (black and white with an inked outline). `fg` and `bg` for the one-colour and disc looks |
| `type` | `font` (a file in the pack), `clockWeight` (100 to 900), `monospace` (the phone's fixed-width face) |
| `island` | Legacy fields still parsed for compatibility. The live island uses independent settings, not the device pack. |
| `orbit` | Gathers the home icons round a picture's subject: `aspect` (width over height), `focus` [x, y], `hero` [x, y, ...] and `walls` [[x, y, ...]], all as fractions of the picture. Widgets keep the first page; ordinary pages of the icons follow |
| `texture` | A picture in the pack, tiled pixel for pixel over the whole home screen, whatever the wallpaper: paper grain |
| `home` | `cols` (3 to 6), `rows` (3 to 16), `dock` (up to 8 icons; 0 goes by the columns), `labels`, `items` |

`sheet` is behind full-screen pages and the drawer, `card` behind groups and menus, `cardHigh` behind buttons on a card. `homeText` is the text on the wallpaper.

`home.items` places widgets: `kind` is `widget` (`clock`, `agenda`, `music`, `battery`, `search`, `brief`, `controls`, `session`, `sky`, `daycard`, `fetch`, `command`, `console`, `signal`, `board`, `stackclock`, `air`, `tether`, `nextup`, `player`, `mclock`, `mweather`, `mpower`, `mnext`, `mbgm`) or `appwidget` with the component of another app's widget in `ref`. An app widget shows as a frame that is set up with one tap, because Android does not let a launcher bind widgets unseen.

Applying a theme never removes icons. The look is always taken over; the wallpaper and the widgets are separate choices.

## When a theme needs something new

| To add | Change |
|---|---|
| A colour or corner | A field in `ThemeColors` or `ThemeShapes`, one line in `ThemeJson.parse` (`theme/ThemeSpec.kt`), one in `LabTokens` (`ui/Theme.kt`) |
| An icon style (embossed, outlined) | A value in `IconLook`, and how it is drawn in `theme/IconFactory.kt` |
| A widget | An entry in `NativeWidgets.all` and its drawing in `ui/NativeWidgets.kt` |

Screens take every colour, corner and font from `LocalLab.current`. Keep it that way: a colour written into a screen is one that no theme can reach. The island's camera pill should stay black or very dark, or the camera hole shows.
