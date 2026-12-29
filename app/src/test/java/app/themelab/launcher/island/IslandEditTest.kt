package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandEditTest {
    private val d = 2.75f
    private val screenW = 1080 / d
    private val now = 1_000_000L
    // Short pill: the width tests here are about contents and the width the person set.
    private val on = IslandSettings(enabled = true, wideLive = false)
    private val hole = CutoutRect(505, 30, 575, 100)
    private val lay = IslandGeometry.layout(hole, 1080, d, on)

    @Test
    fun movingAndNudgingStayInsideTheLimits() {
        val lim = IslandEdit.limits(lay, IslandPresenter.restingWidthDp(lay, on), screenW)
        val e = IslandEdit.move(IslandEdit.reset(), 5f, -3f, lim)
        assertEquals(5f, e.offsetX, 0.001f)
        assertEquals(-3f, e.offsetY, 0.001f)
        val far = IslandEdit.move(IslandEdit.reset(), 9999f, 9999f, lim)
        assertEquals(60f, far.offsetX, 0.001f)
        assertEquals(60f, far.offsetY, 0.001f)
        val up = IslandEdit.move(IslandEdit.reset(), -9999f, -9999f, lim)
        assertEquals(-60f, up.offsetX, 0.001f)
        // The pill never leaves the top of the screen.
        assertEquals(-lay.topDp, up.offsetY, 0.001f)
    }

    @Test
    fun aPillNextToTheScreenEdgeCannotBeDraggedOffIt() {
        val corner = IslandGeometry.layout(CutoutRect(60, 30, 130, 100), 1080, d, on)
        val w = IslandPresenter.restingWidthDp(corner, on)
        val lim = IslandEdit.limits(corner, w, screenW)
        assertEquals(w / 2f - screenW / 2f - corner.centerShiftDp, lim.minX, 0.001f)
        assertTrue(lim.minX > -60f)
        assertTrue(lim.minX <= 0f && lim.maxX >= 0f)
    }

    @Test
    fun applyRoundsAndKeepsAutomaticSizesAtZero() {
        val s = IslandEdit.apply(on, IslandEditState(4.6f, -2.4f, 0, 0))
        assertEquals(5, s.offsetX)
        assertEquals(-2, s.offsetY)
        assertEquals(0, s.pillW)
        assertEquals(0, s.pillH)
        val big = IslandEdit.apply(on, IslandEditState(500f, -500f, 9999, 3))
        assertEquals(60, big.offsetX)
        assertEquals(-60, big.offsetY)
        assertEquals(IslandEdit.MAX_W, big.pillW)
        assertEquals(IslandEdit.MIN_H, big.pillH)
        assertEquals(IslandEditState(0f, 0f, 0, 0), IslandEdit.reset())
        assertEquals(IslandEditState(3f, -4f, 80, 30), IslandEdit.from(on.copy(offsetX = 3, offsetY = -4, pillW = 80, pillH = 30)))
    }

    @Test
    fun heightSetInTheEditorKeepsThePillCenteredOnTheHole() {
        val auto = IslandGeometry.layout(hole, 1080, d, on)
        val set = IslandGeometry.layout(hole, 1080, d, on.copy(pillH = 30))
        assertEquals(37f, auto.pillHeightDp, 0.01f)
        assertEquals(30f, set.pillHeightDp, 0.01f)
        assertEquals(65f / d, set.topDp + 15f, 0.01f)
        // Without a camera the pill hangs from the top, whatever its height.
        val none = IslandGeometry.layout(null, 1080, d, on.copy(pillH = 40))
        assertEquals(40f, none.pillHeightDp, 0.01f)
        assertEquals(IslandMetrics.FALLBACK_TOP_DP, none.topDp, 0.01f)
    }

    @Test
    fun widthSetInTheEditorIsTheRestingWidthButNeverUncoversTheCamera() {
        val idle = on.copy(idlePill = true)
        assertEquals(lay.gapDp + 28f, IslandPresenter.restingWidthDp(lay, idle), 0.01f)
        assertEquals(90f, IslandPresenter.restingWidthDp(lay, idle.copy(pillW = 90)), 0.01f)
        assertEquals(lay.gapDp, IslandPresenter.restingWidthDp(lay, idle.copy(pillW = 24)), 0.01f)
        val p = IslandPresenter.present(IslandUiState(), idle.copy(pillW = 90), lay, screenW, true, now)
        assertEquals(PresentationKind.IDLE, p.kind)
        assertEquals(90f, p.widthDp, 0.01f)
        val range = IslandEdit.widthRange(lay.gapDp)
        assertEquals(lay.gapDp, range.start, 0.01f)
        assertEquals(260f, range.endInclusive, 0.01f)
    }

    @Test
    fun aCollapsedPillIsNeverNarrowerThanTheSetWidthButGrowsWithItsContent() {
        val clock = IslandActivity("t", IslandKind.TIMER, Glyph.TIMER, "Timer", clock = ClockSpec(now + 754_000L, true))
        val ui = IslandUiState(listOf(clock))
        val natural = IslandPresenter.present(ui, on, lay, screenW, true, now).widthDp
        assertEquals(lay.gapDp + 96f, natural, 0.01f)
        assertEquals(natural, IslandPresenter.present(ui, on.copy(pillW = 100), lay, screenW, true, now).widthDp, 0.01f)
        assertEquals(200f, IslandPresenter.present(ui, on.copy(pillW = 200), lay, screenW, true, now).widthDp, 0.01f)
    }

    @Test
    fun anExactHoleIsNotCorrectedAgain() {
        val padded = CutoutRect(505, 0, 575, 100)
        val exact = IslandGeometry.layout(padded, 1080, d, on, exact = true)
        val raw = IslandGeometry.layout(padded, 1080, d, on.copy(rawCutout = true))
        val smart = IslandGeometry.layout(padded, 1080, d, on)
        assertEquals(raw, exact)
        assertTrue(smart != exact)
    }

    @Test
    fun editorValuesSurviveTheSettingsFile() {
        val s = on.copy(pillW = 70, pillH = 28, offsetX = -4, offsetY = 3, showIndicator = false)
        assertEquals(s, IslandSettingsCodec.decode(IslandSettingsCodec.encode(s)))
        val clamped = IslandSettingsCodec.decode("themelab-island v1\nlayoutRev=2\npillW=9999\npillH=1\nindicator=0\n")!!
        assertEquals(IslandEdit.MAX_W, clamped.pillW)
        assertEquals(IslandEdit.MIN_H, clamped.pillH)
        assertFalse(clamped.showIndicator)
        assertEquals(0, IslandSettingsCodec.decode("themelab-island v1\nlayoutRev=2\npillW=0\npillH=-5\n")!!.pillH)
        // Older files have no marker switch: it is on.
        assertTrue(IslandSettingsCodec.decode("themelab-island v1\nlayoutRev=2\nenabled=1\n")!!.showIndicator)
    }
}
