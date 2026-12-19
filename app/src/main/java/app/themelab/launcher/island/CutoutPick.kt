/*
 * Portions of this file are derived from Smart Island's util/CutoutPick.kt:
 *
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 *
 * Modified for ThemeLab: uses ThemeLab's CutoutRect, keeps only the portrait functions, and refine() returns
 * null instead of guessing when the display gives no usable cutout path (IslandGeometry then applies its own
 * correction).
 */
package app.themelab.launcher.island

import kotlin.math.abs

/** Picks the camera among the rectangles a display reports, and cuts it down to the real hole. Pure. */
object CutoutPick {
    const val MERGE_GAP_DP = 48f
    const val TOP_SLACK_DP = 4f

    /**
     * Rectangles that touch the top edge and lie close together are one camera; of those groups the one nearest
     * the middle of the screen wins. With nothing on the top edge, the highest rectangle is taken.
     */
    fun pick(rects: List<CutoutRect>, screenWidthPx: Int, density: Float): CutoutRect? {
        val real = rects.filter { !it.isEmpty }
        if (real.isEmpty()) return null
        val d = if (density > 0f) density else 1f
        val slack = (TOP_SLACK_DP * d).toInt()
        val gap = (MERGE_GAP_DP * d).toInt()
        val topRects = real.filter { it.top <= slack }.sortedBy { it.left }
        if (topRects.isEmpty()) return real.minByOrNull { it.top }
        val groups = ArrayList<CutoutRect>()
        for (r in topRects) {
            val last = groups.lastOrNull()
            if (last != null && r.left - last.right <= gap) {
                groups[groups.lastIndex] = CutoutRect(
                    minOf(last.left, r.left), minOf(last.top, r.top), maxOf(last.right, r.right), maxOf(last.bottom, r.bottom),
                )
            } else {
                groups.add(r)
            }
        }
        val centre = screenWidthPx / 2f
        return groups.minWithOrNull(
            compareBy<CutoutRect> { abs(it.centerX - centre) }.thenByDescending { it.width.toLong() * it.height.toLong() },
        )
    }

    /**
     * The reserved box that Android reports is often taller than the hole. The bounds of the cutout path are the
     * hole itself: the box cut down to them. Null when there are no path bounds or they miss the box.
     */
    fun refine(picked: CutoutRect, pathBounds: CutoutRect?): CutoutRect? {
        if (pathBounds == null) return null
        val l = maxOf(picked.left, pathBounds.left)
        val t = maxOf(picked.top, pathBounds.top)
        val r = minOf(picked.right, pathBounds.right)
        val b = minOf(picked.bottom, pathBounds.bottom)
        return if (r > l && b > t) CutoutRect(l, t, r, b) else null
    }
}
