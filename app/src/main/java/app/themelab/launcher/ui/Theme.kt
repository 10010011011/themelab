package app.themelab.launcher.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import app.themelab.launcher.logic.Appearance
import app.themelab.launcher.logic.ClockFace
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeInk
import app.themelab.launcher.theme.ThemeSpec

/**
 * What the screens draw with. Every colour, corner and font comes from here and from nowhere else, so a theme pack
 * changes the whole launcher without touching a screen.
 */
@Immutable
class LabTokens(spec: ThemeSpec, val accent: Color, val onAccent: Color, val font: FontFamily,
                wallpaper: Surfaces? = null, config: HomeConfig = HomeConfig(), val dark: Boolean = true) {
    val expressive = spec.id == "expressive"
    val oneUi = spec.id == "one95" || spec.id == "one10"
    val glass = spec.id in setOf("liquid", "one10", "nord", "nocturne", "bloom")
    /** A display face with wide spacing and almost no weight, on flat surfaces with sharp corners. */
    val focus = spec.id == "focus"
    val clockFace = config.clockFace.resolved(spec.id)
    val name = spec.name
    /** Ruled windows: square cards, solid system bars, a tight dock and a command bar under it. */
    val framed = spec.id == "window"
    val border = Color(spec.colors.border)
    val gap = spec.shapes.gap.dp
    val skyPlace = config.skyPlace
    val fetchName = config.fetchName
    val commandMode = config.commandMode
    /** The Launchpad home: a header bar, no dock and no status bar. */
    val pad = spec.id == "launchpad"
    val pack = spec
    val reminders = config.reminders
    val osName = config.osName
    val chipApp = config.chipApp
    val orbit = spec.orbit
    /** The user's manga pages turn behind the home screen, and names sit in lettering boxes. */
    val manga = spec.id == "manga"
    val alignClock = spec.id == "paper" || spec.id == "dune" || spec.id == "matcha" ||
        clockFace == ClockFace.SERIF || clockFace == ClockFace.DIAL || clockFace == ClockFace.SPLIT || glass
    val timeFormat = config.timeFormat
    val dateStyle = config.dateStyle
    private val custom = config.accent != 0
    private fun surface(original: Color, amount: Float): Color = if (!custom) original else
        lerp(original, accent, amount).copy(alpha = original.alpha)
    val sheet = if (dark) surface(wallpaper?.sheet ?: Color(spec.colors.sheet), .07f) else
        lerp(Color.White, accent, .07f).copy(alpha = if (glass) .93f else .99f)
    val card = if (dark) surface(wallpaper?.card ?: Color(spec.colors.card), .1f) else Color.White.copy(alpha = if (glass) .86f else 1f)
    val cardHigh = if (dark) surface(wallpaper?.cardHigh ?: Color(spec.colors.cardHigh), .18f) else lerp(Color.White, accent, .14f)
    val text = if (dark) wallpaper?.text ?: Color(spec.colors.text) else Color(0xFF1A1921)
    val textDim = if (dark) wallpaper?.textDim ?: Color(spec.colors.textDim) else Color(0xFF55515D)
    val homeText = when (config.ink) {
        HomeInk.LIGHT -> Color.White
        HomeInk.DARK -> Color(0xFF19151D)
        HomeInk.AUTO -> when {
            config.wallpaperDim >= 42 -> Color.White
            config.wallpaper == "one95" -> Color(0xFF361E28)
            config.wallpaper.isNotEmpty() -> Color.White
            else -> Color(spec.colors.homeText)
        }
    }
    val dateText = if (config.ink == HomeInk.AUTO && config.wallpaperDim < 40) when (config.wallpaper) {
        "expressive" -> Color(0xFF481529)
        "matcha" -> Color(0xFF153C2C)
        "dune" -> Color(0xFF481B13)
        "paper" -> Color(0xFF102B41)
        else -> homeText
    } else homeText
    private val dockPaint = surface(if (dark) wallpaper?.dock ?: Color(spec.colors.dock) else Color.White.copy(.46f), .24f)
    val dock = dockPaint.copy(alpha = dockPaint.alpha * (config.dockOpacity / 100f))
    val folder = wallpaper?.folder ?: Color(spec.colors.folder)
    val scrim = Color(spec.colors.scrim)
    val good = if (dark) Color(spec.colors.good) else Color(0xFF14743E)
    val warn = if (dark) Color(spec.colors.warn) else Color(0xFF88420A)
    val danger = if (dark) Color(spec.colors.danger) else Color(0xFFBC243B)

    val cardShape = RoundedCornerShape(spec.shapes.card.dp)
    val chipRadius = spec.shapes.chip.dp
    val chipShape = RoundedCornerShape(spec.shapes.chip.dp)
    val menuShape = RoundedCornerShape(spec.shapes.menu.dp)
    val folderShape = RoundedCornerShape(spec.shapes.folder.dp)
    val dockShape = RoundedCornerShape(spec.shapes.dock.dp)
    val widgetShape = RoundedCornerShape(spec.shapes.widget.dp)
    val clockWeight = FontWeight(config.clockWeight.takeIf { it > 0 } ?: spec.type.clockWeight)
    val clockScale = config.clockScale / 100f

    fun surface(shape: Shape, fill: Color): Modifier {
        val clipped = Modifier.clip(shape)
        if (!glass) return if (border.alpha > 0f) clipped.background(fill).border(2.dp, border, shape) else clipped.background(fill)
        val edge = Brush.verticalGradient(listOf(Color.White.copy(.7f), accent.copy(.18f), Color.White.copy(.35f)))
        val top = lerp(fill, Color.White, .16f).copy(alpha = (fill.alpha + .06f).coerceAtMost(1f))
        val bottom = lerp(fill, accent, .14f).copy(alpha = fill.alpha)
        return clipped.background(Brush.verticalGradient(listOf(top, fill, bottom))).border(1.dp, edge, shape)
    }

    companion object {
        fun of(context: Context, spec: ThemeSpec, font: FontFamily, config: HomeConfig, dark: Boolean): LabTokens {
            val fromWallpaper = spec.colors.accentFromWallpaper || config.systemPalette
            val seed = when {
                config.accent != 0 -> Color(config.accent)
                fromWallpaper -> Color(context.getColor(android.R.color.system_accent1_200))
                else -> Color(spec.colors.accent)
            }
            val accent = when {
                dark && seed.luminance() < .28f -> lerp(seed, Color.White, .43f)
                !dark && seed.luminance() > .24f -> lerp(seed, Color.Black, .36f)
                else -> seed
            }
            return LabTokens(
                spec,
                accent = accent,
                onAccent = when {
                    dark && seed == accent && config.accent == 0 && !fromWallpaper -> Color(spec.colors.onAccent)
                    accent.luminance() > .18f -> Color.Black
                    else -> Color.White
                },
                font = font,
                wallpaper = if (spec.colors.surfacesFromWallpaper || config.systemPalette) Surfaces.of(context) else null,
                config = config, dark = dark,
            )
        }
    }
}

