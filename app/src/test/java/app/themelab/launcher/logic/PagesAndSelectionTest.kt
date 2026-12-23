package app.themelab.launcher.logic

import app.themelab.launcher.island.IslandActivity
import app.themelab.launcher.island.IslandGeometry
import app.themelab.launcher.island.IslandKind
import app.themelab.launcher.island.IslandMode
import app.themelab.launcher.island.IslandPresenter
import app.themelab.launcher.island.IslandSettings
import app.themelab.launcher.island.IslandSettingsCodec
import app.themelab.launcher.island.IslandUiState
import app.themelab.launcher.island.Glyph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PagesAndSelectionTest {
    private fun app(id: String, page: Int, col: Int, row: Int) = HomeItem(id, ItemKind.APP, id, page, col, row)
    private fun HomeState.at(id: String) = items.single { it.id == id }.let { Slot(it.page, it.col, it.row) }

    private val three = HomeState(items = listOf(app("a", 0, 0, 0), app("b", 1, 0, 0), app("c", 2, 1, 1)), pages = 3)

    @Test
    fun anEmptiedPageStaysUnlessAutomaticRemovalIsOn() {
        val kept = HomeOps.remove(three, "b")
        assertEquals(3, kept.pageCount)
        assertEquals(Slot(2, 1, 1), kept.at("c"))
        val auto = HomeOps.remove(three.copy(config = HomeConfig(autoRemovePages = true)), "b")
        assertEquals(2, auto.pageCount)
        assertEquals(Slot(1, 1, 1), auto.at("c"))
        // The last page too.
        assertEquals(3, HomeOps.remove(three, "c").pageCount)
    }

    @Test
    fun pagesAreAddedMovedAndRemovedByHand() {
        assertEquals(4, Pages.add(three).pageCount)
        assertNull("a page with something on it is not removed", Pages.remove(three, 1))
        val removed = Pages.remove(HomeOps.remove(three, "b"), 1)!!
        assertEquals(2, removed.pageCount)
        assertEquals(Slot(1, 1, 1), removed.at("c"))
        val moved = Pages.move(three, 2, 0)
        assertEquals(listOf(Slot(1, 0, 0), Slot(2, 0, 0), Slot(0, 1, 1)), listOf(moved.at("a"), moved.at("b"), moved.at("c")))
        assertNull("the only page stays", Pages.remove(HomeState(), 0))
    }

    @Test
    fun emptyPagesAndTheNewSettingsAreSaved() {
        val state = HomeState(
            HomeConfig(autoRemovePages = true, taskbar = false, leftPage = LeftPage.GLANCE, iconShape = "cookie"),
            listOf(app("a", 0, 0, 0)), pages = 4,
        )
        val back = HomeCodec.decode(HomeCodec.encode(state))!!
        assertEquals(state.config, back.config)
        assertEquals(4, back.pageCount)
        // A file of an older build: the number of pages is what its items need.
        val old = HomeCodec.decode("themelab-home v1\nitem\tAPP\ta\ta\t2\t0\t0\t1\t1")!!
        assertEquals(3, old.pageCount)
        assertTrue(old.config.taskbar)
        assertEquals(false, old.config.autoRemovePages)
    }

    @Test
    fun aGroupKeepsItsShapeWhereItFits() {
        val s = HomeState(items = listOf(app("a", 0, 0, 2), app("b", 0, 1, 2), app("c", 0, 0, 3), app("x", 1, 3, 5)), pages = 2)
        val next = Selection.move(s, setOf("a", "b", "c"), "b", 1, 3, 1)!!
        assertEquals(Slot(1, 2, 1), next.at("a"))
        assertEquals(Slot(1, 3, 1), next.at("b"))
        assertEquals(Slot(1, 2, 2), next.at("c"))
        assertEquals("what is not picked stays", Slot(1, 3, 5), next.at("x"))
        assertEquals("the emptied first page stays", 2, next.pageCount)
    }

    @Test
    fun aGroupThatDoesNotFitFillsTheFreeCellsAndGoesOnToTheNextPage() {
        val full = (0 until 23).map { app("f$it", 1, it % 4, it / 4) }
        val s = HomeState(items = full + app("a", 0, 0, 0) + app("b", 0, 1, 0), pages = 2)
        val next = Selection.move(s, setOf("a", "b"), "a", 1, 0, 0)!!
        assertEquals("the one free cell of page two", Slot(1, 3, 5), next.at("a"))
        assertEquals(Slot(2, 0, 0), next.at("b"))
        assertEquals(3, next.pageCount)
        assertTrue(full.all { it in next.items })
    }

    @Test
    fun aGroupBecomesAFolderGoesIntoTheDockOrIsRemoved() {
        val s = HomeState(items = listOf(app("a", 0, 1, 1), app("b", 0, 2, 2)), dock = listOf(app("d", 0, 0, 0)))
        val folder = Selection.toFolder(s, setOf("a", "b", "d"), "f:1", "Trio")!!
        assertEquals(listOf("a", "b", "d"), folder.items.single().children)
        assertTrue(folder.dock!!.isEmpty())
        val docked = Selection.toDock(s, setOf("a", "b"), 0)!!
        assertEquals(listOf("a", "b", "d"), docked.dock!!.map { it.id })
        assertNull("a full dock takes no more", Selection.toDock(s.copy(dock = (1..5).map { app("d$it", 0, 0, 0) }), setOf("a"), 0))
        assertTrue(Selection.remove(s, setOf("a", "b", "d")).let { it.items.isEmpty() && it.dock!!.isEmpty() })
    }

    @Test
    fun aBoxPicksWhatItReachesWellInto() {
        val s = HomeState(items = listOf(app("a", 0, 0, 0), app("b", 0, 1, 0), HomeItem("w", ItemKind.WIDGET, "clock", 0, 0, 1, 4, 2)))
        val g = PickGeometry(Area(0f, 0f, 400f, 600f), 100f, 100f, Area.NONE, 0, showDock = false)
        assertEquals("a box that only brushes a cell does not pick it", setOf("a"), Selection.within(s, g, 10f, 10f, 115f, 90f))
        assertEquals("widgets are not picked", setOf("a", "b"), Selection.within(s, g, 390f, 290f, 10f, 10f))
        assertEquals("b", Selection.at(s, g, 150f, 50f))
    }

    @Test
    fun theOpenedIslandTakesTheChosenSize() {
        val music = IslandActivity("m", IslandKind.MEDIA, Glyph.NOTE, "Song")
        val ui = IslandUiState(listOf(music), IslandMode.EXPANDED)
        fun card(s: IslandSettings) = IslandPresenter.present(ui, s, IslandGeometry.layout(null, 1080, 2.625f, s), 411f, visible = true)
        val standard = card(IslandSettings())
        assertEquals(371f, standard.widthDp, 0.1f)
        val big = card(IslandSettings(cardW = 399, cardExtraH = 40))
        assertEquals(399f, big.widthDp, 0.1f)
        assertEquals(standard.heightDp + 40f, big.heightDp, 0.1f)
        assertEquals("never wider than the screen", 403f, card(IslandSettings(cardW = 600)).widthDp, 0.1f)
        val s = IslandSettings(cardW = 390, cardExtraH = 24, cardRadius = 44, cardSide = 28)
        assertEquals(s, IslandSettingsCodec.decode(IslandSettingsCodec.encode(s)))
    }

    @Test
    fun theMainPageFollowsItsIconsAndIsSaved() {
        val state = three.copy(mainPage = 1)
        assertEquals(0, Pages.move(state, 1, 0).mainPage)
        assertEquals(1, Pages.add(state).mainPage)
        // Automatic removal of an earlier page moves the main page down with its icons.
        val auto = HomeOps.remove(state.copy(config = HomeConfig(autoRemovePages = true)), "a")
        assertEquals(0, auto.mainPage)
        assertEquals(0, Pages.remove(HomeOps.remove(state, "a"), 0)!!.mainPage)
        assertEquals(1, HomeCodec.decode(HomeCodec.encode(state))!!.mainPage)
    }
}
