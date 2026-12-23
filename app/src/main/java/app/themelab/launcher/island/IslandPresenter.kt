package app.themelab.launcher.island

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class PresentationKind { NONE, DOT, IDLE, COLLAPSED, ALERT, EXPANDED }

/** What sits on one side of the camera in the compact pill. */
data class ChipSpec(val icon: Boolean = false, val chars: Int = 0, val wave: Boolean = false, val ring: Boolean = false) {
    val empty: Boolean get() = !icon && chars == 0 && !wave && !ring
}

object IslandChips {
    /** Right of the camera when one activity is shown: its live value. */
    fun trailing(a: IslandActivity, nowMs: Long): ChipSpec {
        val clock = a.clock
        return when {
            a.kind == IslandKind.MEDIA -> ChipSpec(wave = true)
            clock != null -> ChipSpec(chars = IslandFormat.clockChars(clock.valueMs(nowMs)))
            a.compactText.isNotEmpty() -> ChipSpec(chars = min(a.compactText.length, IslandMetrics.MAX_CHARS))
            a.progress != null -> ChipSpec(ring = true)
            else -> ChipSpec()
        }
    }

    /** Left of the camera when one activity is shown: its icon. */
    fun leading(@Suppress("UNUSED_PARAMETER") a: IslandActivity): ChipSpec = ChipSpec(icon = true)

    /** With two activities each side shows an icon and, when there is one, its live value. */
    fun pair(a: IslandActivity, nowMs: Long): ChipSpec {
        val t = trailing(a, nowMs)
        return ChipSpec(icon = true, chars = t.chars, wave = t.wave, ring = t.ring)
    }
}

/** Everything the overlay needs to draw one frame, and everything the window needs to size itself. */
data class Presentation(
    val kind: PresentationKind,
    val widthDp: Float,
    val heightDp: Float,
    val centerShiftDp: Float,
    val compact: CompactSlots,
    val alert: IslandActivity?,
    val focused: IslandActivity?,
    val focusIndex: Int,
    val count: Int,
) {
    companion object {
        val NONE = Presentation(PresentationKind.NONE, 0f, 0f, 0f, CompactSlots(null, null, 0), null, null, 0, 0)
    }
}

object IslandPresenter {
    /** Touch target of the small dot that stands in for a hidden island. */
    const val DOT_DP = 28f
    const val IDLE_SIDE_DP = 14f
    const val SYSTEM_ALERT_BODY_DP = 40f
    const val SYSTEM_ALERT_WIDTH_DP = 260f
    const val DOTS_ROW_DP = 14f

    /** Room on each side of the camera for "Tue 22" and "100%". */
    const val IDLE_CHARS = 6

    /** Width of the pill at rest: the camera clearance plus a margin on each side, or the width set in the editor (never narrower than the clearance). */
    fun restingWidthDp(layout: IslandLayout, s: IslandSettings): Float =
        if (s.pillW > 0) max(s.pillW.toFloat(), layout.gapDp) else layout.gapDp + 2 * IDLE_SIDE_DP

    fun present(
        ui: IslandUiState,
        s: IslandSettings,
        layout: IslandLayout,
        screenWidthDp: Float,
        visible: Boolean,
        nowMs: Long = 0L,
        calibrating: Boolean = false,
    ): Presentation {
        val shown = ui.activities.filter { IslandStack.allowed(it, s) }
        val ordered = IslandStack.ordered(shown)
        val alert = IslandStack.alert(shown)
        val compact = IslandStack.compact(ordered)
        val focusIndex = IslandStack.clampFocus(ui.focus, ordered.size)
        val focused = ordered.getOrNull(focusIndex)
        val kind = when {
            !visible -> PresentationKind.NONE
            calibrating -> PresentationKind.IDLE
            alert != null -> PresentationKind.ALERT
            ui.mode == IslandMode.HIDDEN -> if (ordered.isNotEmpty()) PresentationKind.DOT else PresentationKind.NONE
            ui.mode == IslandMode.EXPANDED && focused != null -> PresentationKind.EXPANDED
            ordered.isNotEmpty() -> PresentationKind.COLLAPSED
            s.idlePill -> PresentationKind.IDLE
            else -> PresentationKind.NONE
        }
        val pillH = layout.pillHeightDp
        fun chipW(c: ChipSpec) = IslandGeometry.chipWidthDp(c, s.scale, pillH)
        fun base(width: Float, height: Float, shift: Float) =
            Presentation(kind, width, height, shift, compact, alert, focused, focusIndex, ordered.size)
        fun shifted(width: Float) = IslandGeometry.clampCenterShift(layout.centerShiftDp, width, screenWidthDp)

        return when (kind) {
            PresentationKind.NONE -> Presentation.NONE
            PresentationKind.DOT -> base(
                DOT_DP, DOT_DP,
                IslandGeometry.clampCenterShift(
                    layout.centerShiftDp + layout.gapDp / 2f + DOT_DP / 2f + 2f, DOT_DP, screenWidthDp,
                ),
            )
            PresentationKind.IDLE -> {
                val info = if (s.idleInfo && !calibrating) layout.gapDp + 2 * chipW(ChipSpec(chars = IDLE_CHARS)) else 0f
                val w = max(restingWidthDp(layout, s), info)
                base(w, pillH, shifted(w))
            }
            PresentationKind.COLLAPSED -> {
                val left = compact.left
                val right = compact.right
                val two = ordered.size >= 2
                val l = if (left == null) ChipSpec() else if (two) IslandChips.pair(left, nowMs) else IslandChips.leading(left)
                val r = if (right == null) ChipSpec() else if (two) IslandChips.pair(right, nowMs) else IslandChips.trailing(right, nowMs)
                // Never narrower than the width set in the editor; content can make it wider.
                val w = max(layout.gapDp + 2 * max(chipW(l), chipW(r)), if (s.pillW > 0) restingWidthDp(layout, s) else 0f)
                base(w, pillH, shifted(w))
            }
            PresentationKind.ALERT -> {
                val a = alert!!
                val rich = a.kind == IslandKind.MESSAGE || a.kind == IslandKind.NOTIFICATION
                val card = IslandGeometry.expandedWidthDp(screenWidthDp, s.scale, s.cardW)
                if (rich) {
                    base(card, pillH + IslandGeometry.alertBodyDp(a) + s.cardExtraH, 0f)
                } else {
                    val side = max(chipW(ChipSpec(icon = true)), chipW(IslandChips.trailing(a, nowMs)))
                    val w = max(layout.gapDp + 2 * side, min(card, SYSTEM_ALERT_WIDTH_DP * s.scale / 100f))
                    base(w, pillH + SYSTEM_ALERT_BODY_DP + s.cardExtraH / 2f, shifted(w))
                }
            }
            PresentationKind.EXPANDED -> {
                val w = IslandGeometry.expandedWidthDp(screenWidthDp, s.scale, s.cardW)
                val body = IslandGeometry.expandedBodyDp(focused!!) + s.cardExtraH + if (ordered.size > 1) DOTS_ROW_DP else 0f
                base(w, pillH + body, 0f)
            }
        }
    }

    /** True when the camera hole lies inside a card of this width centred on the screen. */
    fun holeInsideCard(layout: IslandLayout, cardWidthDp: Float): Boolean =
        layout.hasHole && abs(layout.centerShiftDp) <= cardWidthDp / 2f - layout.gapDp / 2f
}
