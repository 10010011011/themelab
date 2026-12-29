package app.themelab.launcher.wallpaper

import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.theme.GradientPalettes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** A renderer per surface. Shaders are reused; only the canvas translation changes during a frame. */
class GradientRenderer(private val config: HomeConfig) {
    private val stops = GradientPalettes.stops(config.wallpaper, config.accent)
    private val filter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(config.wallpaperSaturation / 100f) })
    private val base = brush(LinearGradient(0f, 0f, .7f, 1f, intArrayOf(stops[0], stops[1], stops[0]), null, Shader.TileMode.CLAMP))
    private val first = glow(stops[2], 232)
    private val second = glow(stops[3], 220)
    private val edge = glow(stops[1], 160)

    private fun brush(shader: Shader) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        this.shader = shader
        colorFilter = filter
    }

    private fun glow(color: Int, opacity: Int) = brush(RadialGradient(0f, 0f, 1f,
        (color and 0xffffff) or (opacity shl 24), color and 0xffffff, Shader.TileMode.CLAMP))

    fun draw(canvas: Canvas, width: Float, height: Float, millis: Long, offset: Float = .5f) {
        if (width <= 0f || height <= 0f) return
        val period = 48_000L
        val turn = if (config.wallpaperMotion) (millis % period) * (2.0 * PI / period) else 0.0
        val x = sin(turn).toFloat()
        val y = cos(turn).toFloat()
        val lean = if (config.wallpaperMotion) (.5f - offset.coerceIn(0f, 1f)) * .35f else 0f
        canvas.save()
        canvas.scale(width, height)
        canvas.drawRect(0f, 0f, 1f, 1f, base)
        canvas.restore()

        fun light(paint: Paint, cx: Float, cy: Float, scale: Float) {
            canvas.save()
            canvas.translate((cx + lean) * width, cy * height)
            val radius = max(width, height) * scale
            canvas.scale(radius, radius)
            canvas.drawRect(-1f, -1f, 1f, 1f, paint)
            canvas.restore()
        }
        light(first, .15f + .42f * x, .34f + .09f * y, .57f)
        light(second, .88f - .26f * x, .66f - .09f * y, .46f)
        light(edge, .38f + .35f * y, .94f, .48f)
        if (config.wallpaperDim > 0) canvas.drawARGB(config.wallpaperDim * 255 / 100, 0, 0, 0)
    }
}