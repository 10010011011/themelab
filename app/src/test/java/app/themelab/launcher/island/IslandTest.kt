package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandTest {
    private val d = 2.75f
    private val screenW = 1080 / d
    private val on = IslandSettings(enabled = true)
    private val hole = CutoutRect(505, 30, 575, 100)
    private val lay = IslandGeometry.layout(hole, 1080, d, on)

    private fun act(id: String, kind: IslandKind, at: Long, text: String = "", transient: Long = 0L) =
        IslandActivity(id, kind, Glyph.DOT, id, compactText = text, postedAt = at, transientMs = transient)

    private fun present(ui: IslandUiState, s: IslandSettings = on, layout: IslandLayout = lay, visible: Boolean = true) =
        IslandPresenter.present(ui, s, layout, screenW, visible)

    @Test
    fun centeredHoleHasClearanceAroundTheCamera() {
        assertEquals(0f, lay.centerShiftDp, 0.01f)
        assertEquals(70f / d + 8f, lay.pillHeightDp, 0.01f)
        assertEquals(70f / d + 8f, lay.gapDp, 0.01f)
        assertEquals(30f / d - 4f, lay.topDp, 0.01f)
        assertTrue(lay.hasHole)
    }

    @Test
    fun cornerHoleAndAnchorOverrides() {
        val left = IslandGeometry.layout(CutoutRect(100, 30, 170, 100), 1080, d, on)
        assertEquals(135f / d - screenW / 2f, left.centerShiftDp, 0.01f)
        val anchored = IslandGeometry.layout(hole, 1080, d, on.copy(anchor = AnchorMode.LEFT))
        assertEquals(-(screenW * 0.28f), anchored.centerShiftDp, 0.01f)
    }

    @Test
    fun noCutoutFallsBackToATopPill() {
        val none = IslandGeometry.layout(null, 1080, d, on)
        assertFalse(none.hasHole)
        assertEquals(28f, none.pillHeightDp, 0.01f)
        assertEquals(0f, none.gapDp, 0.01f)
        assertEquals(6f, none.topDp, 0.01f)
    }

    @Test
    fun offsetsAndClearanceAreApplied() {
        val off = IslandGeometry.layout(hole, 1080, d, on.copy(offsetX = 10, offsetY = -3, gap = 8))
        assertEquals(10f, off.centerShiftDp, 0.01f)
        assertEquals(30f / d - 4f - 3f, off.topDp, 0.01f)
        assertEquals(70f / d + 16f, off.gapDp, 0.01f)
        assertEquals(0f, IslandGeometry.layout(CutoutRect(505, 0, 575, 70), 1080, d, on.copy(offsetY = -60)).topDp, 0.01f)
    }

    @Test
    fun chipAndPillWidths() {
        assertEquals(34f, IslandGeometry.chipWidthDp("", 100), 0.01f)
        assertEquals(69f, IslandGeometry.chipWidthDp("12:34", 100), 0.01f)
        assertEquals(76f, IslandGeometry.chipWidthDp("1234567", 100), 0.01f)
        assertEquals(34f * 1.2f, IslandGeometry.chipWidthDp("", 120), 0.01f)
        assertEquals(lay.gapDp + 138f, IslandGeometry.collapsedWidthDp(lay, 34f, 69f), 0.01f)
        assertEquals(360f, IslandGeometry.expandedWidthDp(screenW, 100), 0.01f)
        assertEquals(screenW - 24f, IslandGeometry.expandedWidthDp(screenW, 150), 0.01f)
        assertEquals(10f, IslandGeometry.clampCenterShift(10f, 171.45f, screenW), 0.01f)
        assertEquals(-((screenW - 171.45f) / 2f - 4f), IslandGeometry.clampCenterShift(-147.27f, 171.45f, screenW), 0.02f)
    }

    @Test
    fun stackOrdersByPriorityThenRecencyAndPicksAlerts() {
        val list = listOf(
            act("m1", IslandKind.MEDIA, 10), act("call", IslandKind.CALL, 5), act("t", IslandKind.TIMER, 7),
            act("m2", IslandKind.MEDIA, 20), act("alert", IslandKind.CHARGING, 30, transient = 3000),
        )
        assertEquals(listOf("call", "t", "m2", "m1"), IslandStack.ordered(list).map { it.id })
        assertEquals("alert", IslandStack.alert(list)?.id)
        assertNull(IslandStack.alert(listOf(act("m", IslandKind.MEDIA, 1))))
        val one = act("m", IslandKind.MEDIA, 1)
        assertEquals(CompactSlots(one, one, 0), IslandStack.compact(listOf(one)))
        val compact = IslandStack.compact(IslandStack.ordered(list))
        assertEquals(Triple("call", "t", 2), Triple(compact.left?.id, compact.right?.id, compact.overflow))
        assertEquals(0, IslandStack.cycle(2, 1, 3))
        assertEquals(2, IslandStack.cycle(0, -1, 3))
        assertEquals(0, IslandStack.cycle(0, 1, 0))
        assertEquals(1, IslandStack.clampFocus(5, 2))
    }

    @Test
    fun presenterPicksTheRightPresentationAndSize() {
        val none = IslandUiState()
        assertEquals(PresentationKind.NONE, present(none, visible = false).kind)
        assertEquals(PresentationKind.NONE, present(none).kind)
        val idle = present(none, on.copy(idlePill = true))
        assertEquals(PresentationKind.IDLE, idle.kind)
        assertEquals(lay.gapDp + 28f, idle.widthDp, 0.01f)

        val timer = IslandUiState(listOf(act("t", IslandKind.TIMER, 1, "12:34")))
        assertEquals(lay.gapDp + 138f, present(timer).widthDp, 0.01f)
        val two = IslandUiState(listOf(act("t", IslandKind.TIMER, 1, "1:00"), act("m", IslandKind.MEDIA, 2)))
        val p2 = present(two)
        assertEquals(lay.gapDp + 2 * (34f + 7f * 4), p2.widthDp, 0.01f)
        assertEquals("t", p2.compact.left?.id)
        assertEquals("m", p2.compact.right?.id)

        val withAlert = IslandUiState(listOf(act("m", IslandKind.MEDIA, 1), act("chg", IslandKind.CHARGING, 5, "82%", 3500)))
        val alert = present(withAlert)
        assertEquals(PresentationKind.ALERT, alert.kind)
        assertEquals(lay.pillHeightDp + 40f, alert.heightDp, 0.01f)
        assertEquals(260f, alert.widthDp, 0.01f)

        val dot = present(timer.copy(mode = IslandMode.HIDDEN))
        assertEquals(PresentationKind.DOT, dot.kind)
        assertEquals(28f, dot.widthDp, 0.01f)
        assertEquals(lay.gapDp / 2f + 16f, dot.centerShiftDp, 0.01f)
        assertEquals(PresentationKind.NONE, present(none.copy(mode = IslandMode.HIDDEN)).kind)

        val withActions = act("m", IslandKind.MEDIA, 1).copy(subtitle = "x", actions = listOf(IslandAction("p", Glyph.PLAY, "Play")))
        val expanded = present(IslandUiState(listOf(withActions), IslandMode.EXPANDED))
        assertEquals(PresentationKind.EXPANDED, expanded.kind)
        assertEquals(360f, expanded.widthDp, 0.01f)
        assertEquals(lay.pillHeightDp + 12f + 22f + 12f + 18f + 52f, expanded.heightDp, 0.01f)
        assertEquals(0f, expanded.centerShiftDp, 0.01f)
        assertEquals(PresentationKind.NONE, present(none.copy(mode = IslandMode.EXPANDED)).kind)

        val corner = IslandGeometry.layout(CutoutRect(60, 30, 130, 100), 1080, d, on)
        val pc = present(timer, layout = corner)
        assertTrue(kotlin.math.abs(pc.centerShiftDp) <= (screenW - pc.widthDp) / 2f)
    }

    @Test
    fun settingsCodecRoundTripsAndClamps() {
        val st = IslandSettings(true, true, true, false, AnchorMode.RIGHT, -7, 9, 11, 120)
        assertEquals(st, IslandSettingsCodec.decode(IslandSettingsCodec.encode(st)))
        assertNull(IslandSettingsCodec.decode("enabled=1\n"))
        assertEquals(
            IslandSettings(offsetX = 60, scale = 70),
            IslandSettingsCodec.decode("themelab-island v1\noffsetX=999\nscale=1\nbogus\nanchor=NOPE\n"),
        )
    }
}
