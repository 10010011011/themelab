package app.themelab.launcher.island

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke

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
            Glyph.PHONE -> drawLine(color, p(0.27f, 0.73f), p(0.73f, 0.27f), strokeWidth = 0.24f * w, cap = StrokeCap.Round)
            Glyph.BELL -> {
                drawCircle(color, radius = 0.26f * w, center = p(0.5f, 0.42f))
                drawRect(color, topLeft = p(0.24f, 0.42f), size = Size(0.52f * w, 0.28f * h))
                drawCircle(color, radius = 0.08f * w, center = p(0.5f, 0.82f))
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
            Glyph.HANGUP -> drawLine(color, p(0.18f, 0.50f), p(0.82f, 0.50f), strokeWidth = 0.24f * w, cap = StrokeCap.Round)
        }
    }
}
