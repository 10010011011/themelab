package app.themelab.launcher.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.BatteryManager
import android.os.Process
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.themelab.launcher.Lab
import app.themelab.launcher.data.AppShortcut
import app.themelab.launcher.data.AppState
import app.themelab.launcher.island.CutoutRect
import app.themelab.launcher.island.IslandActivity
import app.themelab.launcher.island.IslandCallbacks
import app.themelab.launcher.island.IslandGeometry
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.island.IslandMode
import app.themelab.launcher.island.IslandOverlay
import app.themelab.launcher.island.IslandPresenter
import app.themelab.launcher.island.IslandSettings
import app.themelab.launcher.island.IslandUiState
import app.themelab.launcher.island.ClockSpec
import app.themelab.launcher.island.Glyph
import app.themelab.launcher.island.IslandAction
import app.themelab.launcher.island.IslandColors
import app.themelab.launcher.island.IslandKind
import app.themelab.launcher.island.MediaLogic
import app.themelab.launcher.island.MediaSpec
import app.themelab.launcher.island.SystemEvents
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.theme.ThemeIsland
import app.themelab.launcher.theme.ThemeSpec
import app.themelab.launcher.theme.WallpaperFiles
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Opens every screen once and saves a picture of it in app/build/shots. That catches a screen that crashes, and gives
 * whoever changes a screen or designs a theme something to look at without a phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
class ScreensTest {
    @get:Rule
    val rule = createComposeRule()
    private val home by lazy { HomeRobot(rule) }

