package app.themelab.launcher.ui

import android.os.Process
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import app.themelab.launcher.Lab
import app.themelab.launcher.data.AppShortcut
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The home screen under a real finger: every way of moving things that a person tries. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
class HomeDragTest {
    @get:Rule
    val rule = createComposeRule()
    private val home by lazy { HomeRobot(rule) }
    private val clock = HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)
    private val apps by lazy { listOf("Ada", "Bob", "Cat", "Dan", "Eve").map { home.app(it) } }

    /**
     * The bug this suite exists for. The icon starts on the first page, the finger waits at the right edge until the
     * page turns, and only then goes to a cell. In the old code the icon's own gesture was thrown away together with
     * the first page, and the drop never came.
     */
    @Test
    fun anIconCanBeCarriedToAnotherPage() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2), home.icon("Bob", 1, 0, 0), home.icon("Cat", 2, 0, 0)))
        val from = home.middle("item:${home.id("Ada")}")
        val edge = Offset(home.bounds("home").right - 8f, from.y)
        home.hold(from)
        home.drag(from, edge)
        // Long enough for two pages: the first one is far out of sight and gone by now.
        home.pass(2_300)
        assertFalse("the page the drag began on is still there, so this proves nothing", home.exists("item:w:clock"))
        val target = home.cell(2, 3)
        home.drag(edge, target)
        home.pass(200)
        home.let()
        assertEquals(Slot(2, 2, 3), home.place("Ada"))
        rule.onNodeWithTag("item:${home.id("Ada")}", useUnmergedTree = true).assertIsDisplayed()
        assertFalse("nothing is left hanging in the air", home.exists("dragged"))
    }

    @Test
    fun andBackAgain() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2), home.icon("Bob", 1, 0, 0), home.icon("Cat", 1, 1, 0)))
        // Turn to the second page with a swipe, then carry Bob to the first one.
        val y = home.cell(0, 4).y
        val right = home.cell(3, 4).x
        swipe(Offset(right, y), Offset(right * 0.2f, y))
        val from = home.middle("item:${home.id("Bob")}")
        val edge = Offset(8f, from.y)
        home.hold(from)
        home.drag(from, edge)
        home.pass(1_200)
        val target = home.cell(3, 5)
        home.drag(edge, target)
        home.pass(200)
        home.let()
        assertEquals(Slot(0, 3, 5), home.place("Bob"))
    }

    private fun swipe(from: Offset, to: Offset) {
        rule.onNodeWithTag("home").performTouchInput { down(from) }
        home.drag(from, to, 8)
        home.let()
    }

    @Test
    fun draggingPastTheLastPageMakesANewOne() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2), home.icon("Bob", 0, 1, 2)))
        val from = home.middle("item:${home.id("Ada")}")
        val edge = Offset(home.bounds("home").right - 8f, from.y)
        home.hold(from)
        home.drag(from, edge)
        home.pass(1_500)
        val target = home.cell(1, 1)
        home.drag(edge, target)
        home.let()
        assertEquals(Slot(1, 1, 1), home.place("Ada"))
    }

    @Test
    fun aDropOnTheRimOfAnIconMakesRoom() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2), home.icon("Bob", 0, 2, 2)))
        val from = home.middle("item:${home.id("Ada")}")
        val bob = home.cell(2, 2)
        val rim = Offset(bob.x - home.bounds("pager").width / 4 * 0.4f, bob.y)
        home.hold(from)
        home.drag(from, rim)
        home.pass(500)
        home.let()
        assertEquals(Slot(0, 2, 2), home.place("Ada"))
        assertTrue("Bob moved aside to a free place", home.place("Bob") != Slot(0, 2, 2) && home.place("Bob")!!.page == 0)
    }

    @Test
    fun aDropOnTheMiddleOfAnIconMakesAFolderThatOpens() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2), home.icon("Bob", 0, 2, 2)))
        val from = home.middle("item:${home.id("Ada")}")
        home.hold(from)
        home.drag(from, home.cell(2, 2))
        home.pass(200)
        home.let()
        val folder = home.store.state.items.single { it.kind == ItemKind.FOLDER }
        assertEquals(listOf(home.key("Bob"), home.key("Ada")), folder.children)
        assertEquals("both are social apps", "Social", folder.ref)
        home.tap(home.middle("item:${folder.id}"))
        rule.onNodeWithTag("folder").assertIsDisplayed()

        // Carry Ada out of the open folder: it closes, and the folder is an icon again.
        val inside = home.middle("infolder:${home.key("Ada")}")
        val below = home.cell(0, 5)
        home.hold(inside)
        home.drag(inside, below)
        home.pass(300)
        assertFalse(home.exists("folder"))
        home.let()
        assertEquals(Slot(0, 0, 5), home.place("Ada"))
        assertEquals(Slot(0, 2, 2), home.place("Bob"))
        assertTrue(home.store.state.items.none { it.kind == ItemKind.FOLDER })
    }

    @Test
    fun intoTheDockAndOutAgain() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2)), dock = listOf(home.icon("Bob", 0, 0, 0), home.icon("Cat", 0, 0, 0)))
        val from = home.middle("item:${home.id("Ada")}")
        val between = (home.middle("dock:${home.id("Bob")}") + home.middle("dock:${home.id("Cat")}")) / 2f
        home.hold(from)
        home.drag(from, between)
        home.pass(200)
        home.let()
        assertEquals(listOf("Bob", "Ada", "Cat").map { home.key(it) }, home.store.state.dock!!.map { it.ref })

        val cat = home.middle("dock:${home.id("Cat")}")
        home.hold(cat)
        home.drag(cat, home.cell(3, 3))
        home.let()
        assertEquals(Slot(0, 3, 3), home.place("Cat"))
        assertEquals(2, home.store.state.dock!!.size)
    }

    @Test
    fun fromTheDrawerStraightOntoAPage() {
        home.start(apps, listOf(clock))
        val low = home.cell(1, 5)
        swipe(low, low.copy(y = low.y * 0.2f))
        assertTrue(home.shown("drawer"))
        val eve = home.middle("drawer:${home.key("Eve")}")
        home.hold(eve)
        rule.onNodeWithText("Add to home").assertIsDisplayed()
        val target = home.cell(2, 4)
        home.drag(eve, target)
        home.pass(700)
        assertFalse("the drawer makes way", home.shown("drawer"))
        home.let()
        assertEquals(Slot(0, 2, 4), home.place("Eve"))
    }

    @Test
    fun aLongPressShowsTheMenuAndTheAppsOwnShortcuts() {
        home.actions.offers = { app ->
            listOf("Search", "Popular", "Inbox", "Post").map { AppShortcut(it.lowercase(), app.pkg, it, null, Process.myUserHandle()) }
        }
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2)))
        home.hold(home.middle("item:${home.id("Ada")}"))
        home.let()
        for (text in listOf("App info", "Pause today", "Search", "Popular", "Inbox", "Post", "Remove from home")) rule.onNodeWithText(text).assertIsDisplayed()
        home.tap(rule.onNodeWithText("Inbox", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)
        assertEquals(listOf("shortcut Inbox"), home.actions.notes)
        assertEquals("the icon did not move", Slot(0, 0, 2), home.place("Ada"))
    }

    @Test
    fun aPausedAppDoesNotOpenUntilItIsResumed() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2)))
        val ada = home.middle("item:${home.id("Ada")}")
        home.hold(ada)
        home.let()
        home.tap(rule.onNodeWithText("Pause today", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)
        assertTrue(Lab.pause.isPaused("com.test.ada"))
        home.tap(ada)
        rule.onNodeWithText("Ada is paused").assertIsDisplayed()
        assertTrue(home.actions.notes.isEmpty())
        home.tap(rule.onNodeWithText("Resume now", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)
        assertFalse(Lab.pause.isPaused("com.test.ada"))
        assertEquals(listOf("launch Ada"), home.actions.notes)
    }

    @Test
    fun removingCanBeTakenBack() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2)))
        val from = home.middle("item:${home.id("Ada")}")
        home.hold(from)
        home.drag(from, Offset(home.bounds("home").width * 0.25f, 30f))
        home.let()
        assertEquals(null, home.place("Ada"))
        home.tap(rule.onNodeWithText("Undo", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)
        assertEquals(Slot(0, 0, 2), home.place("Ada"))
    }

    @Test
    fun aLockedLayoutOpensMenusButMovesNothing() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2)), config = HomeConfig(locked = true))
        val from = home.middle("item:${home.id("Ada")}")
        home.hold(from)
        home.drag(from, home.cell(3, 4))
        home.let()
        assertEquals(Slot(0, 0, 2), home.place("Ada"))
        rule.onNodeWithText("App info").assertIsDisplayed()
    }

    @Test
    fun aScreenReaderOpensTheMenuWithoutAFinger() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2)))
        rule.onNodeWithTag("item:${home.id("Ada")}", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnLongClick)
        home.pass(600)
        rule.onNodeWithText("App info").assertIsDisplayed()
        // The next touch does what it looks like: here it closes the menu.
        home.tap(home.cell(3, 5) + Offset(0f, 200f))
        assertTrue(rule.onAllNodesWithText("App info").fetchSemanticsNodes().isEmpty())
        home.tap(home.middle("item:${home.id("Ada")}"))
        assertEquals(listOf("launch Ada"), home.actions.notes)
    }

    @Test
    fun aRenamedAppMovesToItsNewPlaceInTheDrawer() {
        home.start(apps, listOf(clock))
        home.store.update { it.copy(names = mapOf(home.key("Ada") to "Zed")) }
        val low = home.cell(1, 5)
        swipe(low, low.copy(y = low.y * 0.2f))
        val ada = home.middle("drawer:${home.key("Ada")}")
        val eve = home.middle("drawer:${home.key("Eve")}")
        rule.onNodeWithText("Zed").assertIsDisplayed()
        assertTrue("Zed comes after Eve", ada.y > eve.y || ada.y == eve.y && ada.x > eve.x)
    }

    /** The drawer is built ahead of the first swipe. Until then it must be as good as absent. */
    @Test
    fun theDrawerThatWaitsTakesNoTouches() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2)))
        home.pass(2_000)
        assertTrue("it is ready", home.exists("drawer"))
        assertFalse("but not on the screen", home.shown("drawer"))
        home.tap(home.middle("item:${home.id("Ada")}"))
        assertEquals(listOf("launch Ada"), home.actions.notes)
    }

    @Test
    fun aTapStillOpensTheApp() {
        home.start(apps, listOf(clock, home.icon("Ada", 0, 0, 2)), dock = listOf(home.icon("Bob", 0, 0, 0)))
        home.tap(home.middle("item:${home.id("Ada")}"))
        home.tap(home.middle("dock:${home.id("Bob")}"))
        assertEquals(listOf("launch Ada", "launch Bob"), home.actions.notes)
    }
}
