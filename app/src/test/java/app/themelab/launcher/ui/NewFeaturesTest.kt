package app.themelab.launcher.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.LeftPage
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

/** Google's panel as the launcher sees it, taking notes. */
class FakeFeed(override var available: Boolean) : FeedOverlay {
    override var progress = 0f
    val calls = ArrayList<String>()
    override fun startScroll() { calls += "start" }
    override fun scroll(progress: Float) { calls += "scroll" }
    override fun endScroll() { calls += "end" }
    override fun close() { calls += "close" }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
class NewFeaturesTest {
    @get:Rule
    val rule = createComposeRule()
    private val home by lazy { HomeRobot(rule) }
    private val clock = HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)
    private val apps by lazy { listOf("Ada", "Bob", "Cat", "Dan").map { home.app(it) } }

    private fun start(config: HomeConfig = HomeConfig(showAllAppsOnHome = false)) = home.start(
        apps,
        listOf(clock, home.icon("Ada", 0, 0, 3), home.icon("Bob", 0, 1, 3), home.icon("Cat", 0, 3, 5), home.icon("Dan", 1, 0, 0)),
        dock = emptyList(), config = config,
    )

    private fun tapText(text: String) = home.tap(rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)

    private fun swipe(from: Offset, to: Offset) {
        rule.onNodeWithTag("home").performTouchInput { down(from) }
        home.drag(from, to, 8)
        home.let()
    }

    private fun picked(name: String) = home.exists("picked:${home.id(name)}")
    private fun item(name: String) = "item:${home.id(name)}"

    /** Long press on the bare wallpaper, then the new menu entry. */
    private fun enterSelection() {
        home.hold(home.cell(2, 4))
        home.let()
        tapText("Select multiple apps")
        home.pass(600)
        assertTrue("no selection mode", home.exists("select"))
    }

    private fun boxAdaAndBob() {
        val a = home.middle(item("Ada"))
        val b = home.middle(item("Bob"))
        swipe(a - Offset(90f, 90f), b + Offset(60f, 60f))
    }

    @Test
    fun aBoxDrawnWithTheFingerPicksTheIconsInIt() {
        start()
        enterSelection()
        boxAdaAndBob()
        assertTrue(picked("Ada"))
        assertTrue(picked("Bob"))
        assertFalse(picked("Cat"))
        rule.onNodeWithText("2 selected", useUnmergedTree = true).assertExists()
        // A tap picks one more, another tap drops it again.
        home.tap(home.middle(item("Cat")))
        assertTrue(picked("Cat"))
        home.tap(home.middle(item("Cat")))
        assertFalse(picked("Cat"))
    }

    @Test
    fun pickedIconsAreCarriedTogetherToAnotherPage() {
        start()
        enterSelection()
        boxAdaAndBob()
        val from = home.middle(item("Ada"))
        val edge = Offset(home.bounds("home").right - 8f, from.y)
        rule.onNodeWithTag("home").performTouchInput { down(from) }
        home.drag(from, edge)
        home.pass(1_100)
        val target = home.cell(1, 2)
        home.drag(edge, target)
        home.pass(200)
        home.let()
        assertEquals(Slot(1, 1, 2), home.place("Ada"))
        assertEquals(Slot(1, 2, 2), home.place("Bob"))
        assertEquals(Slot(0, 3, 5), home.place("Cat"))
        tapText("Done")
        assertFalse(home.exists("select"))
        rule.onNodeWithText("Undo", useUnmergedTree = true).assertExists()
    }