    private fun shot(name: String, tag: String = "home") {
        val image = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        val dir = File("build/shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val names = listOf(
        "Phone", "Messages", "Browser", "Camera", "Reddit", "Claude", "Maps", "Gallery", "Music", "Notes", "Calendar", "Mail",
        "Files", "Weather", "Clock", "Bank", "Books", "Fitness", "Games", "Recorder", "Settings", "Store", "Travel", "Video", "Wallet",
    )
    private val apps by lazy { names.sorted().map { home.app(it) } }

    @Suppress("DEPRECATION")
    private fun charge(percent: Int) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, percent).putExtra(BatteryManager.EXTRA_SCALE, 100))
        Shadows.shadowOf(app.getSystemService(BatteryManager::class.java)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, percent)
    }

    private fun open() {
        charge(82)
        val folder = HomeItem("f:1", ItemKind.FOLDER, "Social", 0, 2, 2, children = listOf("Messages", "Mail", "Video", "Games", "Books").map { home.key(it) })
        home.start(
            apps,
            listOf(
                HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2), home.icon("Reddit", 0, 0, 2), home.icon("Claude", 0, 1, 2), folder,
                home.icon("Maps", 0, 3, 2), HomeItem("w:battery", ItemKind.WIDGET, "battery", 0, 0, 3, 2, 2),
                HomeItem("f:2", ItemKind.FOLDER, "Everyday", 0, 2, 3, 2, 2, children = names.takeLast(12).map { home.key(it) }),
                home.icon("Gallery", 0, 0, 5), home.icon("Music", 0, 1, 5), home.icon("Notes", 0, 2, 5), home.icon("Weather", 1, 0, 0),
            ),
            dock = listOf("Phone", "Messages", "Browser", "Camera").map { home.icon(it, 0, 0, 0) },
        )
        IslandHub.setDots(mapOf("com.test.reddit" to 3, "com.test.messages" to 1))
        Lab.pause.pauseToday(listOf("com.test.music"))
        home.pass(300)
    }

    private fun tapText(text: String) = home.tap(rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center)

    @Test
    fun homeAndItsMenus() {
        home.actions.offers = { app ->
            listOf("Search", "Popular", "Inbox", "Post").map { AppShortcut(it, app.pkg, it, HomeRobot.picture(it, 0xFF55575E.toInt()), Process.myUserHandle()) }
        }
        open()
        shot("01-home")
        home.hold(home.middle("item:${home.id("Reddit")}"))
        home.let()
        shot("02-app-menu")
        home.tap(Offset(20f, home.bounds("home").bottom - 20f))

        val from = home.middle("item:${home.id("Claude")}")
        home.hold(from)
        home.drag(from, home.cell(3, 5))
        home.pass(400)
        shot("03-dragging")
        home.let()
        home.tap(home.middle("item:f:1"))
        shot("04-folder")
    }

    @Test
    fun drawerAndSearch() {
        open()
        val low = home.cell(3, 5) + Offset(0f, -10f)
        rule.onNodeWithTag("home").performTouchInput { down(low) }
        home.drag(low, low.copy(y = low.y * 0.25f), 8)
        home.let()
        shot("05-drawer")
    }

    @Test
    fun settings() {
        open()
        home.hold(home.cell(3, 5))
        home.let()
        shot("06-home-menu")
        tapText("Home settings")
        shot("07-settings")
        tapText("Home screen")
        shot("08-home-screen-settings")
        rule.onNodeWithText("Done").assertExists()
        tapText("Done")
        home.hold(home.cell(3, 5))
        home.let()
        tapText("Dynamic Island")
        shot("09-island-settings")
        tapText("Done")
        home.hold(home.cell(3, 5))
        home.let()
        tapText("Widgets")
        home.pass(600)
        shot("10-widgets")
        tapText("Done")
        home.hold(home.cell(3, 5))
        home.let()
        tapText("Home settings")
        tapText("Permissions")
        shot("11-permissions")
        tapText("Done")
        home.hold(home.cell(3, 5))
        home.let()
        tapText("Home settings")
        tapText("Theme and icons")
        shot("12-look")
    }

    @Test
    fun resizing() {
        open()
        val battery = home.middle("item:w:battery")
        home.hold(battery)
        home.let()
        tapText("Resize")
        shot("13-resize")
    }

    /** The island in the states that matter, each under a camera hole. */
    @Test
    fun island() {
        charge(82)
        val s = IslandSettings(enabled = true)
        val density = 2.625f
        val layout = IslandGeometry.layout(CutoutRect(507, 34, 573, 100), 1079, density, s, exact = true)
        val now = System.currentTimeMillis()
        val music = IslandActivity(
            "media", IslandKind.MEDIA, Glyph.NOTE, "Midnight City", "M83", media = MediaSpec(false, 71_000L, 244_000L, 1f, 0L, true),
            actions = MediaLogic.controls(48L, false), accent = 0xFFB565D9.toInt(),
        )
        val timer = IslandActivity("t", IslandKind.TIMER, Glyph.TIMER, "Pasta", clock = ClockSpec(0L, true, running = false, frozenMs = 272_000L))
        val message = IslandActivity(
            "m", IslandKind.MESSAGE, Glyph.MESSAGE, "Alex", "Messages", "Are we still on for dinner? I booked a table for 7:30.", accent = IslandColors.GREEN, reply = true,
        )
        val call = IslandActivity(
            "c", IslandKind.CALL, Glyph.PHONE, "Sam Rivera", "Incoming call", accent = IslandColors.GREEN,
            actions = listOf(
                IslandAction("d", Glyph.HANGUP, "Decline", app.themelab.launcher.island.ActionStyle.NEGATIVE, true),
                IslandAction("a", Glyph.PHONE, "Answer", app.themelab.launcher.island.ActionStyle.POSITIVE, true),
            ),
        )
        val buds = SystemEvents.connected(SystemEvents.Link.BLUETOOTH, "Pixel Buds", 80)
        val states = listOf(
            IslandUiState(listOf(music)), IslandUiState(listOf(timer, music)), IslandUiState(listOf(SystemEvents.microphone(), SystemEvents.torch())),
            IslandUiState(listOf(buds)), IslandUiState(listOf(music), IslandMode.EXPANDED), IslandUiState(listOf(message), IslandMode.EXPANDED),
            IslandUiState(listOf(call), IslandMode.EXPANDED), IslandUiState(emptyList()),
        )
        val calls = IslandCallbacks({}, {}, {}, { _, _ -> }, {}, {}, { _, _ -> }, { _, _ -> })
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ThemeLabTheme {
                Column(Modifier.fillMaxSize().background(HomeRobot.WALLPAPER).testTag("islands").padding(top = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                    for (state in states) {
                        val set = if (state.activities.isEmpty()) s.copy(idlePill = true, idleInfo = true) else s
                        val p = IslandPresenter.present(state, set, layout, 411f, true, now)
                        Box(Modifier.width(p.widthDp.dp).height(p.heightDp.dp)) { IslandOverlay(p, set, layout, false, ThemeIsland(), calls) }
                    }
                }
            }
        }
        home.pass(900)
        shot("14-island", "islands")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-mdpi")
    fun phaseTwoPacksAndWallpapers() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Lab.themes.load()
        val packs = Lab.themes.themes.value
        assertEquals(Lab.themes.problems.value.joinToString(), ThemeSpec.baseIds, packs.take(ThemeSpec.baseIds.size).map { it.id })
        val icons = apps.take(4).mapIndexed { i, app -> home.icon(app.label, 0, i, 4) }
        val clock = HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)
        val battery = HomeItem("w:battery", ItemKind.WIDGET, "battery", 0, 0, 2, 2, 2)
        val brief = HomeItem("w:brief", ItemKind.WIDGET, "brief", 0, 2, 2, 2, 2)
        val timer = HomeItem("w:session", ItemKind.WIDGET, "session", 0, 0, 5, 4, 1)
        Lab.store.update { HomeState(HomeConfig(), icons + listOf(clock, battery, brief, timer), emptyList()) }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val c = Lab.store.state.config
            ThemeLabTheme(Lab.themes.byId(c.themeId), config = c) {
                HomeRoot(AppState(apps, loaded = true), Lab.store, 0, home.actions)
            }
        }
        packs.take(ThemeSpec.baseIds.size).forEach { spec ->
            assertNotNull(spec.id, Lab.themes.picture(spec, spec.preview))
            // Themes made for the user's own pictures bring no wallpaper.
            if (spec.wallpaper != null) assertNotNull(spec.id, WallpaperFiles.load(context, Lab.themes, spec.id))
            rule.runOnUiThread { Lab.store.update { it.copy(config = it.config.copy(themeId = spec.id, wallpaper = spec.id)) } }
            home.pass(900)
            shot("phase2-${spec.id}")
        }
        rule.runOnUiThread {
            Lab.store.update { it.copy(config = it.config.copy(wallpaper = "gradient:aurora", wallpaperSaturation = 80)) }
        }
        home.pass(550)
        shot("gradient-aurora")
    }

    @Test fun timerActionsStayInSyncWithTheIsland() {
        val id = app.themelab.launcher.island.FocusTimer.ID
        rule.runOnUiThread {
            val timer = Lab.focusTimer
            timer.reset()
            try {
                timer.toggle()
                assertEquals(true, timer.state.value.running)
                val a = IslandHub.ui.value.activities.first { it.id == id }
                assertEquals(IslandKind.TIMER, a.kind)
                assertEquals(true, IslandHub.performAction(id, "toggle"))
                assertEquals(false, timer.state.value.running)
                assertEquals(true, timer.state.value.active)
                assertEquals(true, IslandHub.performAction(id, "stop"))
                assertEquals(false, timer.state.value.active)
                assertEquals(false, IslandHub.ui.value.activities.any { it.id == id })
            } finally { timer.reset() }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-mdpi")
    fun compactIslandsAndQuickActions() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ThemeLabTheme {
                Column(Modifier.fillMaxSize().background(LocalLab.current.sheet).testTag("styles").padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    app.themelab.launcher.island.IslandTheme.entries.forEach { style ->
                        IslandStylePreview(IslandSettings(islandTheme = style, glassyIsland = style.name == "GLASS"))
                    }
                    NativeWidget("controls", Modifier.height(100.dp))
                    NativeWidget("session", Modifier.height(100.dp))
                }
            }
        }
        home.pass(800)
        shot("island-styles", "styles")
    }

    @Test
    fun backgroundChangesDoNotStealAnExpandedCard() {
        val music = IslandActivity("test:music", IslandKind.MEDIA, Glyph.NOTE, "Album")
        val call = IslandActivity("test:call", IslandKind.CALL, Glyph.PHONE, "Incoming", autoExpand = true)
        val s = IslandSettings(enabled = true)
        val layout = IslandGeometry.layout(null, 1080, 3f, s)
        fun focused() = IslandPresenter.present(IslandHub.ui.value, s, layout, 360f, true).focused?.id
        rule.runOnUiThread {
            try {
                IslandHub.post(music)
                IslandHub.expand(music)
                IslandHub.post(call)
                assertEquals(music.id, focused())
                IslandHub.post(SystemEvents.ringer(1, 0)!!)
                assertEquals(IslandMode.EXPANDED, IslandHub.ui.value.mode)
                assertEquals(music.id, focused())
                IslandHub.remove(call.id)
                assertEquals(music.id, focused())
            } finally {
                IslandHub.remove(music.id)
                IslandHub.remove(call.id)
                IslandHub.remove(SystemEvents.RINGER_ID)
                IslandHub.setMode(IslandMode.COLLAPSED)
            }
        }
    }

    @Test
    fun animatedWallpaperRoundTripsWithoutFlattening() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // A three-pixel, two-frame test GIF.
        val data = "data:image/gif;base64,R0lGODlhAwADAPAAAP8AAAAAACH5BAAUAAAAIf8LTkVUU0NBUEUyLjADAQAAACwAAAAAAwADAAACA4R/BQAh+QQAKAAAACwAAAAAAwADAIAAAP8AAAACA4R/BQA7"
        val id = WallpaperFiles.embedded(context, data)
        val drawable = WallpaperFiles.load(context, Lab.themes, id)
        org.junit.Assert.assertTrue(drawable is android.graphics.drawable.AnimatedImageDrawable)
        assertEquals(data, WallpaperFiles.dataUrl(context, id))
        assertEquals(null, WallpaperFiles.dataUrl(context, "../home.txt"))
        assertEquals(null, WallpaperFiles.load(context, Lab.themes, "../other-file"))
    }

    @Test
    fun islandFinishesAndBrightness() {
        val settings = IslandSettings(enabled = true, glassyIsland = true)
        val layout = IslandGeometry.layout(CutoutRect(507, 34, 573, 100), 1079, 2.625f, settings, exact = true)
        val buds = app.themelab.launcher.island.DeviceLogic.status(SystemEvents.Link.BLUETOOTH, "Pixel Buds", 80, 0)
        val split = IslandUiState(listOf(buds, SystemEvents.torch(3, 5)))
        val calls = IslandCallbacks({}, {}, {}, { _, _ -> }, {}, {}, { _, _ -> }, { _, _ -> })
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Column(Modifier.fillMaxSize().background(HomeRobot.WALLPAPER).testTag("finishes").padding(top = 24.dp), Arrangement.spacedBy(24.dp), Alignment.CenterHorizontally) {
                listOf(split, split.copy(mode = IslandMode.EXPANDED), split.copy(mode = IslandMode.EXPANDED, focus = 1),
                    IslandUiState(listOfNotNull(SystemEvents.ringer(2, 0))), IslandUiState(listOf(SystemEvents.mode(SystemEvents.Mode.AIRPLANE, true)))
                ).forEach { state ->
                    val p = IslandPresenter.present(state, settings, layout, 411f, true)
                    Box(Modifier.width(p.widthDp.dp).height(p.heightDp.dp)) { IslandOverlay(p, settings, layout, false, ThemeIsland(), calls) }
                }
            }
        }
        home.pass(800)
        shot("phase2-glass", "finishes")
    }

    /** The size of the emulator in CI, and with larger text: the tightest case there is. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun aSmallPhone() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.15f)
        open()
        shot("17-small-home")
        home.hold(home.middle("item:${home.id("Reddit")}"))
        home.let()
        shot("18-small-menu")
        home.tap(Offset(4f, home.bounds("home").bottom - 4f))
        val low = home.cell(3, 5)
        rule.onNodeWithTag("home").performTouchInput { down(low) }
        home.drag(low, low.copy(y = low.y * 0.25f), 8)
        home.let()
        shot("19-small-drawer")
    }

    @Test
    fun firstStart() {
        rule.setContent { ThemeLabTheme { Box(Modifier.testTag("first")) { Onboarding({}, {}) } } }
        shot("15-first-start", "first")
    }

    @Test
    fun everySettingsPageOpens() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ThemeLabTheme {
                Box(Modifier.testTag("page")) {
                    val env = ItemEnv(emptyMap(), emptyMap(), Lab.store.state.config, emptySet(), emptyMap(), emptyMap(), null)
                    HomeSettings(Lab.store, AppState(apps, true), env, NotingActions(), {}, {})
                }
            }
        }
        home.pass(200)
        for (page in listOf("App drawer", "Gestures", "Hidden apps", "Paused apps", "Backup")) {
            rule.onNodeWithTag("page").performTouchInput { swipeInto(page) }
            val at = rule.onNodeWithText(page, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
            rule.onNodeWithTag("page").performTouchInput { down(at) }
            rule.mainClock.advanceTimeBy(60)
            rule.onNodeWithTag("page").performTouchInput { up() }
            home.pass(500)
            shot("16-" + page.lowercase().replace(' ', '-'), "page")
            val back = rule.onNode(androidx.compose.ui.test.hasContentDescription("Back"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
            rule.onNodeWithTag("page").performTouchInput { down(back); up() }
            home.pass(500)
        }
    }

    /** The hub is longer than the screen on small phones; on this one everything is in reach. */
    private fun androidx.compose.ui.test.TouchInjectionScope.swipeInto(@Suppress("UNUSED_PARAMETER") page: String) = Unit
}