/** Backgrounds in the tones Android takes from the wallpaper (Material You's dark neutral colours). */
class Surfaces(val sheet: Color, val card: Color, val cardHigh: Color, val text: Color, val textDim: Color, val dock: Color, val folder: Color) {
    companion object {
        fun of(context: Context): Surfaces {
            fun c(id: Int) = Color(context.getColor(id))
            return Surfaces(
                sheet = c(android.R.color.system_neutral1_900).copy(alpha = 0.98f),
                card = c(android.R.color.system_neutral1_800),
                cardHigh = c(android.R.color.system_neutral2_700),
                text = c(android.R.color.system_neutral1_50),
                textDim = c(android.R.color.system_neutral2_300),
                dock = c(android.R.color.system_neutral1_900).copy(alpha = 0.45f),
                folder = c(android.R.color.system_accent2_100).copy(alpha = 0.3f),
            )
        }
    }
}

val LocalLab = staticCompositionLocalOf { LabTokens(ThemeSpec.STOCK, Color.White, Color.Black, FontFamily.Default) }

@Composable
fun ThemeLabTheme(spec: ThemeSpec = ThemeSpec.STOCK, font: FontFamily = FontFamily.Default, config: HomeConfig = HomeConfig(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = config.appearance == Appearance.DARK || (config.appearance == Appearance.AUTO && isSystemInDarkTheme())
    val t = remember(spec, font, config, dark) { LabTokens.of(context, spec, font, config, dark) }
    MaterialTheme(
        motionScheme = if (t.expressive) MotionScheme.expressive() else MotionScheme.standard(),
        colorScheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = t.accent, onPrimary = t.onAccent, surface = t.card, onSurface = t.text,
            secondaryContainer = t.cardHigh, onSecondaryContainer = t.text,
            surfaceContainerHighest = t.cardHigh, onSurfaceVariant = t.textDim, outline = t.textDim, error = t.danger,
        ),
    ) {
        CompositionLocalProvider(
            LocalLab provides t,
            LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = font),
            content = content,
        )
    }
}

/** Text in the theme's font and colours. */
@Composable
fun LabText(
    text: String,
    modifier: Modifier = Modifier,
    size: Int = 15,
    color: Color = LocalLab.current.text,
    weight: FontWeight = FontWeight.Normal,
    lines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
) {
    Text(
        text, modifier, color = color, fontSize = size.sp, fontWeight = weight, maxLines = lines, textAlign = align,
        lineHeight = (size * 1.35f).sp, overflow = TextOverflow.Ellipsis,
    )
}
