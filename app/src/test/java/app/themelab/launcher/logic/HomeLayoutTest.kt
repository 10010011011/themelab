package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private val grid = GridSpec(4, 6)
    private val clock = HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)
    private fun app(id: String, page: Int, col: Int, row: Int) = HomeItem(id, ItemKind.APP, id, page, col, row)
    private val ab = listOf(app("a", 0, 0, 2), app("b", 0, 1, 2))

    @Test
    fun fitsChecksBounds() {
        assertTrue(HomeLayout.fits(app("a", 0, 3, 5), grid))
        assertFalse(HomeLayout.fits(app("a", 0, 4, 0), grid))
        assertFalse(HomeLayout.fits(clock.copy(col = 1), grid))
        assertFalse(HomeLayout.fits(app("a", -1, 0, 0), grid))
    }

    @Test
    fun overlapsOnlyOnSamePageAndSharedCells() {
        assertTrue(HomeLayout.overlaps(app("a", 0, 1, 1), app("b", 0, 1, 1)))
        assertFalse(HomeLayout.overlaps(app("a", 0, 1, 1), app("b", 0, 2, 1)))
        assertFalse(HomeLayout.overlaps(app("a", 0, 1, 1), app("b", 1, 1, 1)))
        assertTrue(HomeLayout.overlaps(clock, app("b", 0, 3, 1)))
    }

    @Test
    fun pageCountIsHighestPagePlusOne() {
        assertEquals(1, HomeLayout.pageCount(emptyList()))
        assertEquals(3, HomeLayout.pageCount(listOf(app("a", 2, 0, 0))))
    }

    @Test
    fun findFreeSkipsWidgetAndFillsRowMajor() {
        assertEquals(Slot(0, 0, 2), HomeLayout.findFree(listOf(clock), grid, 1, 1))
        val full = listOf(clock) + (2..5).flatMap { r -> (0..3).map { c -> app("p-$r-$c", 0, c, r) } }
        assertEquals(Slot(1, 0, 0), HomeLayout.findFree(full, grid, 1, 1))
    }

    @Test
    fun addPlacesIgnoresDuplicatesAndClampsSpan() {
        val added = HomeLayout.add(listOf(clock), grid, ItemKind.APP, "x/.A", "app:x/.A")
        assertEquals(HomeItem("app:x/.A", ItemKind.APP, "x/.A", 0, 0, 2), added.last())
        assertEquals(added, HomeLayout.add(added, grid, ItemKind.APP, "x/.A", "app:x/.A"))
        val narrow = HomeLayout.add(emptyList(), GridSpec(3, 4), ItemKind.WIDGET, "clock", "w:clock", 4, 2)
        assertEquals(3, narrow.single().spanX)
    }

    @Test
    fun moveToFreeCellAndAcrossPages() {
        assertEquals(listOf(app("a", 0, 3, 4), app("b", 0, 1, 2)), HomeLayout.move(ab, grid, "a", 0, 3, 4))
        assertEquals(listOf(app("a", 1, 0, 0), app("b", 0, 1, 2)), HomeLayout.move(ab, grid, "a", 1, 0, 0))
    }

    @Test
    fun moveSwapsTwoApps() {
        assertEquals(listOf(app("a", 0, 1, 2), app("b", 0, 0, 2)), HomeLayout.move(ab, grid, "a", 0, 1, 2))
    }

    @Test
    fun moveRejectsInvalidTargets() {
        val withClock = listOf(clock, app("a", 0, 0, 2))
        assertEquals(withClock, HomeLayout.move(withClock, grid, "a", 0, 2, 1))
        assertEquals(withClock, HomeLayout.move(withClock, grid, "w:clock", 0, 0, 1))
        assertEquals(ab, HomeLayout.move(ab, grid, "a", 0, 4, 2))
        assertEquals(ab, HomeLayout.move(ab, grid, "zz", 0, 0, 0))
    }

    @Test
    fun removeAndCompactPages() {
        assertEquals(listOf(app("b", 0, 1, 2)), HomeLayout.remove(ab, "a"))
        assertEquals(
            listOf(app("a", 0, 0, 0), app("b", 1, 0, 0)),
            HomeLayout.compactPages(listOf(app("a", 0, 0, 0), app("b", 2, 0, 0))),
        )
        assertEquals(listOf(app("b", 0, 0, 0)), HomeLayout.compactPages(listOf(app("b", 3, 0, 0))))
    }

    @Test
    fun fitToGridRelocatesOverflowAndClampsSpan() {
        val result = HomeLayout.fitToGrid(listOf(clock, app("a", 0, 3, 2)), GridSpec(3, 4))
        assertEquals(listOf(clock.copy(spanX = 3), app("a", 0, 0, 2)), result)
    }

    @Test
    fun syncAppsDropsStaleAndAddsMissing() {
        val start = listOf(
            clock,
            HomeItem("app:a", ItemKind.APP, "a", 0, 0, 2),
            HomeItem("app:zz", ItemKind.APP, "zz", 0, 1, 2),
        )
        val synced = HomeLayout.syncApps(start, grid, listOf("a", "b", "c"))
        assertEquals(listOf("w:clock", "app:a", "app:b", "app:c"), synced.map { it.id })
        assertEquals(
            listOf(Slot(0, 0, 2), Slot(0, 1, 2), Slot(0, 2, 2)),
            synced.drop(1).map { Slot(it.page, it.col, it.row) },
        )
    }

    @Test
    fun codecRoundTripsAndSkipsJunk() {
        val state = HomeState(HomeConfig(5, 7, false, DrawerStyle.SIDE_TRAY), listOf(clock, app("a", 1, 2, 3)), removedFromHome = setOf("b"))
        assertEquals(state, HomeCodec.decode(HomeCodec.encode(state)))
        assertNull(HomeCodec.decode("cols=5\n"))
        val junk = "themelab-home v1\ncols=99\nrows=x\nwhat=ever\nitem\tAPP\tshort\n" +
            "item\tAPP\ti\tr\t0\t0\tz\t1\t1\nitem\tBOGUS\ti\tr\t0\t0\t0\t1\t1\nitem\tAPP\ti\tr\t0\t1\t2\t1\t1\n"
        // Legacy layouts without allAppsOnHome/orbitAll must keep both off so upgrades never flood pages.
        assertEquals(
            HomeState(HomeConfig(showAllAppsOnHome = false, orbitAll = false), listOf(HomeItem("i", ItemKind.APP, "r", 0, 1, 2))),
            HomeCodec.decode(junk),
        )
    }

    @Test
    fun upgradeFromOldLayoutDoesNotFloodAndRemovedAppsStayGone() {
        val old = "themelab-home v1\ncols=4\nrows=6\ndrawer=SWIPE_UP\nitem\tAPP\tapp:a\ta\t0\t0\t0\t1\t1\n"
        val decoded = HomeCodec.decode(old)!!
        assertEquals(false, decoded.config.showAllAppsOnHome)
        assertEquals(false, decoded.config.orbitAll)
        assertEquals(listOf("app:a"), decoded.items.map { it.id })

        val fresh = HomeState(HomeConfig(), listOf(app("a", 0, 0, 0), app("b", 0, 1, 0)))
        val afterRemove = HomeOps.remove(fresh, "b")
        assertEquals(setOf("b"), afterRemove.removedFromHome)
        val synced = HomeLayout.syncApps(afterRemove.items, fresh.config.grid, listOf("a", "b", "c"), afterRemove.removedFromHome)
        assertEquals(listOf("a", "app:c"), synced.map { it.id })

        val afterDragRemove = HomeOps.drop(fresh, DragOrigin.Grid, app("a", 0, 0, 0), Hover.Remove, "", "")!!
        assertEquals(setOf("a"), afterDragRemove.removedFromHome)
        val reAdded = HomeOps.drop(afterDragRemove, DragOrigin.Outside, app("a", 0, 0, 0), Hover.Cell(0, 2, 0), "", "")!!
        assertEquals(emptySet<String>(), reAdded.removedFromHome)

        val pruned = Reconcile.apps(afterRemove, listOf("a", "c")) { false }
        assertEquals(emptySet<String>(), pruned.removedFromHome)
    }
}
