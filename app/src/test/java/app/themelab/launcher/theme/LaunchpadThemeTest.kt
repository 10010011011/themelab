package app.themelab.launcher.theme

import app.themelab.launcher.logic.HomeCodec
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LaunchpadThemeTest {
    private val dir = "src/main/assets/themes/launchpad"

    @Test fun itLoadsWithItsTextureAndLeavesTheSearchRowFree() {
        val parsed = ThemeJson.parse(File("$dir/theme.json").readText())
        assertEquals(emptyList<String>(), parsed.problems)
        val spec = parsed.spec!!
        assertTrue(File("$dir/${spec.texture}").isFile)
        assertEquals(16, spec.home!!.grid!!.rows)
        assertTrue(spec.home!!.items.none { it.row <= 7 && 7 < it.row + it.spanY })
    }

    @Test fun theCardsSettingsSurviveABackup() {
        val config = HomeConfig(rows = 16, reminders = "one, two\nthree | four", osName = "PAD.OS", chipApp = "Termux")
        assertEquals(config, HomeCodec.decode(HomeCodec.encode(HomeState(config, dock = emptyList())))!!.config)
    }
}
