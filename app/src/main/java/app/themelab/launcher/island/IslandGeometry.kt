package app.themelab.launcher.island

import kotlin.math.max
import kotlin.math.min

/** Camera cutout bounds in pixels, as reported by the display. */
data class CutoutRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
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

/** Fixed sizes shared by the presenter (window size) and the overlay (drawing), all in dp. */
object IslandMetrics {
    const val MIN_PILL_DP = 30f
    const val MAX_PILL_DP = 37f
    const val PAD_V_DP = 6f
    const val FALLBACK_PILL_DP = 32f
    const val FALLBACK_TOP_DP = 8f

    const val ICON_DP = 22f
    const val ICON_TEXT_GAP_DP = 5f
    const val TEXT_INSET_DP = 12f
    const val CHAR_DP = 7.2f
    const val WAVE_DP = 20f
    const val RING_DP = 18f
    const val MAX_CHARS = 8

    const val CARD_MARGIN_DP = 11f
    const val CARD_EDGE_DP = 4f
    const val CARD_MAX_DP = 371f
    const val CARD_RADIUS_DP = 38f

    const val BODY_TOP_DP = 4f
    const val BODY_BOTTOM_DP = 10f
    const val TITLE_H_DP = 20f
    const val SUB_H_DP = 16f
    const val BODY2_H_DP = 34f
    const val GAP_DP = 4f
    const val PROGRESS_H_DP = 22f
    const val BAR_H_DP = 18f
    const val CONTROLS_H_DP = 44f
    const val ACTION_ROW_H_DP = 48f
    const val TIME_ROW_H_DP = 56f
    const val RICH_MIN_ROW_DP = 44f
    const val RICH_ICON_DP = 40f
    /** The album art (or the app icon) in the expanded music card. */
    const val MEDIA_ART_DP = 56f
    const val CALL_GAP_DP = 8f
    /** Quick answers and the text field under a message. */
    const val REPLY_H_DP = 96f
}

/** What the correction made of the rectangle that Android reports for the camera. */
object CutoutShape {
    private const val MAX_PUNCH_DP = 80f

    /**
     * Some phones report a punch-hole as a rectangle that starts at the top edge of the screen and is taller
     * than wide: the hole plus the margin above it. Centring the pill on that rectangle puts it too high.
     * Then the hole is the square at the bottom of the rectangle.
     */
    fun hole(reported: CutoutRect, density: Float, raw: Boolean): CutoutRect {
        if (raw) return reported
        val touchesTop = reported.top <= 1
        val tall = reported.height > reported.width * 1.2f
        val small = reported.width <= MAX_PUNCH_DP * density
        return if (touchesTop && tall && small) {
            CutoutRect(reported.left, reported.bottom - reported.width, reported.right, reported.bottom)
        } else {
            reported
        }
    }
}

/** Pure geometry for the island, so the camera clearance can be unit tested. */
object IslandGeometry {

    /** [exact] says the cutout already is the hole (read from the display's cutout path), so the correction for padded rectangles is skipped. */
    fun layout(cutout: CutoutRect?, screenWidthPx: Int, density: Float, s: IslandSettings, exact: Boolean = false): IslandLayout {
        val hole = cutout?.takeUnless { it.isEmpty }?.let { if (exact) it else CutoutShape.hole(it, density, s.rawCutout) }
        val screenW = screenWidthPx / density
        val holeW = hole?.let { it.width / density } ?: 0f
        val holeH = hole?.let { it.height / density } ?: 0f
        val holeCx = hole?.let { it.centerX / density } ?: (screenW / 2f)
        val holeCy = hole?.let { it.centerY / density } ?: 0f
        val side = (screenW * 0.28f).coerceIn(24f, 180f)
        val center = when (s.anchor) {
            AnchorMode.AUTO -> holeCx
            AnchorMode.CENTER -> screenW / 2f
            AnchorMode.LEFT -> screenW / 2f - side
            AnchorMode.RIGHT -> screenW / 2f + side
        }
        var pill: Float
        var top: Float
        if (hole != null) {
            // Centred on the hole. When that would reach above the screen, the pill gets shorter instead of moving down.
            val wanted = min(max(holeH + 2 * IslandMetrics.PAD_V_DP, IslandMetrics.MIN_PILL_DP), IslandMetrics.MAX_PILL_DP)
            val covering = max(wanted, holeH + 4f)
            pill = max(min(covering, 2f * holeCy), holeH + 2f)
            top = max(0f, holeCy - pill / 2f)
        } else {
            pill = IslandMetrics.FALLBACK_PILL_DP
            top = IslandMetrics.FALLBACK_TOP_DP
        }
        // A height set in the editor wins; the pill stays centred on the hole.
        if (s.pillH > 0) {
            pill = s.pillH.toFloat()
            top = if (hole != null) max(0f, holeCy - pill / 2f) else IslandMetrics.FALLBACK_TOP_DP
        }
        return IslandLayout(
            centerShiftDp = center - screenW / 2f + s.offsetX,
            topDp = max(0f, top + s.offsetY),
            pillHeightDp = pill,
            gapDp = if (hole != null) holeW + 2 * s.gap else 0f,
            hasHole = hole != null,
        )
    }

