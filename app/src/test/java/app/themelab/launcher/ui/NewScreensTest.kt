package app.themelab.launcher.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.themelab.launcher.island.Glyph
import app.themelab.launcher.island.IslandAction
import app.themelab.launcher.island.IslandActivity
import app.themelab.launcher.island.IslandCallbacks
import app.themelab.launcher.island.IslandGeometry
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.IslandKind
import app.themelab.launcher.island.IslandMode
import app.themelab.launcher.island.IslandOverlay
import app.themelab.launcher.island.IslandPresenter
import app.themelab.launcher.island.IslandSettings
import app.themelab.launcher.island.IslandUiState
import app.themelab.launcher.island.MediaSpec
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.theme.ThemeIsland
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Pictures of what is new, saved next to the others in app/build/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
class NewScreensTest {
    @get:Rule
    val rule = createComposeRule()
    private val home by lazy { HomeRobot(rule) }

    private val names = listOf("Phone", "Messages", "Browser", "Camera", "Reddit", "Claude", "Maps", "Gallery", "Music", "Notes", "Mail", "Video", "Weather", "Clock", "Files")
    private val apps by lazy { names.map { home.app(it) } }

    private fun shot(name: String, tag: String = "home") {
        val image = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val dir = File("build/shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tapText(text: String) = home.tap(rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)

    private fun open(config: HomeConfig = HomeConfig()) {
        val folder = HomeItem("f:1", ItemKind.FOLDER, "Social", 0, 3, 2, children = listOf("Messages", "Mail", "Video").map { home.key(it) })
        home.start(
            apps,
            listOf(
                HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2), home.icon("Reddit", 0, 0, 2), home.icon("Claude", 0, 1, 2),
                home.icon("Maps", 0, 2, 2), folder, home.icon("Gallery", 0, 0, 3), home.icon("Music", 0, 1, 3), home.icon("Notes", 0, 0, 5),
                home.icon("Weather", 0, 3, 5), home.icon("Files", 1, 0, 0), home.icon("Clock", 1, 1, 0),
            ),
            dock = listOf("Phone", "Messages", "Browser", "Camera").map { home.icon(it, 0, 0, 0) },
            config = config,
        )
        IslandHub.setDots(mapOf("com.test.reddit" to 3, "com.test.messages" to 1))
        home.pass(300)
    }

    @Test
    fun selectingSeveral() {
        open()
        home.hold(home.cell(2, 4))
        home.let()
        shot("new-01-menu")
        tapText("Select multiple apps")
        home.pass(900)
        val from = home.middle("item:${home.id("Reddit")}") - Offset(100f, 110f)
        val to = home.middle("item:${home.id("Music")}") + Offset(70f, 60f)
        rule.onNodeWithTag("home").performTouchInput { down(from) }
        home.drag(from, to)
        home.pass(300)
        shot("new-02-box")
        home.let()
        shot("new-03-selected")
        val grab = home.middle("item:${home.id("Claude")}")
        val goal = home.cell(2, 4)
        rule.onNodeWithTag("home").performTouchInput { down(grab) }
        home.drag(grab, goal)
        home.pass(300)
        shot("new-04-carrying")
        home.let()
        tapText("Done")
        home.pass(600)
        shot("new-05-moved")
    }

    @Test
    fun pagesGlanceAndSettings() {
        open()
        // Measured before the swipe: the grid moves aside while the left page is out.
        val y = home.cell(0, 4).y
        val left = home.cell(0, 4).x
        val right = home.cell(3, 4).x
        rule.onNodeWithTag("home").performTouchInput { down(Offset(left, y)) }
        home.drag(Offset(left, y), Offset(right, y), 8)
        home.let()
        home.pass(900)
        shot("new-06-glance")
        rule.onNodeWithTag("home").performTouchInput { down(Offset(right, y)) }
        home.drag(Offset(right, y), Offset(30f, y), 8)
        home.let()
        home.pass(900)
        home.store.update { it.copy(pages = 3) }
        home.pass(300)
        home.hold(home.cell(2, 4))
        home.let()
        tapText("Edit pages")
        home.pass(900)
        shot("new-07-pages")
        tapText("Done")
        home.pass(600)
        home.hold(home.cell(2, 4))
        home.let()
        tapText("Home settings")
        home.pass(900)
        tapText("Home screen")
        home.pass(600)
        shot("new-08-home-settings")
        tapText("Done")
        home.pass(600)
        home.store.update { it.copy(config = it.config.copy(taskbar = false)) }
        home.pass(900)
        shot("new-09-no-taskbar")
    }

    @Test
    fun openedIslandSizes() {
        val music = IslandActivity(
            "m", IslandKind.MEDIA, Glyph.NOTE, "Clair de Lune", "Debussy", media = MediaSpec(true, 84_000L, 300_000L, 1f, 0L),
            actions = listOf(IslandAction("prev", Glyph.PREV, "Previous"), IslandAction("toggle", Glyph.PAUSE, "Pause"), IslandAction("next", Glyph.NEXT, "Next")),
        )
        val variants = listOf("standard" to IslandSettings(), "wide" to IslandSettings(cardW = 399, cardExtraH = 40, cardRadius = 44, cardSide = 28))
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ThemeLabTheme {
                androidx.compose.foundation.layout.Column(Modifier.testTag("islands").background(HomeRobot.WALLPAPER)) {
                    variants.forEach { (_, s) ->
                        val layout = IslandGeometry.layout(null, 1079, 2.625f, s)
                        val p = IslandPresenter.present(IslandUiState(listOf(music), IslandMode.EXPANDED), s, layout, 411f, visible = true)
                        Box(Modifier.fillMaxWidth().height(250.dp)) {
                            IslandOverlay(p, s, layout, false, ThemeIsland(), IslandCallbacks({}, {}, {}, { _, _ -> }, {}, {}, { _, _ -> }, { _, _ -> }))
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(900)
        shot("new-10-island-sizes", "islands")
    }
}
