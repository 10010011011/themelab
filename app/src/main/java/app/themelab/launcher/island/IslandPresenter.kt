package app.themelab.launcher.island

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class PresentationKind { NONE, DOT, IDLE, COLLAPSED, ALERT, EXPANDED }

/** Everything the overlay needs to draw one frame, and everything the window needs to size itself. */
data class Presentation(
    val kind: PresentationKind,
    val widthDp: Float,
    val heightDp: Float,
    val centerShiftDp: Float,
    /** Width of the area on each side of the camera in the top row. */
    val sideDp: Float,
    val compact: CompactSlots,
    val alert: IslandActivity?,
    val focused: IslandActivity?,
    val focusIndex: Int,
    val count: Int,
) {
    companion object {
        val NONE = Presentation(
            PresentationKind.NONE, 0f, 0f, 0f, 0f, CompactSlots(null, null, 0), null, null, 0, 0,
        )
    }
}

object IslandPresenter {
    /** Touch target of the small dot that stands in for a hidden island. */
    const val DOT_DP = 28f
    const val IDLE_SIDE_DP = 14f
    const val ALERT_BODY_DP = 40f
    const val ALERT_WIDTH_DP = 260f
    const val DOTS_ROW_DP = 14f

    fun present(
        ui: IslandUiState,
        s: IslandSettings,
        layout: IslandLayout,
        screenWidthDp: Float,
        visible: Boolean,
    ): Presentation {
        val ordered = IslandStack.ordered(ui.activities)
        val alert = IslandStack.alert(ui.activities)
        val compact = IslandStack.compact(ordered)
        val focusIndex = IslandStack.clampFocus(ui.focus, ordered.size)
        val focused = ordered.getOrNull(focusIndex)
        val two = ordered.size >= 2
        val leftText = if (two) compact.left?.compactText.orEmpty() else ""
        val rightText = compact.right?.compactText.orEmpty()
        val side = max(IslandGeometry.chipWidthDp(leftText, s.scale), IslandGeometry.chipWidthDp(rightText, s.scale))
        val kind = when {
            !visible -> PresentationKind.NONE
            alert != null -> PresentationKind.ALERT
            ui.mode == IslandMode.HIDDEN -> if (ordered.isNotEmpty()) PresentationKind.DOT else PresentationKind.NONE
            ui.mode == IslandMode.EXPANDED && focused != null -> PresentationKind.EXPANDED
            ordered.isNotEmpty() -> PresentationKind.COLLAPSED
            s.idlePill -> PresentationKind.IDLE
            else -> PresentationKind.NONE
        }
        fun base(
            width: Float,
            height: Float,
            shift: Float,
            sideDp: Float,
        ) = Presentation(kind, width, height, shift, sideDp, compact, alert, focused, focusIndex, ordered.size)

        return when (kind) {
            PresentationKind.NONE -> Presentation.NONE
            PresentationKind.DOT -> base(
                DOT_DP, DOT_DP,
                IslandGeometry.clampCenterShift(
                    layout.centerShiftDp + layout.gapDp / 2f + DOT_DP / 2f + 2f, DOT_DP, screenWidthDp,
                ),
                0f,
            )
            PresentationKind.IDLE -> {
                val w = layout.gapDp + 2 * IDLE_SIDE_DP
                base(w, layout.pillHeightDp, IslandGeometry.clampCenterShift(layout.centerShiftDp, w, screenWidthDp), IDLE_SIDE_DP)
            }
            PresentationKind.COLLAPSED -> {
                val w = layout.gapDp + 2 * side
                base(w, layout.pillHeightDp, IslandGeometry.clampCenterShift(layout.centerShiftDp, w, screenWidthDp), side)
            }
            PresentationKind.ALERT -> {
                val alertSide = max(IslandGeometry.chipWidthDp("", s.scale), IslandGeometry.chipWidthDp(alert?.compactText.orEmpty(), s.scale))
                val w = max(layout.gapDp + 2 * alertSide, min(IslandGeometry.expandedWidthDp(screenWidthDp, s.scale), ALERT_WIDTH_DP * s.scale / 100f))
                base(w, layout.pillHeightDp + ALERT_BODY_DP, IslandGeometry.clampCenterShift(layout.centerShiftDp, w, screenWidthDp), alertSide)
            }
            PresentationKind.EXPANDED -> {
                val w = IslandGeometry.expandedWidthDp(screenWidthDp, s.scale)
                val body = IslandGeometry.expandedBodyDp(focused!!) + if (ordered.size > 1) DOTS_ROW_DP else 0f
                base(w, layout.pillHeightDp + body, 0f, side)
            }
        }
    }

    /** True when the camera hole lies inside a card of this width centred on the screen. */
    fun holeInsideCard(layout: IslandLayout, cardWidthDp: Float): Boolean =
        layout.hasHole && abs(layout.centerShiftDp) <= cardWidthDp / 2f - layout.gapDp / 2f
}
