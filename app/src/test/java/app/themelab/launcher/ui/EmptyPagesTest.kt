package app.themelab.launcher.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.Slot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The report: a page with nothing left on it disappears by itself. A page is only removed when the person removes it
 * (or turns on "Remove empty pages"), so what is on the pages after it must stay where it is.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
class EmptyPagesTest {
    @get:Rule
    val rule = createComposeRule()
    private val home by lazy { HomeRobot(rule) }
    private val clock = HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)
    private val apps by lazy { listOf("Ada", "Bob", "Cat").map { home.app(it) } }

    /** Ada on page one, Bob alone on page two, Cat on page three. */
    private fun threePages() =
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2), home.icon("Bob", 1, 0, 0), home.icon("Cat", 2, 0, 0)))

    private fun swipeToSecondPage() {
        val y = home.cell(0, 4).y
        val right = home.cell(3, 4).x
        rule.onNodeWithTag("home").performTouchInput { down(Offset(right, y)) }
        home.drag(Offset(right, y), Offset(right * 0.2f, y), 8)
        home.let()
    }

    @Test
    fun aPageEmptiedByADragStays() {
        threePages()
        swipeToSecondPage()
        val from = home.middle("item:${home.id("Bob")}")
        val edge = Offset(8f, from.y)
        home.hold(from)
        home.drag(from, edge)
        home.pass(1_200)
        val target = home.cell(3, 5)
        home.drag(edge, target)
        home.pass(200)
        home.let()
        assertEquals("Bob did not arrive on the first page", Slot(0, 3, 5), home.place("Bob"))
        assertEquals("the emptied page was removed and Cat moved up a page", Slot(2, 0, 0), home.place("Cat"))
    }

    @Test
    fun aPageEmptiedFromTheMenuStays() {
        threePages()
        swipeToSecondPage()
        home.hold(home.middle("item:${home.id("Bob")}"))
        home.let()
        home.tap(rule.onNodeWithText("Remove from home", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)
        assertEquals("Bob is still there", null, home.place("Bob"))
        assertEquals("the emptied page was removed and Cat moved up a page", Slot(2, 0, 0), home.place("Cat"))
    }
}