    /** Width of one compact chip: its content plus the inset from the outer end of the pill. */
    fun chipWidthDp(c: ChipSpec, scalePercent: Int, pillHeightDp: Float): Float {
        if (c.empty) return 0f
        val k = scalePercent / 100f
        var content = 0f
        if (c.icon) content += IslandMetrics.ICON_DP
        if (c.chars > 0) {
            if (content > 0f) content += IslandMetrics.ICON_TEXT_GAP_DP
            content += IslandMetrics.CHAR_DP * min(c.chars, IslandMetrics.MAX_CHARS)
        }
        if (c.wave) {
            if (content > 0f) content += IslandMetrics.ICON_TEXT_GAP_DP
            content += IslandMetrics.WAVE_DP
        }
        if (c.ring) {
            if (content > 0f) content += IslandMetrics.ICON_TEXT_GAP_DP
            content += IslandMetrics.RING_DP
        }
        content *= k
        val inset = if (c.icon) max(4f, (pillHeightDp - IslandMetrics.ICON_DP * k) / 2f) else IslandMetrics.TEXT_INSET_DP
        return inset + content
    }

    fun expandedWidthDp(screenWidthDp: Float, scalePercent: Int, chosenW: Int = 0): Float =
        if (chosenW > 0) {
            // A chosen width may come closer to the sides than the automatic one, but never leaves the screen.
            min(chosenW.toFloat(), screenWidthDp - 2 * IslandMetrics.CARD_EDGE_DP)
        } else {
            min(screenWidthDp - 2 * IslandMetrics.CARD_MARGIN_DP, IslandMetrics.CARD_MAX_DP * scalePercent / 100f)
        }

    private fun hasText(s: String) = s.isNotBlank()

    /** Messages and notification peeks show the app name on the title line instead of a line of its own. */
    fun subtitleOnTitleLine(a: IslandActivity): Boolean =
        a.kind == IslandKind.MESSAGE || a.kind == IslandKind.NOTIFICATION

    /** Height of a row with an icon and up to three text lines, used by live, navigation and notification cards. */
    fun richTextRowDp(a: IslandActivity): Float {
        var text = IslandMetrics.TITLE_H_DP
        if (hasText(a.subtitle) && !subtitleOnTitleLine(a)) text += IslandMetrics.SUB_H_DP
        if (hasText(a.body)) text += IslandMetrics.BODY2_H_DP
        return max(IslandMetrics.RICH_MIN_ROW_DP, text)
    }

    /** Height of the body under the camera row in the expanded state. */
    fun expandedBodyDp(a: IslandActivity): Float {
        val top = IslandMetrics.BODY_TOP_DP
        val bottom = IslandMetrics.BODY_BOTTOM_DP
        return when (a.kind) {
            IslandKind.MEDIA -> {
                var h = top + max(IslandMetrics.MEDIA_ART_DP, IslandMetrics.TITLE_H_DP + IslandMetrics.SUB_H_DP) + IslandMetrics.GAP_DP
                if ((a.media?.durationMs ?: 0L) > 0L) h += IslandMetrics.PROGRESS_H_DP
                if (a.actions.isNotEmpty()) h += IslandMetrics.CONTROLS_H_DP
                h + bottom
            }
            IslandKind.TIMER, IslandKind.ALARM -> top + IslandMetrics.TIME_ROW_H_DP + bottom
            IslandKind.CALL -> {
                var h = top + IslandMetrics.TITLE_H_DP + IslandMetrics.SUB_H_DP
                if (a.actions.isNotEmpty()) h += IslandMetrics.CALL_GAP_DP + IslandMetrics.ACTION_ROW_H_DP
                h + bottom
            }
            else -> {
                var h = top + richTextRowDp(a)
                if (a.progress != null) h += if (a.id == SystemEvents.TORCH_ID) 40f else IslandMetrics.BAR_H_DP
                if (a.actions.isNotEmpty()) h += IslandMetrics.ACTION_ROW_H_DP
                if (a.reply) h += IslandMetrics.REPLY_H_DP
                h + bottom
            }
        }
    }

    /** Height of the body of a message or notification peek. */
    fun alertBodyDp(a: IslandActivity): Float =
        IslandMetrics.BODY_TOP_DP + richTextRowDp(a) + IslandMetrics.BODY_BOTTOM_DP

    /** Keeps a window of the given width inside the screen. */
    fun clampCenterShift(shiftDp: Float, windowWidthDp: Float, screenWidthDp: Float, marginDp: Float = 4f): Float {
        val limit = max(0f, (screenWidthDp - windowWidthDp) / 2f - marginDp)
        return shiftDp.coerceIn(-limit, limit)
    }
}
