package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A 400 x 800 screen: a bar of 40, a grid of 4 x 6 cells of 100 x 100, a dock of 80 at the bottom. */
class DragMathTest {
    private fun app(name: String, page: Int, col: Int, row: Int) = HomeItem("app:$name", ItemKind.APP, name, page, col, row)
    private val g = DragGeometry(Area(0f, 40f, 400f, 640f), Area(20f, 700f, 380f, 780f), 400f, 26f, 40f)
    private val a = app("a", 0, 0, 0)
    private val lifted = HomeState(items = listOf(app("b", 0, 1, 0), app("c", 1, 1, 0)), dock = listOf(app("p", 0, 0, 0), app("q", 0, 0, 0)))

    /** The finger holds the icon in its middle. */
    private fun hover(x: Float, y: Float, item: HomeItem = a, page: Int = 0, state: HomeState = lifted, edges: Boolean = true, geo: DragGeometry = g) =
        DragMath.hover(geo, x, y, 50f * item.spanX, 50f * item.spanY, item, state, page, edges)

    @Test
    fun theCellUnderTheIconIsTheTarget() {
        assertEquals(Hover.Cell(0, 2, 3), hover(250f, 390f))
        // It counts where the icon is and not the finger: held by its corner, it is one cell further.
        assertEquals(Hover.Cell(0, 2, 3), DragMath.hover(g, 205f, 345f, 5f, 5f, a, lifted, 0))
        assertEquals(Hover.Cell(0, 0, 4), hover(200f, 540f, HomeItem("w", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)))
    }

    @Test
    fun theMiddleOfAnIconMakesAFolderAndItsRimMakesRoom() {
        assertEquals(Hover.Folder("app:b"), hover(150f, 90f))
        assertEquals(Hover.Folder("app:b"), hover(170f, 100f))
        assertEquals(Hover.Cell(0, 1, 0), hover(185f, 90f))
        // On the second page there is another icon in that place.
        assertEquals(Hover.Folder("app:c"), hover(150f, 90f, page = 1))
        // Folders and widgets do not go into folders.
        assertEquals(Hover.Cell(0, 1, 0), hover(150f, 90f, HomeItem("f", ItemKind.FOLDER, "F", 0, 0, 0, children = listOf("x", "y"))))
    }

    @Test
    fun theEdgesTurnThePageButADropThereStillLands() {
        assertEquals(Hover.Edge(-1), hover(10f, 300f))
        assertEquals(Hover.Edge(1), hover(395f, 300f))
        assertEquals(Hover.Cell(0, 3, 2), hover(395f, 290f, edges = false))
        assertEquals(Hover.Cell(0, 0, 2), hover(4f, 290f, edges = false))
    }

    @Test
    fun theBarRemovesAndUninstalls() {
        assertEquals(Hover.Remove, hover(100f, 20f))
        assertEquals(Hover.Uninstall, hover(300f, 20f))
        assertEquals("only apps can be uninstalled", Hover.Remove, hover(300f, 20f, HomeItem("w", ItemKind.WIDGET, "clock", 0, 0, 0)))
    }

    @Test
    fun theDockOpensAGapBetweenIconsAndJoinsOnThem() {
        assertEquals(Hover.Dock(0), hover(60f, 740f))
        assertEquals(Hover.Dock(1), hover(200f, 740f))
        assertEquals(Hover.Dock(2), hover(350f, 790f))
        assertEquals(Hover.Folder("app:p"), hover(110f, 740f))
        val full = lifted.copy(dock = (1..5).map { app("d$it", 0, 0, 0) })
        assertEquals(Hover.Nowhere, hover(56f + 36f, 740f, state = full))
        // A widget passes over the dock as if it were the page.
        assertEquals(Hover.Cell(0, 0, 4), hover(200f, 740f, HomeItem("w", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)))
    }

    @Test
    fun anOpenFolderHasItsOwnPlaces() {
        val f = FolderGeometry("f:1", Area(50f, 200f, 350f, 420f), Area(65f, 215f, 335f, 405f), 3, 95f, 5)
        val open = g.copy(folder = f)
        assertEquals(Hover.InFolder("f:1", 0), hover(80f, 230f, geo = open))
        assertEquals(Hover.InFolder("f:1", 4), hover(200f, 350f, geo = open))
        assertEquals("past the last one is the last place", Hover.InFolder("f:1", 4), hover(330f, 400f, geo = open))
        assertEquals("outside the panel nothing happens until it has closed", Hover.Nowhere, hover(200f, 600f, geo = open))
    }

    @Test
    fun widgetSizesFollowWhatTheAppAsksFor() {
        val grid = GridSpec(4, 6)
        // A fine grid keeps a one-row widget at one row and gives a taller one the rows its height needs.
        val fine = GridSpec(4, 12)
        assertEquals(4 to 1, WidgetSizing.initial(WidgetSpec(250, 40, targetCols = 4, targetRows = 1), 100f, 64f, fine))
        assertEquals(2 to 3, WidgetSizing.initial(WidgetSpec(110, 180, targetCols = 2, targetRows = 2), 100f, 64f, fine))
        // 3 x 1 cells asked for on Android 12 and newer.
        assertEquals(3 to 1, WidgetSizing.initial(WidgetSpec(500, 40, targetCols = 3, targetRows = 1), 100f, 100f, grid))
        // Older widgets only name a size: 110 px needs two cells, 105 is let through as one.
        assertEquals(2 to 1, WidgetSizing.initial(WidgetSpec(130, 105), 100f, 100f, grid))
        assertEquals("never larger than the page", 4 to 6, WidgetSizing.initial(WidgetSpec(900, 900), 100f, 100f, grid))
        val w = WidgetSpec(200, 100, minResizeW = 100, maxResizeH = 300, resizeX = true, resizeY = true)
        assertEquals(1..4, WidgetSizing.columns(w, 2, 100f, grid))
        assertEquals(1..3, WidgetSizing.rows(w, 1, 100f, grid))
        assertEquals("a fixed widget keeps its size", 2..2, WidgetSizing.columns(w.copy(resizeX = false), 2, 100f, grid))
        assertEquals(1..4, WidgetSizing.columns(WidgetSpec(0, 0, targetCols = 4, targetRows = 2, resizeX = true), 4, 100f, grid))
    }

    @Test
    fun nothingIsATargetBeforeTheScreenIsMeasured() {
        assertEquals(Hover.Nowhere, hover(200f, 300f, geo = DragGeometry(Area.NONE, Area.NONE, 400f, 26f, 0f)))
        assertNull(DragMath.dockTarget(emptyList(), g.dock, a, 100f))
    }
}
