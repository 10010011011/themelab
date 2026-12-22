package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Letting go of something, in every way there is. */
class HomeOpsTest {
    private val grid = GridSpec(4, 6)
    private val clock = HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)
    private fun app(name: String, page: Int, col: Int, row: Int) = HomeItem("app:$name", ItemKind.APP, name, page, col, row)
    private fun full(page: Int, prefix: String) = (0..5).flatMap { r -> (0..3).map { c -> app("$prefix$r$c", page, c, r) } }
    private fun at(items: List<HomeItem>, id: String) = items.first { it.id == id }.let { Slot(it.page, it.col, it.row) }
    private fun sane(items: List<HomeItem>, g: GridSpec = grid) {
        items.forEach { assertTrue("$it leaves the grid", HomeLayout.fits(it, g)) }
        for (a in items) for (b in items) if (a !== b) assertFalse("$a covers $b", HomeLayout.overlaps(a, b))
    }

    @Test
    fun aDropOnAnIconMovesItAsideInsteadOfFailing() {
        val items = listOf(clock, app("a", 0, 0, 2), app("b", 0, 1, 2))
        val next = HomeLayout.place(items, grid, items[1], 0, 1, 2)!!
        sane(next)
        assertEquals(Slot(0, 1, 2), at(next, "app:a"))
        // The closest free place for b is the one a has just left.
        assertEquals(Slot(0, 0, 2), at(next, "app:b"))
        assertEquals(clock, next.first { it.id == "w:clock" })
    }

    @Test
    fun aDropOnAWidgetMovesTheWidget() {
        val items = listOf(clock, app("a", 0, 0, 5))
        val next = HomeLayout.place(items, grid, items[1], 0, 1, 0)!!
        sane(next)
        assertEquals(Slot(0, 1, 0), at(next, "app:a"))
        assertEquals(Slot(0, 0, 1), at(next, "w:clock"))
    }

    @Test
    fun aFullPageSendsTheOtherIconToThePlaceThatWasLeft() {
        val items = full(0, "x") + app("a", 1, 2, 3)
        val next = HomeLayout.place(items, grid, items.last(), 0, 1, 1)!!
        sane(next)
        assertEquals(Slot(0, 1, 1), at(next, "app:a"))
        assertEquals(Slot(1, 2, 3), at(next, "app:x11"))
    }

    @Test
    fun withoutRoomNothingChanges() {
        val new = HomeItem("app:n", ItemKind.APP, "n", 0, 0, 0)
        assertNull(HomeLayout.place(full(0, "x"), grid, new, 0, 0, 0))
        assertNull(HomeLayout.place(emptyList(), grid, new, 0, 4, 0))
    }

    @Test
    fun aWidgetThatGrowsPushesItsNeighbours() {
        val w = HomeItem("w:1", ItemKind.APPWIDGET, "p/.W", 0, 0, 0, 2, 2, widgetId = 7)
        val items = listOf(w, app("a", 0, 2, 0), app("b", 0, 2, 1))
        val next = HomeLayout.resize(items, grid, "w:1", 0, 0, 3, 2)!!
        sane(next)
        assertEquals(3, next.first().spanX)
        assertEquals(7, next.first().widgetId)
        assertNull(HomeLayout.resize(items, grid, "w:1", 0, 0, 5, 2))
    }

    @Test
    fun twoAppsMakeAFolderAndAThirdJoins() {
        val state = HomeState(items = listOf(app("a", 0, 0, 0), app("b", 0, 1, 0), app("c", 0, 2, 0)))
        val folder = HomeOps.drop(state, DragOrigin.Grid, state.items[0], Hover.Folder("app:b"), "f:1", "Social")!!
        val f = folder.items.first { it.kind == ItemKind.FOLDER }
        assertEquals(HomeItem("f:1", ItemKind.FOLDER, "Social", 0, 1, 0, children = listOf("b", "a")), f)
        assertEquals(2, folder.items.size)
        val three = HomeOps.drop(folder, DragOrigin.Grid, state.items[2], Hover.Folder("f:1"), "f:2", "x")!!
        assertEquals(listOf("b", "a", "c"), three.items.single().children)
        assertEquals("f:1", three.items.single().id)
    }

    @Test
    fun aFolderWithOneAppLeftIsAnIconAgain() {
        val f = HomeItem("f:1", ItemKind.FOLDER, "Two", 0, 3, 3, children = listOf("a", "b"))
        val state = HomeState(items = listOf(f))
        val mover = HomeItem("app:a", ItemKind.APP, "a", 0, 0, 0)
        val next = HomeOps.drop(state, DragOrigin.Folder("f:1"), mover, Hover.Cell(0, 0, 0), "", "")!!
        sane(next.items)
        assertEquals(Slot(0, 0, 0), at(next.items, "app:a"))
        assertEquals(HomeItem("app:b", ItemKind.APP, "b", 0, 3, 3), next.items.first { it.ref == "b" })
    }

    @Test
    fun iconsInAFolderCanBePutInAnotherOrder() {
        val state = HomeState(items = listOf(HomeItem("f:1", ItemKind.FOLDER, "F", 0, 0, 0, children = listOf("a", "b", "c"))))
        val mover = HomeItem("app:a", ItemKind.APP, "a", 0, 0, 0)
        val next = HomeOps.drop(state, DragOrigin.Folder("f:1"), mover, Hover.InFolder("f:1", 2), "", "")!!
        assertEquals(listOf("b", "c", "a"), next.items.single().children)
    }

    @Test
    fun takingAFolderApartKeepsEveryApp() {
        val state = HomeState(items = full(0, "x").drop(1) + HomeItem("f:1", ItemKind.FOLDER, "F", 0, 0, 0, children = listOf("a", "b", "c")))
        val next = Folders.ungroup(state, "f:1")
        sane(next.items)
        assertEquals(setOf("a", "b", "c"), next.items.map { it.ref }.filter { it.length == 1 }.toSet())
        assertTrue(next.items.none { it.kind == ItemKind.FOLDER })
    }

    @Test
    fun theDockTakesIconsUntilItIsFull() {
        val state = HomeState(items = listOf(app("a", 0, 0, 0), clock.copy(row = 2)), dock = listOf(app("p", 0, 0, 0), app("q", 0, 0, 0)))
        val next = HomeOps.drop(state, DragOrigin.Grid, state.items[0], Hover.Dock(1), "", "")!!
        assertEquals(listOf("p", "a", "q"), next.dock!!.map { it.ref })
        assertEquals(listOf("w:clock"), next.items.map { it.id })
        assertNull("a widget does not go into the dock", HomeOps.drop(state, DragOrigin.Grid, state.items[1], Hover.Dock(0), "", ""))
        val packed = state.copy(dock = (1..state.config.dockMax).map { app("d$it", 0, 0, 0) })
        assertNull(HomeOps.drop(packed, DragOrigin.Grid, state.items[0], Hover.Dock(0), "", ""))
        // Within a full dock icons still change places.
        val turned = HomeOps.drop(packed, DragOrigin.Dock, packed.dock!![0], Hover.Dock(9), "", "")!!
        assertEquals("d1", turned.dock!!.last().ref)
    }

    @Test
    fun outOfTheDockOntoAPageAndAway() {
        val state = HomeState(items = listOf(app("a", 0, 0, 0)), dock = listOf(app("p", 0, 0, 0)))
        val next = HomeOps.drop(state, DragOrigin.Dock, state.dock!![0], Hover.Cell(1, 2, 2), "", "")!!
        assertEquals(Slot(1, 2, 2), at(next.items, "app:p"))
        assertEquals(emptyList<HomeItem>(), next.dock)
        assertEquals(emptyList<HomeItem>(), HomeOps.drop(state, DragOrigin.Dock, state.dock!![0], Hover.Remove, "", "")!!.dock)
        assertNull(HomeOps.drop(state, DragOrigin.Dock, state.dock!![0], Hover.Nowhere, "", ""))
    }

    @Test
    fun anAppFromTheDrawerMayBeOnTheHomeScreenTwice() {
        val state = HomeState(items = listOf(app("a", 0, 0, 0)))
        val mover = HomeItem("app:a", ItemKind.APP, "a", 0, 0, 0)
        assertEquals("app:a#2", HomeOps.landingId(state, DragOrigin.Outside, mover))
        val next = HomeOps.drop(state, DragOrigin.Outside, mover, Hover.Cell(0, 3, 0), "", "")!!
        assertEquals(listOf("app:a", "app:a#2"), next.items.map { it.id })
    }

    @Test
    fun onlyADropThatMovesOthersWaits() {
        val state = HomeState(items = listOf(app("a", 0, 0, 0), app("b", 0, 1, 0)))
        val free = HomeOps.drop(state, DragOrigin.Grid, state.items[0], Hover.Cell(0, 3, 3), "", "")!!
        val taken = HomeOps.drop(state, DragOrigin.Grid, state.items[0], Hover.Cell(0, 1, 0), "", "")!!
        assertFalse(HomeOps.pushesOthers(state, free, "app:a"))
        assertTrue(HomeOps.pushesOthers(state, taken, "app:a"))
    }

    @Test
    fun anUpdateOrARenamedStartScreenDoesNotCostAnIcon() {
        val state = HomeState(
            items = listOf(
                app("com.a/.Main", 0, 0, 0), app("com.gone/.Main", 0, 1, 0), app("com.updating/.Main", 0, 2, 0),
                HomeItem("f:1", ItemKind.FOLDER, "F", 0, 3, 0, children = listOf("com.a/.Main", "com.gone/.Main")),
            ),
            dock = listOf(app("com.b/.Old", 0, 0, 0)),
        )
        val next = Reconcile.apps(state, listOf("com.a/.Main", "com.b/.New")) { it == "com.updating/.Main" }
        assertEquals(listOf("com.a/.Main", "com.updating/.Main", "com.a/.Main"), next.items.map { it.ref })
        assertEquals("the folder with one app left became its icon", ItemKind.APP, next.items.last().kind)
        assertEquals("com.b/.New", next.dock!!.single().ref)
        // The same app in a work profile is another app.
        assertEquals(emptyList<HomeItem>(), Reconcile.apps(HomeState(items = listOf(app("com.a/.Main@10", 0, 0, 0))), listOf("com.a/.Main")) { false }.items)
        // While that profile is paused Android does not list its apps; their icons wait.
        assertEquals(1, Reconcile.apps(HomeState(items = listOf(app("com.a/.Main@10", 0, 0, 0))), listOf("com.a/.Main")) { it.endsWith("@10") }.items.size)
    }

    @Test
    fun withoutADrawerFoldersAndTheDockCountAsPlaces() {
        val f = HomeItem("f:1", ItemKind.FOLDER, "F", 0, 0, 0, children = listOf("a", "b"))
        val synced = HomeLayout.syncApps(listOf(f), grid, listOf("a", "b", "c", "d"), elsewhere = setOf("d"))
        assertEquals(listOf("f:1", "app:c"), synced.map { it.id })
    }

    @Test
    fun everythingSurvivesTheFile() {
        val state = HomeState(
            HomeConfig(
                5, 7, false, DrawerStyle.SIDE_TRAY, iconScale = 115, drawerCols = 5, dockBackground = false, locked = true, dots = false,
                suggestions = false, addNewApps = true, swipeDown = GestureAction.SEARCH, doubleTap = GestureAction.NONE, themeId = "mono", iconShape = "circle",
                iconLook = "mono", iconPack = "com.pack",
            ),
            listOf(
                HomeItem("f:1", ItemKind.FOLDER, "Fun, 100% | yes\tand\nno", 0, 1, 2, 2, 2, children = listOf("a/.B\$C", "d/.E@10")),
                HomeItem("w:9", ItemKind.APPWIDGET, "p/.W", 1, 0, 0, 4, 2, widgetId = 42),
                HomeItem("s:x", ItemKind.SHORTCUT, ShortcutRef("com.chat", "new|chat,1", 0).encode(), 0, 0, 0),
            ),
            dock = listOf(app("p", 0, 0, 0)), hidden = setOf("h/.H"), names = mapOf("a/.B" to "My \u00e9 app"),
        )
        assertEquals(state, HomeCodec.decode(HomeCodec.encode(state)))
        assertEquals(emptyList<HomeItem>(), HomeCodec.decode(HomeCodec.encode(state.copy(dock = emptyList())))!!.dock)
        assertEquals(ShortcutRef("com.chat", "new|chat,1", 0), ShortcutRef.decode(state.items[2].ref))
    }

    @Test
    fun aLayoutFromTheFirstVersionStillLoads() {
        val old = "themelab-home v1\ncols=4\nrows=6\nlabels=1\ndrawer=SWIPE_UP\n" +
            "item\tWIDGET\tw:clock\tclock\t0\t0\t0\t4\t2\nitem\tAPP\tapp:x/.A\tx/.A\t0\t0\t2\t1\t1\n"
        val state = HomeCodec.decode(old)
        assertNotNull(state)
        assertEquals(listOf("w:clock", "app:x/.A"), state!!.items.map { it.id })
        assertNull("the dock is filled on the first start", state.dock)
    }
}
