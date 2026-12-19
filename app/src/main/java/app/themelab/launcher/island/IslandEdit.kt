package app.themelab.launcher.island

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What the island editor holds while it is open. Offsets are in dp from where the island sits on its own; a size of 0 means automatic. */
data class IslandEditState(val offsetX: Float, val offsetY: Float, val pillW: Int, val pillH: Int)

/** How far the island may be moved from its own place, in dp. */
data class EditLimits(val minX: Float, val maxX: Float, val minY: Float, val maxY: Float)

/** The numbers and the maths behind the island editor (drag, nudge, sliders). Pure, so they can be tested. */
object IslandEdit {
    const val MAX_OFFSET = 60
    const val MIN_W = 24
    const val MAX_W = 260
    const val MIN_H = 16
    const val MAX_H = 64

    fun from(s: IslandSettings) = IslandEditState(s.offsetX.toFloat(), s.offsetY.toFloat(), s.pillW, s.pillH)

    fun reset() = IslandEditState(0f, 0f, 0, 0)

    /** The island may move up to [MAX_OFFSET] dp and never off the screen. Zero is always allowed. */
    fun limits(base: IslandLayout, pillWidthDp: Float, screenWidthDp: Float): EditLimits {
        val m = MAX_OFFSET.toFloat()
        val toLeftEdge = pillWidthDp / 2f - screenWidthDp / 2f - base.centerShiftDp
        val toRightEdge = screenWidthDp / 2f - pillWidthDp / 2f - base.centerShiftDp
        return EditLimits(
            minX = min(0f, max(-m, toLeftEdge)),
            maxX = max(0f, min(m, toRightEdge)),
            minY = min(0f, max(-m, -base.topDp)),
            maxY = m,
        )
    }

    /** A drag or a nudge, in dp. */
    fun move(e: IslandEditState, dxDp: Float, dyDp: Float, lim: EditLimits): IslandEditState = e.copy(
        offsetX = (e.offsetX + dxDp).coerceIn(lim.minX, lim.maxX),
        offsetY = (e.offsetY + dyDp).coerceIn(lim.minY, lim.maxY),
    )

    /** The settings with the editor's result in them: whole dp, inside the ranges, 0 kept as automatic. */
    fun apply(s: IslandSettings, e: IslandEditState): IslandSettings = s.copy(
        offsetX = e.offsetX.roundToInt().coerceIn(-MAX_OFFSET, MAX_OFFSET),
        offsetY = e.offsetY.roundToInt().coerceIn(-MAX_OFFSET, MAX_OFFSET),
        pillW = if (e.pillW > 0) e.pillW.coerceIn(MIN_W, MAX_W) else 0,
        pillH = if (e.pillH > 0) e.pillH.coerceIn(MIN_H, MAX_H) else 0,
    )

    /** The width slider runs from what the camera needs to the widest allowed. */
    fun widthRange(gapDp: Float): ClosedFloatingPointRange<Float> = max(MIN_W.toFloat(), gapDp)..MAX_W.toFloat()
}
