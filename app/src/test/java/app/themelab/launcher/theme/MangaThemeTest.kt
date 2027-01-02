package app.themelab.launcher.theme

import app.themelab.launcher.logic.HomeCodec
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MangaThemeTest {
    private val dir = "src/main/assets/themes/manga"

    @Test fun itShipsItsLetteringButNoPanels() {
        val parsed = ThemeJson.parse(File("$dir/theme.json").readText())
        assertEquals(emptyList<String>(), parsed.problems)
        val spec = parsed.spec!!
        assertNull(spec.wallpaper)
        assertEquals(IconLook.INK, spec.icons.look)
        assertTrue(File("$dir/Bangers.ttf").isFile && File("$dir/${spec.type.font}").isFile)
        val panels = File("$dir/panels").listFiles()?.filter { it.isFile }.orEmpty()
        assertEquals(22, panels.size)
        assertTrue(panels.all { app.themelab.launcher.logic.isPanelName(it.name) })
    }

    @Test fun thePageChoicesSurviveABackup() {
        val config = HomeConfig(panelTrigger = "timer", panelFlip = "fade", panelMinutes = 30)
        assertEquals(config, HomeCodec.decode(HomeCodec.encode(HomeState(config, dock = emptyList())))!!.config)
    }
}
