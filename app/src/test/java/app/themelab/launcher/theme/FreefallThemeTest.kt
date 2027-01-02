package app.themelab.launcher.theme

import app.themelab.launcher.logic.HomeCodec
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.Orbit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FreefallThemeTest {
    private val parsed = ThemeJson.parse(File("src/main/assets/themes/freefall/theme.json").readText())

    @Test fun itBringsOutlinesToGatherRoundAndNoWallpaper() {
        assertEquals(emptyList<String>(), parsed.problems)
        val spec = parsed.spec!!
        assertEquals("wallpaper.jpg", spec.wallpaper)
        assertTrue(File("src/main/assets/themes/freefall/${spec.wallpaper}").isFile)
        val shapes = spec.orbit!!
        val mask = Orbit.Mask.of(shapes, 1080f / 2460f)
        val (x, y) = Orbit.toScreen(shapes.focusX, shapes.focusY, shapes.aspect, 1080f / 2460f)
        assertTrue(mask.blockedAt(x, y))
        assertEquals(120, Orbit.arrange(120, 432f, 984f, 40f, 56f, mask, x, y).spots.size)
    }

    @Test fun theOwnChoicesSurviveABackup() {
        val text = Orbit.Mask.of(parsed.spec!!.orbit!!, 0.44f).toText()
        val config = HomeConfig(orbitMask = text, orbitAll = false, showAllAppsOnHome = false, weatherSource = "google", widgetApps = mapOf("music" to "app.sonora.player"))
        assertEquals(config, HomeCodec.decode(HomeCodec.encode(HomeState(config, dock = emptyList())))!!.config)
    }

    @Test fun defaultsShowAllAppsOnPagesWithDrawerOn() {
        val defaults = HomeConfig()
        assertTrue(defaults.showAllAppsOnHome)
        assertTrue(defaults.orbitAll)
        assertEquals(app.themelab.launcher.logic.DrawerStyle.SWIPE_UP, defaults.drawer)
    }
}
