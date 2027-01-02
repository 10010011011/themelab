package app.themelab.launcher.theme

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Xml
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.ColorUtils
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.PlateRule
import org.xmlpull.v1.XmlPullParser
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/** How icons are drawn right now: the theme's choice, with the user's own settings on top. */
data class IconStyle(
    val shape: IconShape = IconShape.SYSTEM,
    val look: IconLook = IconLook.ORIGINAL,
    val fg: Int = Color.WHITE,
    val bg: Int = Color.BLACK,
    val pack: String = "",
) {
    companion object {
        fun of(c: HomeConfig, t: ThemeSpec) = IconStyle(
            IconShape.of(c.iconShape) ?: t.icons.shape, IconLook.of(c.iconLook) ?: t.icons.look,
            // The dark disc keeps the theme's own colours whatever the accent is.
            if (c.accent == 0 || IconLook.of(c.iconLook) == IconLook.PLATE || c.iconLook.isEmpty() && t.icons.look == IconLook.PLATE) t.icons.fg else ColorUtils.blendARGB(c.accent, Color.BLACK, .62f),
            if (c.accent == 0 || IconLook.of(c.iconLook) == IconLook.PLATE || c.iconLook.isEmpty() && t.icons.look == IconLook.PLATE) t.icons.bg else ColorUtils.blendARGB(c.accent, Color.WHITE, .74f), c.iconPack,
        )
    }
}

/** Draws app icons in the current style. Works on any thread. */
object IconFactory {
    private const val LEGACY_SCALE = 0.68f

    fun render(d: Drawable, style: IconStyle, px: Int): Bitmap {
        if (d !is AdaptiveIconDrawable && style.shape == IconShape.SYSTEM && style.look == IconLook.ORIGINAL) return d.toBitmap(px, px)
        val path = outline(d as? AdaptiveIconDrawable, style.shape, px)
        val contents = when {
            d !is AdaptiveIconDrawable -> plate(d, style, px)
            style.look == IconLook.MONO -> mono(d, style, px)
            style.look == IconLook.PLATE -> disc(d, style, px)
            else -> full(d, px)
        }
        // Bake the specular edge and inner light into the cached image, not the scrolling workspace.
        if (style.look == IconLook.GLASS) {
            val canvas = Canvas(contents)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val size = px.toFloat()
            paint.shader = LinearGradient(0f, 0f, 0f, size, intArrayOf(0x58FFFFFF, 0x05FFFFFF, 0x24001642), null, Shader.TileMode.CLAMP)
            canvas.drawPath(path, paint)
            paint.shader = LinearGradient(0f, 0f, size * .32f, size, intArrayOf(0xDFFFFFFF.toInt(), 0x20FFFFFF, 0xA0FFFFFF.toInt()), null, Shader.TileMode.CLAMP)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = size * .068f
            canvas.drawPath(path, paint)
        }
        if (style.look == IconLook.INK) return inked(cut(contents, path, px), path, px)
        return cut(contents, path, px)
    }

