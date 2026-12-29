package app.themelab.launcher.island

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser

private fun parsed(d: String): Path = PathParser().parsePathString(d).toPath()

// These three are hard to draw from lines: Material Icons by Google (Apache License 2.0), on a 24 x 24 grid.
private val PHONE by lazy {
    parsed("M6.62,10.79c1.44,2.83 3.76,5.14 6.59,6.59l2.2,-2.2c0.27,-0.27 0.67,-0.36 1.02,-0.24 1.12,0.37 2.33,0.57 3.57,0.57 0.55,0 1,0.45 1,1V20c0,0.55 -0.45,1 -1,1 -9.39,0 -17,-7.61 -17,-17 0,-0.55 0.45,-1 1,-1h3.5c0.55,0 1,0.45 1,1 0,1.25 0.2,2.45 0.57,3.57 0.11,0.35 0.03,0.74 -0.25,1.02l-2.2,2.2z")
}
private val HANGUP by lazy {
    parsed("M12,9c-1.6,0 -3.15,0.25 -4.6,0.72v3.1c0,0.39 -0.23,0.74 -0.56,0.9 -0.98,0.49 -1.87,1.12 -2.66,1.85 -0.18,0.18 -0.43,0.28 -0.7,0.28 -0.28,0 -0.53,-0.11 -0.71,-0.29L0.29,13.08c-0.18,-0.17 -0.29,-0.42 -0.29,-0.7 0,-0.28 0.11,-0.53 0.29,-0.71C3.34,8.78 7.46,7 12,7s8.66,1.78 11.71,4.67c0.18,0.18 0.29,0.43 0.29,0.71 0,0.28 -0.11,0.53 -0.29,0.71l-2.48,2.48c-0.18,0.18 -0.43,0.29 -0.71,0.29 -0.27,0 -0.52,-0.11 -0.7,-0.28 -0.79,-0.74 -1.69,-1.36 -2.67,-1.85 -0.33,-0.16 -0.56,-0.5 -0.56,-0.9v-3.1C15.15,9.25 13.6,9 12,9z")
}
private val BELL by lazy {
    parsed("M12,22c1.1,0 2,-0.9 2,-2h-4c0,1.1 0.89,2 2,2zM18,16v-5c0,-3.07 -1.64,-5.64 -4.5,-6.32L13.5,4c0,-0.83 -0.67,-1.5 -1.5,-1.5s-1.5,0.67 -1.5,1.5v0.68C7.63,5.36 6,7.92 6,11v5l-2,2v1h16v-1l-2,-2z")
}

