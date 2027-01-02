package app.themelab.launcher.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import app.themelab.launcher.logic.DrawerStyle
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.ItemKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** UI tests exercising the real default HomeConfig() with showAllAppsOnHome = true and drawer ON. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
class AllAppsDefaultTest {
    @get:Rule
    val rule = createComposeRule()
    private val home by lazy { HomeRobot(rule) }
    private val clock = HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)
    private val apps by lazy { listOf("Ada", "Bob", "Cat", "Dan", "Eve", "Fox").map { home.app(it) } }

    private fun tapText(text: String) =
        home.tap(rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)

    @Test
    fun freshDefaultPlacesAllAppsKeepsDrawerAndRespectsRemove() {
        val defaults = HomeConfig()
        assertTrue(defaults.showAllAppsOnHome)
        assertTrue(defaults.orbitAll)
        assertEquals(DrawerStyle.SWIPE_UP, defaults.drawer)

        home.start(apps, listOf(clock), dock = emptyList(), config = defaults)
        for (a in apps) {
            assertTrue("${a.label} should be placed on home by default", home.place(a.label) != null)
        }

        // Removing an app must persist across syncApps while showAllAppsOnHome is still enabled.
        home.hold(home.middle("item:${home.id("Bob")}"))
        home.let()
        tapText("Remove from home")
        home.pass(600)
        assertTrue("Bob should be gone", home.place("Bob") == null)
        assertTrue("Bob should be recorded as removed", home.key("Bob") in home.store.state.removedFromHome)

        // Trigger a fresh sync cycle by toggling taskbar/showAllAppsOnHome check path (recompose with new state tick).
        home.store.update { it.copy(config = it.config.copy(taskbar = !it.config.taskbar)) }
        home.pass(400)
        home.store.update { it.copy(config = it.config.copy(taskbar = !it.config.taskbar)) }
        home.pass(600)
        assertTrue("Bob must stay removed after re-sync", home.place("Bob") == null)

        // Drawer still opens with default SWIPE_UP and can re-add Bob cleanly.
        val midX = home.bounds("home").center.x
        val h = home.bounds("home").height
        val from = androidx.compose.ui.geometry.Offset(midX, h * 0.85f)
        val to = androidx.compose.ui.geometry.Offset(midX, h * 0.30f)
        rule.onNodeWithTag("home").performTouchInput { down(from) }
        home.drag(from, to, 8)
        home.let()
        rule.onNodeWithText("Search apps", useUnmergedTree = true).assertExists()
        // Close drawer via add-to-home flow or state check, then verify re-adding Bob clears removedFromHome.
        home.hold(home.middle("drawer:${home.key("Bob")}"))
        home.let()
        tapText("Add to home")
        home.pass(600)
        assertFalse(home.key("Bob") in home.store.state.removedFromHome)
        assertTrue("Bob should stay placed once re-added", home.place("Bob") != null)
    }
}