    /** Black and white with a firmer contrast, and the outline drawn round it as a panel is. */
    private fun inked(art: Bitmap, path: Path, px: Int): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val grey = ColorMatrix().apply { setSaturation(0f) }
        val firm = 1.25f
        val lift = 128f * (1 - firm)
        grey.postConcat(ColorMatrix(floatArrayOf(firm, 0f, 0f, 0f, lift, 0f, firm, 0f, 0f, lift, 0f, 0f, firm, 0f, lift, 0f, 0f, 0f, 1f, 0f)))
        c.drawBitmap(art, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(grey) })
        c.drawPath(
            path,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = px * 0.06f
                color = Color.BLACK
            },
        )
        return out
    }

    /** The layers of an adaptive icon are larger than what is seen of them: a quarter more on every side. */
    private fun layer(px: Int, draw: (Canvas, Rect) -> Unit): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val extra = (px * AdaptiveIconDrawable.getExtraInsetFraction()).roundToInt()
        draw(Canvas(out), Rect(-extra, -extra, px + extra, px + extra))
        return out
    }

    private fun full(d: AdaptiveIconDrawable, px: Int): Bitmap = layer(px) { c, r ->
        listOfNotNull(d.background, d.foreground).forEach {
            it.bounds = r
            it.draw(c)
        }
    }

    private fun mono(d: AdaptiveIconDrawable, style: IconStyle, px: Int): Bitmap = layer(px) { c, r ->
        c.drawColor(style.bg)
        val own = if (Build.VERSION.SDK_INT >= 33) d.monochrome else null
        if (own != null) {
            val tinted = own.mutate()
            tinted.setTint(style.fg)
            tinted.bounds = r
            tinted.draw(c)
        } else {
            // No monochrome layer: the normal foreground, in shades of the theme's colour.
            val front = layer(px) { fc, fr -> d.foreground?.let { it.bounds = fr; it.draw(fc) } }
            c.drawBitmap(front, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = shades(style.fg) })
        }
    }

    /** The glyph on a dark disc; [PlateRule] says from the two layers which colour it takes. */
    private fun disc(d: AdaptiveIconDrawable, style: IconStyle, px: Int): Bitmap {
        val back = layer(px) { c, r -> d.background?.let { it.bounds = r; it.draw(c) } }
        val front = layer(px) { c, r -> d.foreground?.let { it.bounds = r; it.draw(c) } }
        fun measured(b: Bitmap) = PlateRule.measure(IntArray(px * px).also { b.getPixels(it, 0, px, 0, 0, px, px) })
        val pick = PlateRule.pick(measured(back), measured(front), style.fg)
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(style.bg)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        when (pick.mode) {
            PlateRule.Mode.WHOLE -> c.drawBitmap(back, 0f, 0f, paint)
            PlateRule.Mode.SHADE -> paint.colorFilter = shaded(pick.color, style.bg)
            PlateRule.Mode.FLAT -> paint.colorFilter = PorterDuffColorFilter(pick.color, PorterDuff.Mode.SRC_IN)
            PlateRule.Mode.KEEP -> Unit
        }
        c.drawBitmap(front, 0f, 0f, paint)
        return out
    }

    /** White becomes [tint], black becomes the disc's own colour, so dark details of a glyph survive. */
    private fun shaded(tint: Int, disc: Int): ColorMatrixColorFilter {
        fun row(to: Int, from: Int) =
            floatArrayOf(0.299f * (to - from) / 255f, 0.587f * (to - from) / 255f, 0.114f * (to - from) / 255f, 0f, from.toFloat())
        val matrix = row(Color.red(tint), Color.red(disc)) + row(Color.green(tint), Color.green(disc)) +
            row(Color.blue(tint), Color.blue(disc)) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
        return ColorMatrixColorFilter(ColorMatrix(matrix))
    }

    /** An old square icon on a plate, so it can take any outline. */
    private fun plate(d: Drawable, style: IconStyle, px: Int): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(if (style.look == IconLook.MONO || style.look == IconLook.PLATE) style.bg else Color.WHITE)
        val inner = (px * LEGACY_SCALE).roundToInt()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (style.look == IconLook.MONO) paint.colorFilter = shades(style.fg)
        c.drawBitmap(d.toBitmap(inner, inner), (px - inner) / 2f, (px - inner) / 2f, paint)
        return out
    }

    private fun shades(argb: Int): ColorMatrixColorFilter {
        val m = ColorMatrix().apply { setSaturation(0f) }
        m.postConcat(ColorMatrix().apply { setScale(Color.red(argb) / 255f, Color.green(argb) / 255f, Color.blue(argb) / 255f, 1f) })
        return ColorMatrixColorFilter(m)
    }

    private fun cut(content: Bitmap, outline: Path, px: Int): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(content, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        Canvas(out).drawPath(outline, paint)
        return out
    }

    private fun outline(d: AdaptiveIconDrawable?, shape: IconShape, px: Int): Path {
        val s = px.toFloat()
        fun rounded(vararg r: Float) = Path().apply {
            addRoundRect(0f, 0f, s, s, FloatArray(8) { i -> r[i / 2] * s }, Path.Direction.CW)
        }
        return when (shape) {
            IconShape.SYSTEM -> {
                val icon = d ?: AdaptiveIconDrawable(ColorDrawable(Color.WHITE), null)
                icon.setBounds(0, 0, px, px)
                Path(icon.iconMask)
            }
            IconShape.CIRCLE -> rounded(0.5f, 0.5f, 0.5f, 0.5f)
            IconShape.ROUNDED -> rounded(0.28f, 0.28f, 0.28f, 0.28f)
            IconShape.SQUARE -> rounded(0.12f, 0.12f, 0.12f, 0.12f)
            IconShape.TEARDROP -> rounded(0.5f, 0.5f, 0.12f, 0.5f)
            IconShape.SQUIRCLE -> squircle(s)
            IconShape.COOKIE -> scalloped(s, lobes = 9, depth = 0.055, turn = -Math.PI / 2)
            IconShape.CLOVER -> scalloped(s, lobes = 4, depth = 0.11, turn = Math.PI / 4)
            IconShape.FLOWER -> scalloped(s, lobes = 6, depth = 0.1, turn = -Math.PI / 2)
            IconShape.SUNNY -> scalloped(s, lobes = 8, depth = 0.075, turn = 0.0)
        }
    }

    /** A circle with [lobes] soft bumps; [depth] is how far the hollows go in, as a part of the radius. */
    private fun scalloped(s: Float, lobes: Int, depth: Double, turn: Double): Path {
        val half = s / 2f
        val steps = 180
        return Path().apply {
            for (i in 0 until steps) {
                val a = 2.0 * Math.PI * i / steps
                val r = half * (1.0 - depth + depth * cos(lobes * (a - turn)))
                val x = (half + r * cos(a)).toFloat()
                val y = (half + r * sin(a)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }

    /** A superellipse: rounder than a rounded square, without the point where the curve starts. */
    private fun squircle(s: Float): Path {
        val half = s / 2f
        val steps = 72
        fun part(v: Double) = (sign(v) * abs(v).pow(2.0 / 4.6)).toFloat() * half + half
        return Path().apply {
            for (i in 0 until steps) {
                val a = 2.0 * Math.PI * i / steps
                if (i == 0) moveTo(part(cos(a)), part(sin(a))) else lineTo(part(cos(a)), part(sin(a)))
            }
            close()
        }
    }
}

/** An installed icon pack in the common format (appfilter.xml), which nearly every pack on the Play Store has. */
class IconPack private constructor(private val res: Resources, private val pkg: String, private val names: Map<String, String>) {

    val size: Int get() = names.size

    fun icon(component: ComponentName, density: Int): Drawable? {
        val name = names[component.flattenToString()] ?: names[component.packageName + "/" + component.shortClassName] ?: return null
        return runCatching {
            @Suppress("DiscouragedApi") // The pack names its pictures; there is no other way to reach them.
            val id = res.getIdentifier(name, "drawable", pkg)
            if (id == 0) null else res.getDrawableForDensity(id, density, null)
        }.getOrNull()
    }

    companion object {
        private val ACTIONS = listOf("com.novalauncher.THEME", "org.adw.launcher.THEMES", "com.gau.go.launcherex.theme")
        private val COMPONENT = Regex("""ComponentInfo\{([^/}]+/[^}]+)\}""")

        /** Package name and label of every icon pack on the phone. */
        fun installed(context: Context): List<Pair<String, String>> {
            val pm = context.packageManager
            return ACTIONS.flatMap { action ->
                if (Build.VERSION.SDK_INT >= 33) {
                    pm.queryIntentActivities(Intent(action), PackageManager.ResolveInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(Intent(action), 0)
                }
            }.map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
        }

        fun load(context: Context, pkg: String): IconPack? {
            if (pkg.isEmpty()) return null
            return runCatching {
                val res = context.packageManager.getResourcesForApplication(pkg)
                @Suppress("DiscouragedApi")
                val id = res.getIdentifier("appfilter", "xml", pkg)
                val names = if (id != 0) {
                    res.getXml(id).use { read(it) }
                } else {
                    res.assets.open("appfilter.xml").use { s -> read(Xml.newPullParser().apply { setInput(s, null) }) }
                }
                if (names.isEmpty()) null else IconPack(res, pkg, names)
            }.getOrNull()
        }

        private fun read(p: XmlPullParser): Map<String, String> {
            val out = HashMap<String, String>()
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                if (p.eventType != XmlPullParser.START_TAG || p.name != "item") continue
                val component = p.getAttributeValue(null, "component")?.let { COMPONENT.find(it)?.groupValues?.get(1) } ?: continue
                p.getAttributeValue(null, "drawable")?.let { out[component] = it }
            }
            return out
        }
    }
}
