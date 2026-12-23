package app.themelab.launcher.ui

import android.content.Context
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import app.themelab.launcher.theme.ThemeSpec

/**
 * What the screens draw with. Every colour, corner and font comes from here and from nowhere else, so a theme pack
 * changes the whole launcher without touching a screen.
 */
@Immutable
class LabTokens(spec: ThemeSpec, val accent: Color, val onAccent: Color, val font: FontFamily, wallpaper: Surfaces? = null) {
    val sheet = wallpaper?.sheet ?: Color(spec.colors.sheet)
    val card = wallpaper?.card ?: Color(spec.colors.card)
    val cardHigh = wallpaper?.cardHigh ?: Color(spec.colors.cardHigh)
    val text = wallpaper?.text ?: Color(spec.colors.text)
    val textDim = wallpaper?.textDim ?: Color(spec.colors.textDim)
    val homeText = Color(spec.colors.homeText)
    val dock = wallpaper?.dock ?: Color(spec.colors.dock)
    val folder = wallpaper?.folder ?: Color(spec.colors.folder)
    val scrim = Color(spec.colors.scrim)
    val good = Color(spec.colors.good)
    val warn = Color(spec.colors.warn)
    val danger = Color(spec.colors.danger)

    val cardShape = RoundedCornerShape(spec.shapes.card.dp)
    val chipRadius = spec.shapes.chip.dp
    val chipShape = RoundedCornerShape(spec.shapes.chip.dp)
    val menuShape = RoundedCornerShape(spec.shapes.menu.dp)
    val folderShape = RoundedCornerShape(spec.shapes.folder.dp)
    val dockShape = RoundedCornerShape(spec.shapes.dock.dp)
    val widgetShape = RoundedCornerShape(spec.shapes.widget.dp)
    val clockWeight = FontWeight(spec.type.clockWeight)

    companion object {
        fun of(context: Context, spec: ThemeSpec, font: FontFamily): LabTokens {
            val fromWallpaper = spec.colors.accentFromWallpaper
            return LabTokens(
                spec,
                accent = if (fromWallpaper) Color(context.getColor(android.R.color.system_accent1_200)) else Color(spec.colors.accent),
                onAccent = if (fromWallpaper) Color(context.getColor(android.R.color.system_accent1_800)) else Color(spec.colors.onAccent),
                font = font,
                wallpaper = if (spec.colors.surfacesFromWallpaper) Surfaces.of(context) else null,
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
fun ThemeLabTheme(spec: ThemeSpec = ThemeSpec.STOCK, font: FontFamily = FontFamily.Default, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val t = remember(spec, font) { LabTokens.of(context, spec, font) }
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = t.accent, onPrimary = t.onAccent, surface = t.card, onSurface = t.text,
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
