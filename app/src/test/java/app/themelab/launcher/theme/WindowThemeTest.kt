package app.themelab.launcher.theme

import app.themelab.launcher.logic.HomeCodec
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WindowThemeTest {
    private fun pack(id: String) = ThemeJson.parse(File("src/main/assets/themes/$id/theme.json").readText())

    @Test fun itLoadsWithoutProblemsAndLeavesTheSearchRowFree() {
        val parsed = pack("window")
        assertEquals(emptyList<String>(), parsed.problems)
        val home = parsed.spec!!.home!!
        assertEquals(IconLook.PLATE, parsed.spec!!.icons.look)
        assertEquals(8, home.dock)
        assertTrue(home.items.none { it.row <= 4 && 4 < it.row + it.spanY })
    }

    @Test fun theFinerGridKeepsSizesAndTheDockHoldsEight() {
        val icon = HomeItem("a", ItemKind.APP, "a", 0, 1, 5)
        val widget = HomeItem("w", ItemKind.APPWIDGET, "w", 0, 0, 3, 4, 1)
        val before = HomeState(HomeConfig(cols = 4, rows = 6), listOf(icon, widget))
        val after = ThemeLayout.apply(before, pack("window").spec!!, withLayout = true)
        assertEquals(12, after.config.rows)
        assertEquals(8, after.config.dockMax)
        assertEquals(10, after.find("a")!!.row)
        assertEquals(1, after.find("a")!!.spanY)
        assertEquals(2, after.find("w")!!.spanY)

        val back = ThemeLayout.apply(after, pack("nord").spec!!, withLayout = true)
        assertTrue(back.config.rows <= 8)
        assertEquals(5, back.config.dockMax)
        assertEquals(1, back.find("w")!!.spanY)
    }

    @Test fun theNewSettingsSurviveABackup() {
        val state = HomeState(HomeConfig(rows = 12, dockSlots = 8, skyPlace = "26.85, 80.95", fetchName = "me@desk", commandMode = "web"), dock = emptyList())
        assertEquals(state.config, HomeCodec.decode(HomeCodec.encode(state))!!.config)
    }
}
