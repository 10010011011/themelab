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
        val style = IslandStyle.of(a)
        return when {
            style.trail == Trail.WAVE -> ChipSpec(wave = true)
            style.trail == Trail.CAPSULE -> ChipSpec(chars = style.value.length + 2)
            style.trail == Trail.BATTERY -> ChipSpec(chars = style.value.length + 4)
            a.kind == IslandKind.MEDIA -> ChipSpec(wave = true)
            clock != null -> ChipSpec(chars = IslandFormat.clockChars(clock.valueMs(nowMs)))
            a.compactText.isNotEmpty() -> ChipSpec(chars = min(a.compactText.length, IslandMetrics.MAX_CHARS))
            a.progress != null -> ChipSpec(ring = true)
            else -> ChipSpec()
        }
    }

    /** Left of the camera when one activity is shown: its icon. */
    fun leading(a: IslandActivity): ChipSpec = if (a.id == SystemEvents.CHARGING_ID) ChipSpec(chars = a.title.length) else ChipSpec(icon = true)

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
    val bubbleLeft: Boolean = false,
) {
    val split get() = kind == PresentationKind.COLLAPSED && count >= 2
    val bubbleW get() = if (split) heightDp else 0f
    val bubbleSpace get() = if (split) bubbleW + IslandPresenter.BUBBLE_GAP else 0f

    fun compactAt(xDp: Float): IslandActivity? {
        val secondary = split && if (bubbleLeft) xDp <= bubbleSpace else xDp >= widthDp - bubbleSpace
        return if (secondary) compact.right else compact.left
    }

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
    const val BUBBLE_GAP = 5f

    /** Room on each side of the camera for "Tue 22" and "100%". */
    const val IDLE_CHARS = 6

    /** Width of the pill at rest: the camera clearance plus a margin on each side, or the width set in the editor (never narrower than the clearance). */
    fun restingWidthDp(layout: IslandLayout, s: IslandSettings): Float =
        if (s.pillW > 0) max(s.pillW.toFloat(), layout.gapDp) else layout.gapDp + 2 * IDLE_SIDE_DP

    private val LIVE_KINDS = setOf(
        IslandKind.MEDIA, IslandKind.TIMER, IslandKind.ALARM, IslandKind.CALL, IslandKind.NAVIGATION, IslandKind.LIVE,
    )

    /**
     * The long pill, where the camera sits in the middle and no width of the person's own is set. Quiet markers and
     * connected earbuds stay short: they can be there for hours and would hide the status icons all that time.
     */
    private fun longWidthDp(a: IslandActivity, alert: Boolean, split: Boolean, layout: IslandLayout, s: IslandSettings, screen: Float): Float {
        val live = alert || a.kind in LIVE_KINDS || a.id == SystemEvents.MIC_ID
        if (!s.wideLive || !live || s.pillW > 0 || abs(layout.centerShiftDp) > screen * 0.05f) return 0f
        return if (split) min(screen * 0.46f, 196f) else min(screen * 0.56f, 236f)
    }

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
        // An arriving banner must not dispose an open reply field, player or slider.
        val alert = if (ui.mode == IslandMode.EXPANDED && ordered.isNotEmpty()) null else IslandStack.alert(shown)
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
                val two = ordered.size >= 2
                val l = IslandChips.leading(left!!)
                val r = IslandChips.trailing(left, nowMs)
                val main = maxOf(
                    layout.gapDp + 2 * max(chipW(l), chipW(r)), if (s.pillW > 0) restingWidthDp(layout, s) else 0f,
                    longWidthDp(left, false, two, layout, s, screenWidthDp),
                )
                val extra = if (two) pillH + BUBBLE_GAP else 0f
                val w = min(screenWidthDp - 8f, main + extra)
                // Keep the camera in the main piece. A right-edge punch hole has room only on its left.
                // Prefer the chosen side, but never let the split cross an edge-mounted lens.
                val clearance = (screenWidthDp - layout.gapDp) / 2f - extra - 8f
                val flip = two && (layout.centerShiftDp > clearance ||
                    (s.bubbleSide == Side.LEFT && layout.centerShiftDp >= -clearance))
                val center = layout.centerShiftDp + if (flip) -extra / 2 else extra / 2
                base(w, pillH, IslandGeometry.clampCenterShift(center, w, screenWidthDp)).copy(bubbleLeft = flip)
            }
            PresentationKind.ALERT -> {
                val a = alert!!
                val rich = a.kind == IslandKind.MESSAGE || a.kind == IslandKind.NOTIFICATION
                val card = IslandGeometry.expandedWidthDp(screenWidthDp, s.scale, s.cardW)
                val style = IslandStyle.of(a)
                if (style.slim) {
                    val side = max(chipW(ChipSpec(icon = true, chars = style.label.length)), chipW(IslandChips.trailing(a, nowMs)))
                    val w = min(card, maxOf(restingWidthDp(layout, s), layout.gapDp + 2 * side, longWidthDp(a, true, false, layout, s, screenWidthDp)))
                    base(w, pillH, shifted(w))
                } else if (rich) {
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
