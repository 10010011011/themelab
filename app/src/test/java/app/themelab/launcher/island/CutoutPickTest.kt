package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CutoutPickTest {
    private val d = 2.75f

    @Test
    fun theGroupNearestTheMiddleOfTheTopEdgeIsTheCamera() {
        val corner = CutoutRect(40, 0, 100, 60)
        val centre = CutoutRect(505, 0, 575, 100)
        assertEquals(centre, CutoutPick.pick(listOf(corner, centre), 1080, d))
        assertEquals(corner, CutoutPick.pick(listOf(corner), 1080, d))
    }

    @Test
    fun rectanglesCloseTogetherAreOneCamera() {
        val a = CutoutRect(500, 0, 540, 80)
        val b = CutoutRect(560, 0, 600, 80)
        assertEquals(CutoutRect(500, 0, 600, 80), CutoutPick.pick(listOf(b, a), 1080, d))
    }

    @Test
    fun emptyRectanglesAndEmptyListsGiveNothing() {
        assertNull(CutoutPick.pick(emptyList(), 1080, d))
        assertNull(CutoutPick.pick(listOf(CutoutRect(10, 10, 10, 50)), 1080, d))
    }

    @Test
    fun rectanglesAwayFromTheTopEdgeStillGiveTheHighestOne() {
        val low = CutoutRect(0, 400, 60, 460)
        val high = CutoutRect(0, 200, 60, 260)
        assertEquals(high, CutoutPick.pick(listOf(low, high), 1080, d))
    }

    @Test
    fun thePathCutsTheReservedBoxDownToTheHole() {
        val reserved = CutoutRect(505, 0, 575, 100)
        val path = CutoutRect(510, 40, 570, 100)
        assertEquals(path, CutoutPick.refine(reserved, path))
        // A path that sticks out of the box is cut to the box.
        assertEquals(CutoutRect(505, 40, 575, 100), CutoutPick.refine(reserved, CutoutRect(500, 40, 580, 110)))
    }

    @Test
    fun withoutAUsablePathNothingIsClaimed() {
        val reserved = CutoutRect(505, 0, 575, 100)
        assertNull(CutoutPick.refine(reserved, null))
        assertNull(CutoutPick.refine(reserved, CutoutRect(0, 300, 20, 320)))
    }
}
