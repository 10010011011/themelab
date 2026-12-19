/*
 * Portions of this file are derived from Smart Island's util/CameraCutoutDetector.kt (detect()):
 *
 * Smart Island (2026)
 * © Animesh Gupta — github.com/agupta07505
 * Licensed under the GNU GPL v3 License
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 *
 * Modified for ThemeLab: reads the portrait camera only, returns ThemeLab's CutoutRect and says where the answer came from.
 */
package app.themelab.launcher.island

import android.content.Context
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.view.Display
import kotlin.math.ceil
import kotlin.math.floor

/** The camera as the display reports it. [exact] means [rect] is the hole itself, cut down to the cutout path. */
data class CutoutReading(val rect: CutoutRect, val exact: Boolean, val source: String)

/** Reads the camera from the display's own cutout, which phones report more reliably than the window insets. */
object CutoutReader {
    fun fromDisplay(context: Context, screenWidthPx: Int, density: Float): CutoutReading? {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val cutout = display.cutout ?: return null
        val rects = cutout.boundingRects.map { CutoutRect(it.left, it.top, it.right, it.bottom) }
        val picked = CutoutPick.pick(rects, screenWidthPx, density) ?: return null
        // The reserved box is often taller than the hole; the bounds of the cutout path are the hole itself.
        val path = cutout.cutoutPath
        val bounds = if (path == null) {
            null
        } else {
            val b = RectF()
            path.computeBounds(b, true)
            if (b.isEmpty) null else CutoutRect(floor(b.left).toInt(), floor(b.top).toInt(), ceil(b.right).toInt(), ceil(b.bottom).toInt())
        }
        val hole = CutoutPick.refine(picked, bounds)
        return if (hole != null) {
            CutoutReading(hole, true, "display cutout path")
        } else {
            CutoutReading(picked, false, "display cutout rectangle")
        }
    }
}
