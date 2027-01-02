package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class OrbitTest {
    // A square subject in the middle of a picture shaped like the screen, and a wall down the left side.
    private val shapes = Orbit.Shapes(
        aspect = 400f / 900f, focusX = 0.5f, focusY = 0.5f,
        hero = listOf(0.35f, 0.4f, 0.65f, 0.4f, 0.65f, 0.6f, 0.35f, 0.6f),
        walls = listOf(listOf(0f, 0f, 0.15f, 0f, 0.15f, 1f, 0f, 1f)),
    )
    private val mask = Orbit.Mask.of(shapes, 400f / 900f)
    private fun arrange(count: Int) = Orbit.arrange(count, 400f, 900f, 40f, 50f, mask, 0.5f, 0.5f)

    @Test fun iconsShrinkOnlyAsMuchAsTheirNumberNeedsAndNeverOverlap() {
        val few = arrange(12)
        val many = arrange(110)
        assertEquals(58f, few.size, 0f)
        assertTrue(many.size < few.size)
        assertEquals(110, many.spots.size)
        many.spots.forEachIndexed { i, a ->
            many.spots.drop(i + 1).forEach { b -> assertTrue(hypot(a.x - b.x, a.y - b.y) >= many.size) }
        }
    }

    @Test fun noIconTouchesTheSubjectOrTheWallAndTheFirstOnesStayClose() {
        val layout = arrange(60)
        layout.spots.forEach {
            assertFalse(mask.blockedAt(it.x / 400f, it.y / 900f))
            assertTrue("${it.x}", it.x - layout.size / 2 >= 400f * 0.15f - 400f / Orbit.COLS)
        }
        fun gap(s: Orbit.Spot) = hypot(maxOf(0f, 140f - s.x, s.x - 260f), maxOf(0f, 360f - s.y, s.y - 540f))
        assertTrue("first icon ${gap(layout.spots.first())} away", gap(layout.spots.first()) < layout.size)
    }

    @Test fun aPaintedMaskSurvivesSavingAndCanBeWiped() {
        val painted = mask.paint(0.8f, 0.2f, 3f, true)
        val back = Orbit.Mask.fromText(painted.toText())!!
        assertTrue(back.blockedAt(0.8f, 0.2f))
        assertFalse(back.paint(0.8f, 0.2f, 4f, false).blockedAt(0.8f, 0.2f))
        assertNull(Orbit.Mask.fromText("nonsense"))
    }

    @Test fun theSwipeMovesIconsFromTheSubjectToTheirPage() {
        val layout = arrange(40)
        val grid = Orbit.Grid.fit(400f, 900f, 48f, 50f)
        fun at(i: Int, scroll: Float) = Orbit.place(i, scroll, 1, layout, grid, 400f)
        assertNull(at(0, 0f))
        assertEquals(layout.spots[0].x, at(0, 1f)!!.x, 0.01f)
        val settled = at(0, 2f)!!
        assertEquals(grid.cellWidth / 2, settled.x, 0.01f)
        assertEquals(0f, settled.turn, 0.01f)
        assertNull(at(grid.perPage, 2f))
        assertNotNull(at(grid.perPage, 3f))
    }

    @Test fun groupsStayWholeAndIconsLeaveTheFirstPage() {
        val widget = HomeItem("w", ItemKind.WIDGET, "air", 0, 0, 0, 2, 2)
        val folder = HomeItem("f", ItemKind.FOLDER, "Social", 0, 0, 4, children = listOf("a", "b"))
        val app = HomeItem("a", ItemKind.APP, "c", 1, 2, 0)
        val dock = HomeItem("d", ItemKind.APP, "phone", 0, 0, 0)
        assertEquals(listOf("d", "f", "a"), Orbit.order(listOf(dock), listOf(app, widget, folder)).map { it.id })
        val moved = Orbit.clearFirstPage(listOf(widget, folder, app))
        assertEquals(listOf(0, 1, 2), moved.map { it.page })
        assertEquals(listOf("a", "b"), moved[1].children)
        assertEquals(1, Orbit.widgetPages(moved))
        assertEquals(moved, Orbit.clearFirstPage(moved))
    }
}