    @Test
    fun moveHerePutsThePickedIconsOnThePageInViewAndCancelTakesItBack() {
        start()
        enterSelection()
        boxAdaAndBob()
        tapText("Next")
        home.pass(600)
        tapText("Move here")
        assertEquals(Slot(1, 0, 3), home.place("Ada"))
        assertEquals(Slot(1, 1, 3), home.place("Bob"))
        home.tap(rule.onNodeWithContentDescription("Cancel selection", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)
        assertEquals(Slot(0, 0, 3), home.place("Ada"))
        assertEquals(Slot(0, 1, 3), home.place("Bob"))
    }

    @Test
    fun pickedIconsBecomeOneFolder() {
        start()
        enterSelection()
        boxAdaAndBob()
        tapText("Folder")
        val folder = home.store.state.items.single { it.kind == ItemKind.FOLDER }
        assertEquals(listOf(home.key("Ada"), home.key("Bob")), folder.children)
    }

    @Test
    fun anIconMenuStartsASelectionWithThatIcon() {
        start()
        home.hold(home.middle(item("Cat")))
        home.let()
        tapText("Select multiple")
        home.pass(500)
        assertTrue(picked("Cat"))
        assertFalse(picked("Ada"))
    }

    @Test
    fun aSwipeRightOnTheFirstPageOpensTheGlancePageAndBackAgain() {
        start()
        val y = home.cell(0, 4).y
        val left = home.cell(0, 4).x
        val right = home.cell(3, 4).x
        swipe(Offset(left, y), Offset(right, y))
        assertTrue("the left page did not open", home.exists("glance"))
        swipe(Offset(right, y), Offset(left * 0.3f, y))
        home.pass(600)
        assertFalse(home.exists("glance"))
    }

    @Test
    fun theOtherPagesStillTurnBothWays() {
        start()
        val y = home.cell(0, 4).y
        val left = home.cell(0, 4).x
        val right = home.cell(3, 4).x
        swipe(Offset(right, y), Offset(left, y))
        assertTrue(home.shown(item("Dan")))
        swipe(Offset(left, y), Offset(right, y))
        assertFalse("a swipe back from page two is not a swipe to the left page", home.exists("glance"))
        assertTrue(home.shown(item("Ada")))
    }

    @Test
    fun googlesPanelFollowsTheFingerWhenTheGoogleAppAllowsIt() {
        val feed = FakeFeed(available = true)
        home.actions.fakeFeed = feed
        start()
        val y = home.cell(0, 4).y
        swipe(Offset(home.cell(0, 4).x, y), Offset(home.cell(3, 4).x, y))
        assertEquals("start", feed.calls.first())
        assertTrue("scroll" in feed.calls)
        assertEquals("end", feed.calls.last())
        assertFalse(home.exists("glance"))
    }

    @Test
    fun whenGoogleRefusesItsPanelTheSwipeShowsThemeLabsPage() {
        val feed = FakeFeed(available = false)
        home.actions.fakeFeed = feed
        start()
        val y = home.cell(0, 4).y
        swipe(Offset(home.cell(0, 4).x, y), Offset(home.cell(3, 4).x, y))
        assertTrue(home.exists("glance"))
        assertTrue(feed.calls.isEmpty())
    }

    @Test
    fun choosingDiscoverLaterTakesEffectAtOnce() {
        val feed = FakeFeed(available = true)
        home.actions.fakeFeed = feed
        start(HomeConfig(leftPage = LeftPage.NONE))
        val y = home.cell(0, 4).y
        val left = home.cell(0, 4).x
        val right = home.cell(3, 4).x
        swipe(Offset(left, y), Offset(right, y))
        assertTrue(feed.calls.isEmpty())
        home.store.update { it.copy(config = it.config.copy(leftPage = LeftPage.DISCOVER)) }
        home.pass(600)
        swipe(Offset(left, y), Offset(right, y))
        assertEquals("start", feed.calls.firstOrNull())
    }

    @Test
    fun theLeftPageCanBeTurnedOff() {
        start(HomeConfig(leftPage = LeftPage.NONE))
        val y = home.cell(0, 4).y
        swipe(Offset(home.cell(0, 4).x, y), Offset(home.cell(3, 4).x, y))
        assertFalse(home.exists("glance"))
    }

    @Test
    fun theTaskbarCanBeTakenAway() {
        home.start(apps, listOf(clock), dock = listOf(home.icon("Ada", 0, 0, 0)))
        assertTrue(home.exists("dock:${home.id("Ada")}"))
        val with = home.bounds("pager").height
        home.store.update { it.copy(config = it.config.copy(taskbar = false)) }
        home.pass(600)
        assertFalse(home.exists("dock:${home.id("Ada")}"))
        assertTrue("the pages get the room", home.bounds("pager").height > with)
        assertEquals("its icons are kept", 1, home.store.state.dock!!.size)
        home.store.update { it.copy(config = it.config.copy(taskbar = true)) }
        home.pass(600)
        assertTrue(home.exists("dock:${home.id("Ada")}"))
    }

    @Test
    fun anEmptyPageIsAddedAndRemovedByHand() {
        start()
        home.hold(home.cell(2, 4))
        home.let()
        tapText("Edit pages")
        home.pass(600)
        home.tap(rule.onNodeWithTag("addPage", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)
        assertEquals(3, home.store.state.pageCount)
        home.tap(rule.onNodeWithContentDescription("Remove page 3", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)
        assertEquals(2, home.store.state.pageCount)
    }
}
