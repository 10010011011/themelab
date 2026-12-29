package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandTest {
    private val d = 2.75f
    private val screenW = 1080 / d
    private val card = screenW - 22f
    private val now = 1_000_000L
    // Short pill: these tests are about how the pill fits its contents. The long one has its own test.
    private val on = IslandSettings(enabled = true, wideLive = false)
    private val hole = CutoutRect(505, 30, 575, 100)
    private val lay = IslandGeometry.layout(hole, 1080, d, on)

    private fun act(id: String, kind: IslandKind, at: Long, text: String = "", transient: Long = 0L) =
        IslandActivity(id, kind, Glyph.DOT, id, compactText = text, postedAt = at, transientMs = transient)

    private fun present(
        ui: IslandUiState,
        s: IslandSettings = on,
        layout: IslandLayout = lay,
        visible: Boolean = true,
        calibrating: Boolean = false,
    ) = IslandPresenter.present(ui, s, layout, screenW, visible, now, calibrating)

    @Test
    fun centeredHoleHasClearanceAroundTheCamera() {
        assertEquals(0f, lay.centerShiftDp, 0.01f)
        // 70 px = 25.45 dp, plus 12 dp is 37.45; the pill is capped at 37 dp.
        assertEquals(37f, lay.pillHeightDp, 0.01f)
        assertEquals(70f / d + 8f, lay.gapDp, 0.01f)
        assertEquals(65f / d - 18.5f, lay.topDp, 0.01f)
        assertTrue(lay.hasHole)
    }

    @Test
    fun typicalPunchHoleGetsAPillCenteredOnIt() {
        val punch = IslandGeometry.layout(CutoutRect(515, 45, 565, 95), 1080, d, on)
        assertEquals(50f / d + 12f, punch.pillHeightDp, 0.01f)
        assertEquals(70f / d - (50f / d + 12f) / 2f, punch.topDp, 0.01f)
        // The middle of the pill is the middle of the hole (centre y is 70 px).
        assertEquals(70f / d, punch.topDp + punch.pillHeightDp / 2f, 0.01f)
    }

    @Test
    fun rectangleFromTheTopEdgeIsCorrectedToTheHole() {
        val padded = IslandGeometry.layout(CutoutRect(505, 0, 575, 100), 1080, d, on)
        assertEquals(lay.pillHeightDp, padded.pillHeightDp, 0.01f)
        assertEquals(lay.topDp, padded.topDp, 0.01f)
        val raw = IslandGeometry.layout(CutoutRect(505, 0, 575, 100), 1080, d, on.copy(rawCutout = true))
        assertEquals(0f, raw.topDp, 0.01f)
        assertEquals(100f / d + 2f, raw.pillHeightDp, 0.01f)
        assertEquals(CutoutRect(505, 30, 575, 100), CutoutShape.hole(CutoutRect(505, 0, 575, 100), d, false))
        assertEquals(CutoutRect(505, 0, 575, 70), CutoutShape.hole(CutoutRect(505, 0, 575, 70), d, false))
        assertEquals(CutoutRect(300, 0, 780, 90), CutoutShape.hole(CutoutRect(300, 0, 780, 90), d, false))
    }

    @Test
    fun cornerHoleAndAnchorOverrides() {
        val left = IslandGeometry.layout(CutoutRect(100, 30, 170, 100), 1080, d, on)
        assertEquals(135f / d - screenW / 2f, left.centerShiftDp, 0.01f)
        val anchored = IslandGeometry.layout(hole, 1080, d, on.copy(anchor = AnchorMode.LEFT))
        assertEquals(-(screenW * 0.28f), anchored.centerShiftDp, 0.01f)
        val right = IslandGeometry.layout(hole, 1080, d, on.copy(anchor = AnchorMode.RIGHT))
        assertEquals(screenW * 0.28f, right.centerShiftDp, 0.01f)
    }

    @Test
    fun noCutoutFallsBackToATopPill() {
        val none = IslandGeometry.layout(null, 1080, d, on)
        assertFalse(none.hasHole)
        assertEquals(32f, none.pillHeightDp, 0.01f)
        assertEquals(0f, none.gapDp, 0.01f)
        assertEquals(8f, none.topDp, 0.01f)
        assertEquals(0f, none.centerShiftDp, 0.01f)
    }

    @Test
    fun offsetsAndClearanceAreApplied() {
        val off = IslandGeometry.layout(hole, 1080, d, on.copy(offsetX = 10, offsetY = -3, gap = 8))
        assertEquals(10f, off.centerShiftDp, 0.01f)
        assertEquals(65f / d - 18.5f - 3f, off.topDp, 0.01f)
        assertEquals(70f / d + 16f, off.gapDp, 0.01f)
        assertEquals(0f, IslandGeometry.layout(CutoutRect(505, 0, 575, 70), 1080, d, on.copy(offsetY = -60)).topDp, 0.01f)
    }

    @Test
    fun chipAndCardWidths() {
        val p = 37f
        assertEquals(0f, IslandGeometry.chipWidthDp(ChipSpec(), 100, p), 0.01f)
        assertEquals(7.5f + 22f, IslandGeometry.chipWidthDp(ChipSpec(icon = true), 100, p), 0.01f)
        assertEquals(12f + 5 * 7.2f, IslandGeometry.chipWidthDp(ChipSpec(chars = 5), 100, p), 0.01f)
        assertEquals(12f + 20f, IslandGeometry.chipWidthDp(ChipSpec(wave = true), 100, p), 0.01f)
        assertEquals(7.5f + 22f + 5f + 36f, IslandGeometry.chipWidthDp(ChipSpec(icon = true, chars = 5), 100, p), 0.01f)
        assertEquals(12f + 8 * 7.2f, IslandGeometry.chipWidthDp(ChipSpec(chars = 20), 100, p), 0.01f)
        assertEquals(12f + 5 * 7.2f * 1.2f, IslandGeometry.chipWidthDp(ChipSpec(chars = 5), 120, p), 0.01f)
        assertEquals(371f, IslandGeometry.expandedWidthDp(500f, 100), 0.01f)
        assertEquals(card, IslandGeometry.expandedWidthDp(screenW, 100), 0.01f)
        assertEquals(card, IslandGeometry.expandedWidthDp(screenW, 150), 0.01f)
        assertEquals(10f, IslandGeometry.clampCenterShift(10f, 171.45f, screenW), 0.01f)
        assertEquals(-((screenW - 171.45f) / 2f - 4f), IslandGeometry.clampCenterShift(-147.27f, 171.45f, screenW), 0.02f)
    }

    @Test
    fun chipsPickWhatToShow() {
        val timer = IslandActivity("t", IslandKind.TIMER, Glyph.TIMER, "Timer", clock = ClockSpec(now + 754_000L, true))
        assertEquals(ChipSpec(chars = 5), IslandChips.trailing(timer, now))
        assertEquals(ChipSpec(chars = 7), IslandChips.trailing(timer.copy(clock = ClockSpec(now + 3_700_000L, true)), now))
        val music = IslandActivity("m", IslandKind.MEDIA, Glyph.NOTE, "Song")
        assertEquals(ChipSpec(wave = true), IslandChips.trailing(music, now))
        val battery = IslandActivity("b", IslandKind.CHARGING, Glyph.BOLT, "Charging", compactText = "82%")
        assertEquals(ChipSpec(chars = 3), IslandChips.trailing(battery, now))
        assertEquals(ChipSpec(ring = true), IslandChips.trailing(battery.copy(compactText = "", progress = 0.5f), now))
        assertEquals(ChipSpec(), IslandChips.trailing(battery.copy(compactText = ""), now))
        assertEquals(ChipSpec(icon = true, chars = 3), IslandChips.pair(battery, now))
        assertEquals(ChipSpec(icon = true, wave = true), IslandChips.pair(music, now))
    }

    @Test
    fun stackOrdersByPriorityThenRecencyAndPicksAlerts() {
        val list = listOf(
            act("m1", IslandKind.MEDIA, 10), act("call", IslandKind.CALL, 5), act("t", IslandKind.TIMER, 7),
            act("m2", IslandKind.MEDIA, 20), act("alert", IslandKind.CHARGING, 30, transient = 3000),
            act("nav", IslandKind.NAVIGATION, 1),
        )
        assertEquals(listOf("call", "t", "nav", "m2", "m1"), IslandStack.ordered(list).map { it.id })
        assertEquals("alert", IslandStack.alert(list)?.id)
        assertNull(IslandStack.alert(listOf(act("m", IslandKind.MEDIA, 1))))
        val one = act("m", IslandKind.MEDIA, 1)
        assertEquals(CompactSlots(one, one, 0), IslandStack.compact(listOf(one)))
        val compact = IslandStack.compact(IslandStack.ordered(list))
        assertEquals(Triple("call", "t", 3), Triple(compact.left?.id, compact.right?.id, compact.overflow))
        assertEquals(0, IslandStack.cycle(2, 1, 3))
        assertEquals(2, IslandStack.cycle(0, -1, 3))
        assertEquals(0, IslandStack.cycle(0, 1, 0))
        assertEquals(1, IslandStack.clampFocus(5, 2))
    }

    @Test
    fun settingsDecideWhatMayShow() {
        val timer = act("t", IslandKind.TIMER, 1)
        assertTrue(IslandStack.allowed(timer, on))
        assertFalse(IslandStack.allowed(timer, on.copy(showTimers = false)))
        assertFalse(IslandStack.allowed(act("m", IslandKind.MESSAGE, 1), on.copy(showMessages = false)))
        assertFalse(IslandStack.allowed(act("o", IslandKind.NOTIFICATION, 1), on))
        assertTrue(IslandStack.allowed(act("c", IslandKind.CHARGING, 1), on.copy(showTimers = false, showMedia = false)))
        val fromApp = timer.copy(pkg = "com.example.app")
        assertFalse(IslandStack.allowed(fromApp, on.copy(blocked = setOf("com.example.app"))))
        assertTrue(IslandStack.allowed(fromApp, on.copy(blocked = setOf("com.other"))))
    }

    @Test
    fun presenterPicksTheRightPresentationAndSize() {
        val none = IslandUiState()
        assertEquals(PresentationKind.NONE, present(none, visible = false).kind)
        assertEquals(PresentationKind.NONE, present(none).kind)
        val idle = present(none, on.copy(idlePill = true))
        assertEquals(PresentationKind.IDLE, idle.kind)
        assertEquals(lay.gapDp + 28f, idle.widthDp, 0.01f)
        assertEquals(37f, idle.heightDp, 0.01f)
        assertEquals(PresentationKind.IDLE, present(none, calibrating = true).kind)

        val clock = IslandActivity("t", IslandKind.TIMER, Glyph.TIMER, "Timer", clock = ClockSpec(now + 754_000L, true))
        val timer = IslandUiState(listOf(clock))
        // Icon on the left (29.5 dp), "12:34" on the right (12 + 5 x 7.2 = 48 dp): both sides use the wider one.
        assertEquals(lay.gapDp + 96f, present(timer).widthDp, 0.01f)
        val two = IslandUiState(listOf(act("t", IslandKind.TIMER, 1, "1:00"), act("m", IslandKind.MEDIA, 2)))
        val p2 = present(two)
        // The camera stays in the timer pill. Music is a separate circle on its right.
        assertEquals(lay.gapDp + 2 * 40.8f + 37f + IslandPresenter.BUBBLE_GAP, p2.widthDp, 0.01f)
        assertEquals(21f, p2.centerShiftDp, 0.01f)
        assertEquals("t", p2.compactAt(p2.widthDp - 46f)?.id)
        assertEquals("m", p2.compactAt(p2.widthDp - 18f)?.id)
        assertEquals("t", p2.compact.left?.id)
        assertEquals("m", p2.compact.right?.id)

        val withAlert = IslandUiState(listOf(act("m", IslandKind.MEDIA, 1), act("chg", IslandKind.CHARGING, 5, "82%", 3500)))
        val alert = present(withAlert)
        assertEquals(PresentationKind.ALERT, alert.kind)
        assertEquals(37f + 40f, alert.heightDp, 0.01f)
        assertEquals(260f, alert.widthDp, 0.01f)

        val message = IslandActivity(
            "msg", IslandKind.MESSAGE, Glyph.MESSAGE, "Alex", subtitle = "Messages", body = "Hello there", transientMs = 6000L, postedAt = 9,
        )
        val rich = present(IslandUiState(listOf(message)))
        assertEquals(PresentationKind.ALERT, rich.kind)
        assertEquals(card, rich.widthDp, 0.01f)
        assertEquals(37f + 4f + 54f + 10f, rich.heightDp, 0.01f)
        assertEquals(0f, rich.centerShiftDp, 0.01f)
        assertEquals(37f + 4f + 44f + 10f, present(IslandUiState(listOf(message.copy(body = "")))).heightDp, 0.01f)

        val dot = present(timer.copy(mode = IslandMode.HIDDEN))
        assertEquals(PresentationKind.DOT, dot.kind)
        assertEquals(28f, dot.widthDp, 0.01f)
        assertEquals(lay.gapDp / 2f + 16f, dot.centerShiftDp, 0.01f)
        assertEquals(PresentationKind.NONE, present(none.copy(mode = IslandMode.HIDDEN)).kind)

        val corner = IslandGeometry.layout(CutoutRect(60, 30, 130, 100), 1080, d, on)
        val pc = present(timer, layout = corner)
        assertTrue(kotlin.math.abs(pc.centerShiftDp) <= (screenW - pc.widthDp) / 2f)
    }

    @Test
    fun expandedCardsFitTheirContent() {
        val song = IslandActivity(
            "m", IslandKind.MEDIA, Glyph.NOTE, "Song", subtitle = "x",
            media = MediaSpec(true, 0L, 200_000L, 1f, 0L), actions = listOf(IslandAction("p", Glyph.PLAY, "Play")),
        )
        val expanded = present(IslandUiState(listOf(song), IslandMode.EXPANDED))
        assertEquals(PresentationKind.EXPANDED, expanded.kind)
        assertEquals(card, expanded.widthDp, 0.01f)
        // 4 + art tile 56 + 4 + progress 22 + controls 44 + 10 = 140.
        assertEquals(37f + 140f, expanded.heightDp, 0.01f)
        assertEquals(0f, expanded.centerShiftDp, 0.01f)
        assertEquals(37f + 118f, present(IslandUiState(listOf(song.copy(media = null)), IslandMode.EXPANDED)).heightDp, 0.01f)

        val timer = IslandActivity("t", IslandKind.TIMER, Glyph.TIMER, "Timer", clock = ClockSpec(now + 60_000L, true))
        assertEquals(37f + 70f, present(IslandUiState(listOf(timer), IslandMode.EXPANDED)).heightDp, 0.01f)

        val call = IslandActivity(
            "c", IslandKind.CALL, Glyph.PHONE, "Sam", subtitle = "Incoming call",
            actions = listOf(IslandAction("decline", Glyph.HANGUP, "Decline"), IslandAction("answer", Glyph.PHONE, "Answer")),
        )
        assertEquals(37f + 106f, present(IslandUiState(listOf(call), IslandMode.EXPANDED)).heightDp, 0.01f)
        assertEquals(37f + 50f, present(IslandUiState(listOf(call.copy(actions = emptyList())), IslandMode.EXPANDED)).heightDp, 0.01f)

        val live = IslandActivity(
            "l", IslandKind.LIVE, Glyph.DOT, "Arriving", subtitle = "3 min", progress = 0.4f,
            actions = listOf(IslandAction("btn:0", Glyph.DOT, "Contact", text = true)),
        )
        assertEquals(37f + 124f, present(IslandUiState(listOf(live), IslandMode.EXPANDED)).heightDp, 0.01f)

        // Two activities add the row of dots; the timer (priority 60) is shown first.
        val both = present(IslandUiState(listOf(song, timer), IslandMode.EXPANDED))
        assertEquals("t", both.focused?.id)
        assertEquals(37f + 70f + 14f, both.heightDp, 0.01f)
        assertEquals(PresentationKind.NONE, present(IslandUiState(mode = IslandMode.EXPANDED)).kind)
    }

    @Test
    fun holeInsideCardOnlyWhenTheCardCoversIt() {
        assertTrue(IslandPresenter.holeInsideCard(lay, card))
        val corner = IslandGeometry.layout(CutoutRect(100, 30, 170, 100), 1080, d, on)
        assertTrue(IslandPresenter.holeInsideCard(corner, card))
        assertFalse(IslandPresenter.holeInsideCard(corner, 200f))
        assertFalse(IslandPresenter.holeInsideCard(IslandGeometry.layout(null, 1080, d, on), card))
    }

    @Test
    fun clockAndMediaSpecsRunOnTheirOwn() {
        val down = ClockSpec(1_000_000L, true)
        assertEquals(600_000L, down.valueMs(400_000L))
        assertEquals(0L, down.valueMs(1_200_000L))
        val up = ClockSpec(100_000L, false)
        assertEquals(60_000L, up.valueMs(160_000L))
        assertEquals(0L, up.valueMs(50_000L))
        assertEquals(42_000L, ClockSpec(0L, true, running = false, frozenMs = 42_000L).valueMs(9_999_999L))
        val m = MediaSpec(true, 10_000L, 200_000L, 1f, 1_000L)
        assertEquals(13_000L, m.positionAt(4_000L))
        assertEquals(16_000L, m.copy(speed = 2f).positionAt(4_000L))
        assertEquals(10_000L, m.copy(playing = false).positionAt(4_000L))
        assertEquals(200_000L, m.positionAt(9_000_000L))
        assertEquals(0.065f, m.fractionAt(4_000L)!!, 0.0001f)
        assertNull(m.copy(durationMs = 0L).fractionAt(4_000L))
    }

    @Test
    fun clockTextAndParsing() {
        assertEquals("12:34", IslandFormat.clock(754_000L))
        assertEquals("0:00", IslandFormat.clock(0L))
        assertEquals("0:00", IslandFormat.clock(-5L))
        assertEquals("0:59", IslandFormat.clock(59_999L))
        assertEquals("1:02:03", IslandFormat.clock(3_723_000L))
        assertEquals(5, IslandFormat.clockChars(3_599_999L))
        assertEquals(7, IslandFormat.clockChars(3_600_000L))
        assertEquals(192_000L, IslandFormat.parseClock("Paused 3:12"))
        assertEquals(3_723_000L, IslandFormat.parseClock("1:02:03"))
        assertEquals(754_000L, IslandFormat.parseClock("12:34 left"))
        assertNull(IslandFormat.parseClock("no time here"))
        assertNull(IslandFormat.parseClock("3:75"))
    }

    @Test
    fun settingsCodecRoundTripsAndClamps() {
        val st = IslandSettings(
            enabled = true, idlePill = true, demo = true, haptics = false, anchor = AnchorMode.RIGHT,
            offsetX = -7, offsetY = 9, gap = 11, scale = 120, rawCutout = true,
            showTimers = false, showMessages = false, showCalls = false, showMedia = false, showLive = false,
            showProgress = true, showOther = true,
            blocked = setOf("b.pkg", "a.pkg"), liveApps = setOf("c.pkg"),
        )
        assertEquals(st, IslandSettingsCodec.decode(IslandSettingsCodec.encode(st)))
        assertEquals(IslandSettings(), IslandSettingsCodec.decode(IslandSettingsCodec.encode(IslandSettings())))
        assertNull(IslandSettingsCodec.decode("enabled=1\n"))
        assertEquals(
            IslandSettings(offsetX = 60, scale = 70),
            IslandSettingsCodec.decode("themelab-island v1\nlayoutRev=2\noffsetX=999\nscale=1\nbogus\nanchor=NOPE\n"),
        )
        // A file from before the placement rework keeps its choices but loses its offsets.
        assertEquals(
            IslandSettings(enabled = true, anchor = AnchorMode.LEFT),
            IslandSettingsCodec.decode("themelab-island v1\nenabled=1\nanchor=LEFT\noffsetX=12\noffsetY=-5\n"),
        )
    }
}