/** Small vector glyphs drawn on a canvas, so the island needs no icon library. */
@Composable
fun GlyphIcon(glyph: Glyph, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun p(x: Float, y: Float) = Offset(x * w, y * h)
        fun poly(vararg pts: Pair<Float, Float>): Path = Path().apply {
            moveTo(pts[0].first * w, pts[0].second * h)
            for (i in 1 until pts.size) lineTo(pts[i].first * w, pts[i].second * h)
            close()
        }
        fun shape(path: Path) = scale(w / 24f, h / 24f, Offset.Zero) { drawPath(path, color) }
        when (glyph) {
            Glyph.BOLT -> drawPath(
                poly(0.58f to 0.05f, 0.22f to 0.55f, 0.46f to 0.55f, 0.38f to 0.95f, 0.78f to 0.40f, 0.52f to 0.40f),
                color,
            )
            Glyph.NOTE -> {
                drawCircle(color, radius = 0.17f * w, center = p(0.35f, 0.76f))
                drawLine(color, p(0.50f, 0.76f), p(0.50f, 0.16f), strokeWidth = 0.10f * w)
                drawLine(color, p(0.50f, 0.16f), p(0.82f, 0.32f), strokeWidth = 0.10f * w, cap = StrokeCap.Round)
            }
            Glyph.TIMER -> {
                drawCircle(color, radius = 0.34f * w, center = p(0.5f, 0.58f), style = Stroke(width = 0.09f * w))
                drawLine(color, p(0.5f, 0.58f), p(0.5f, 0.36f), strokeWidth = 0.09f * w, cap = StrokeCap.Round)
                drawLine(color, p(0.40f, 0.10f), p(0.60f, 0.10f), strokeWidth = 0.10f * w, cap = StrokeCap.Round)
            }
            Glyph.PHONE -> shape(PHONE)
            Glyph.BELL -> shape(BELL)
            Glyph.BELL_OFF -> {
                drawLine(color, p(.09f, .1f), p(.91f, .92f), .09f * w, StrokeCap.Round)
                val strip = poly(0f to .14f, .14f to 0f, 1f to .86f, .86f to 1f).apply {
                    transform(androidx.compose.ui.graphics.Matrix().apply { scale(24f / w, 24f / h) })
                }
                shape(Path.combine(PathOperation.Difference, BELL, strip))
            }
            Glyph.VOLUME -> {
                drawPath(poly(.06f to .34f, .26f to .34f, .5f to .13f, .5f to .87f, .26f to .66f, .06f to .66f), color)
                for (r in listOf(.23f, .4f)) drawArc(color, -53f, 106f, false, p(.51f-r, .5f-r),
                    Size(w * r * 2, h * r * 2), style = Stroke(.08f * w, cap = StrokeCap.Round))
            }
            Glyph.EARBUDS -> {
                for (d in listOf(-1f, 1f)) {
                    val x = .5f + .235f * d
                    drawCircle(color, .19f * w, p(x, .3f))
                    drawLine(color, p(x + .105f * d, .33f), p(x + .105f * d, .83f), .14f * w, StrokeCap.Round)
                }
            }
            Glyph.HOTSPOT -> {
                drawCircle(color, .105f * w)
                for (r in listOf(.25f, .41f)) for (start in listOf(-56f, 124f)) {
                    drawArc(color, start, 112f, false, p(.5f-r, .5f-r), Size(w * r * 2, h * r * 2),
                        style = Stroke(.073f * w, cap = StrokeCap.Round))
                }
            }
            Glyph.LOCK -> {
                drawRoundRect(color, p(.2f, .44f), Size(w * .6f, h * .46f), CornerRadius(w * .1f))
                drawArc(color, 180f, 180f, false, p(.33f, .1f), Size(.34f * w, .35f * h), style = Stroke(.09f * w))
                drawLine(color, p(.33f, .27f), p(.33f, .49f), .09f * w)
            }
            Glyph.PLAY -> drawPath(poly(0.30f to 0.20f, 0.30f to 0.80f, 0.80f to 0.50f), color)
            Glyph.PAUSE -> {
                drawRect(color, topLeft = p(0.26f, 0.20f), size = Size(0.18f * w, 0.60f * h))
                drawRect(color, topLeft = p(0.56f, 0.20f), size = Size(0.18f * w, 0.60f * h))
            }
            Glyph.NEXT -> {
                drawPath(poly(0.22f to 0.22f, 0.22f to 0.78f, 0.66f to 0.50f), color)
                drawRect(color, topLeft = p(0.70f, 0.22f), size = Size(0.10f * w, 0.56f * h))
            }
            Glyph.PREV -> {
                drawPath(poly(0.78f to 0.22f, 0.78f to 0.78f, 0.34f to 0.50f), color)
                drawRect(color, topLeft = p(0.20f, 0.22f), size = Size(0.10f * w, 0.56f * h))
            }
            Glyph.STOP -> drawRoundRect(
                color,
                topLeft = p(0.26f, 0.26f),
                size = Size(0.48f * w, 0.48f * h),
                cornerRadius = CornerRadius(0.08f * w),
            )
            Glyph.DOT -> drawCircle(color, radius = 0.30f * w, center = p(0.5f, 0.5f))
            Glyph.MESSAGE -> {
                drawRoundRect(
                    color,
                    topLeft = p(0.10f, 0.16f),
                    size = Size(0.80f * w, 0.54f * h),
                    cornerRadius = CornerRadius(0.16f * w),
                )
                drawPath(poly(0.24f to 0.64f, 0.24f to 0.90f, 0.48f to 0.66f), color)
            }
            Glyph.NAV -> drawPath(poly(0.50f to 0.06f, 0.84f to 0.90f, 0.50f to 0.70f, 0.16f to 0.90f), color)
            Glyph.CLOSE -> {
                drawLine(color, p(0.26f, 0.26f), p(0.74f, 0.74f), strokeWidth = 0.12f * w, cap = StrokeCap.Round)
                drawLine(color, p(0.74f, 0.26f), p(0.26f, 0.74f), strokeWidth = 0.12f * w, cap = StrokeCap.Round)
            }
            Glyph.CHECK -> {
                drawLine(color, p(0.22f, 0.54f), p(0.42f, 0.74f), strokeWidth = 0.12f * w, cap = StrokeCap.Round)
                drawLine(color, p(0.42f, 0.74f), p(0.80f, 0.30f), strokeWidth = 0.12f * w, cap = StrokeCap.Round)
            }
            Glyph.PLUS -> {
                drawLine(color, p(0.50f, 0.24f), p(0.50f, 0.76f), strokeWidth = 0.12f * w, cap = StrokeCap.Round)
                drawLine(color, p(0.24f, 0.50f), p(0.76f, 0.50f), strokeWidth = 0.12f * w, cap = StrokeCap.Round)
            }
            Glyph.HANGUP -> shape(HANGUP)
            Glyph.WIFI -> {
                for (r in listOf(0.24f, 0.44f, 0.64f)) {
                    drawArc(
                        color, 225f, 90f, false, topLeft = p(0.5f - r, 0.80f - r), size = Size(2 * r * w, 2 * r * h),
                        style = Stroke(0.10f * w, cap = StrokeCap.Round),
                    )
                }
                drawCircle(color, radius = 0.07f * w, center = p(0.5f, 0.80f))
            }
            Glyph.BLUETOOTH -> {
                val pts = listOf(0.30f to 0.32f, 0.68f to 0.66f, 0.50f to 0.84f, 0.50f to 0.16f, 0.68f to 0.34f, 0.30f to 0.68f)
                for (i in 1 until pts.size) {
                    drawLine(color, p(pts[i - 1].first, pts[i - 1].second), p(pts[i].first, pts[i].second), strokeWidth = 0.09f * w, cap = StrokeCap.Round)
                }
            }
            Glyph.HEADPHONES -> {
                drawArc(color, 180f, 180f, false, topLeft = p(0.16f, 0.16f), size = Size(0.68f * w, 0.72f * h), style = Stroke(0.10f * w, cap = StrokeCap.Round))
                drawRoundRect(color, p(0.11f, 0.52f), Size(0.20f * w, 0.32f * h), CornerRadius(0.08f * w))
                drawRoundRect(color, p(0.69f, 0.52f), Size(0.20f * w, 0.32f * h), CornerRadius(0.08f * w))
            }
            Glyph.MIC -> {
                drawRoundRect(color, p(0.37f, 0.10f), Size(0.26f * w, 0.46f * h), CornerRadius(0.13f * w))
                drawArc(color, 0f, 180f, false, topLeft = p(0.24f, 0.22f), size = Size(0.52f * w, 0.50f * h), style = Stroke(0.08f * w, cap = StrokeCap.Round))
                drawLine(color, p(0.5f, 0.72f), p(0.5f, 0.88f), strokeWidth = 0.08f * w, cap = StrokeCap.Round)
            }
            Glyph.TORCH -> {
                drawPath(poly(0.26f to 0.10f, 0.74f to 0.10f, 0.74f to 0.26f, 0.62f to 0.44f, 0.62f to 0.90f, 0.38f to 0.90f, 0.38f to 0.44f, 0.26f to 0.26f), color)
            }
            Glyph.MOON -> {
                val whole = Path().apply { addOval(Rect(p(0.14f, 0.14f), Size(0.72f * w, 0.72f * h))) }
                val bite = Path().apply { addOval(Rect(p(0.40f, 0.02f), Size(0.62f * w, 0.62f * h))) }
                drawPath(Path.combine(PathOperation.Difference, whole, bite), color)
            }
            Glyph.PLANE -> drawPath(
                poly(
                    0.50f to 0.06f, 0.57f to 0.16f, 0.57f to 0.38f, 0.92f to 0.60f, 0.92f to 0.70f, 0.57f to 0.60f, 0.56f to 0.80f, 0.68f to 0.90f,
                    0.68f to 0.96f, 0.50f to 0.91f, 0.32f to 0.96f, 0.32f to 0.90f, 0.44f to 0.80f, 0.43f to 0.60f, 0.08f to 0.70f, 0.08f to 0.60f,
                    0.43f to 0.38f, 0.43f to 0.16f,
                ),
                color,
            )
            Glyph.BATTERY -> {
                drawRoundRect(color, p(0.10f, 0.28f), Size(0.72f * w, 0.44f * h), CornerRadius(0.10f * w), style = Stroke(0.08f * w))
                drawRoundRect(color, p(0.19f, 0.38f), Size(0.24f * w, 0.24f * h), CornerRadius(0.04f * w))
                drawRoundRect(color, p(0.86f, 0.41f), Size(0.07f * w, 0.18f * h), CornerRadius(0.03f * w))
            }
            Glyph.CALENDAR -> {
                drawRoundRect(color, p(0.16f, 0.20f), Size(0.68f * w, 0.66f * h), CornerRadius(0.12f * w), style = Stroke(0.09f * w))
                drawLine(color, p(0.18f, 0.40f), p(0.82f, 0.40f), strokeWidth = 0.09f * w)
                drawLine(color, p(0.34f, 0.10f), p(0.34f, 0.24f), strokeWidth = 0.09f * w, cap = StrokeCap.Round)
                drawLine(color, p(0.66f, 0.10f), p(0.66f, 0.24f), strokeWidth = 0.09f * w, cap = StrokeCap.Round)
            }
            Glyph.SEND -> {
                drawLine(color, p(0.50f, 0.20f), p(0.50f, 0.82f), strokeWidth = 0.12f * w, cap = StrokeCap.Round)
                drawLine(color, p(0.50f, 0.18f), p(0.24f, 0.44f), strokeWidth = 0.12f * w, cap = StrokeCap.Round)
                drawLine(color, p(0.50f, 0.18f), p(0.76f, 0.44f), strokeWidth = 0.12f * w, cap = StrokeCap.Round)
            }
        }
    }
}
