package app.themelab.launcher.island

import kotlin.math.max
import kotlin.math.min

/** Camera cutout bounds in pixels, as reported by the display. */
data class CutoutRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val isEmpty: Boolean get() = width <= 0 || height <= 0
}

/** Where the collapsed pill sits. All values in dp. */
data class IslandLayout(
    /** Pill centre relative to the screen centre (negative = left). */
    val centerShiftDp: Float,
    val topDp: Float,
    val pillHeightDp: Float,
    /** Width kept free for the camera hole plus clearance. */
    val gapDp: Float,
    val hasHole: Boolean,
)

/** Pure geometry for the island, so the camera clearance can be unit tested. */
object IslandGeometry {
    const val MIN_PILL_DP = 28f
    const val PAD_V_DP = 4f
    private const val CHIP_BASE_DP = 34f
    private const val CHAR_DP = 7f

    fun layout(cutout: CutoutRect?, screenWidthPx: Int, density: Float, s: IslandSettings): IslandLayout {
        val hole = cutout?.takeUnless { it.isEmpty }
        val holeW = hole?.let { it.width / density } ?: 0f
        val holeH = hole?.let { it.height / density } ?: 0f
        val holeTop = hole?.let { it.top / density } ?: 0f
        val screenW = screenWidthPx / density
        val autoCenter = hole?.let { it.centerX / density } ?: (screenW / 2f)
        val side = (screenW * 0.28f).coerceIn(24f, 180f)
        val center = when (s.anchor) {
            AnchorMode.AUTO -> autoCenter
            AnchorMode.CENTER -> screenW / 2f
            AnchorMode.LEFT -> screenW / 2f - side
            AnchorMode.RIGHT -> screenW / 2f + side
        }
        val pill = max(holeH + 2 * PAD_V_DP, MIN_PILL_DP)
        val top = if (hole != null) max(0f, holeTop - (pill - holeH) / 2f) else 6f
        return IslandLayout(
            centerShiftDp = center - screenW / 2f + s.offsetX,
            topDp = max(0f, top + s.offsetY),
            pillHeightDp = pill,
            gapDp = if (hole != null) holeW + 2 * s.gap else 0f,
            hasHole = hole != null,
        )
    }

    /** Width of one compact chip (glyph plus optional short text). */
    fun chipWidthDp(text: String, scalePercent: Int): Float {
        val base = CHIP_BASE_DP + if (text.isEmpty()) 0f else CHAR_DP * min(text.length, 6)
        return base * scalePercent / 100f
    }

    /** Both sides use the wider chip so the camera stays centred in the pill. */
    fun collapsedWidthDp(layout: IslandLayout, leftChipDp: Float, rightChipDp: Float): Float =
        layout.gapDp + 2 * max(leftChipDp, rightChipDp)

    fun expandedWidthDp(screenWidthDp: Float, scalePercent: Int): Float =
        min(screenWidthDp - 24f, 360f * scalePercent / 100f)

    /** Height of the body under the camera row in the expanded state. */
    fun expandedBodyDp(a: IslandActivity): Float {
        var h = 12f + 22f + 12f
        if (a.subtitle.isNotEmpty()) h += 18f
        if (a.progress != null) h += 16f
        if (a.actions.isNotEmpty()) h += 52f
        return h
    }

    /** Keeps a window of the given width inside the screen. */
    fun clampCenterShift(shiftDp: Float, windowWidthDp: Float, screenWidthDp: Float, marginDp: Float = 4f): Float {
        val limit = max(0f, (screenWidthDp - windowWidthDp) / 2f - marginDp)
        return shiftDp.coerceIn(-limit, limit)
    }
}
