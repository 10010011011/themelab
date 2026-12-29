package app.themelab.launcher.theme

import app.themelab.launcher.island.IslandSettings
import app.themelab.launcher.island.IslandTheme
import app.themelab.launcher.logic.HomeCodec
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioPresetTest {
    private val original = HomeConfig(locked = true, themeId = "expressive", iconPack = "user.pack")
    private val existing = IslandSettings(blocked = setOf("blocked.app"), recentsTapHome = false)
    private val json = """{"format":"themelab-studio-v1",
        "device":{"themeId":"liquid","wallpaper":"dusk","wallpaperMotion":true,"wallpaperDim":38,
            "appearance":"AUTO","clockScale":90,"clockWeight":740,"ink":"LIGHT","iconLook":"glass","accent":"#aa00ff"},
        "island":{"islandTheme":"MATERIAL","enabled":true,"glassyIsland":true,"showRinger":false,"scale":999,"recentsTapHome":true}}"""

    @Test fun presetIsNotAFullBackup() {
        val p = StudioPreset.decode(json, original, existing)!!
        assertEquals("liquid", p.device.themeId)
        assertEquals("dusk", p.device.wallpaper)
        assertEquals(original.iconPack, p.device.iconPack)
        assertEquals(original.locked, p.device.locked)
        assertEquals(0xFFAA00FF.toInt(), p.device.accent)
        assertEquals(existing.copy(islandTheme = IslandTheme.MATERIAL, glassyIsland = true, showRinger = false, scale = 150), p.island)
        assertFalse(p.island.enabled || p.island.recentsTapHome)
        val state = HomeState(config = p.device)
        assertEquals(state, HomeCodec.decode(HomeCodec.encode(state)))
    }

    @Test fun acceptsAGradientWallpaperAndRejectsAnUnknownOne() {
        val withGradient = json.replace("\"wallpaper\":\"dusk\"", "\"wallpaper\":\"gradient:ember\"")
        val p = StudioPreset.decode(withGradient, original, existing)!!
        assertEquals("gradient:ember", p.device.wallpaper)
        assertEquals("ember", GradientPalettes.of("gradient:ember").id)
        val tinted = GradientPalettes.stops("gradient:ember", 0xFFFF7A59.toInt())
        assertEquals(4, tinted.size)
        assertTrue(tinted[2] != GradientPalettes.stops("gradient:ember", 0)[2])
        assertNull(StudioPreset.decode(withGradient.replace("gradient:ember", "gradient:none"), original, existing))
        // Every palette ships four readable stops and a stable id.
        assertEquals(GradientPalettes.all.size, GradientPalettes.ids.size)
        assertTrue(GradientPalettes.all.all { it.colors.size == 4 })
    }

    @Test fun rejectUnknownWallpapersAndCorruptFiles() {
        assertNull(StudioPreset.decode(json.replace("dusk", "file:///x"), original, existing))
        assertNull(StudioPreset.decode("not a theme", original, existing))
        assertNull(StudioPreset.decode(json.replace("v1", "v9"), original, existing))
    }

    @Test fun readsAnExportFromTheWebStudio() {
        val text = requireNotNull(javaClass.getResourceAsStream("/studio-sample.json")).bufferedReader().use { it.readText() }
        val p = StudioPreset.decode(text, original, existing)!!
        assertEquals("liquid", p.device.themeId)
        assertEquals("dusk", p.device.wallpaper)
        assertEquals(0xFF21AECE.toInt(), p.device.accent)
        assertEquals(IslandTheme.MATERIAL, p.island.islandTheme)
        assertEquals(157, p.island.pillW)
        assertEquals(20, p.island.offsetX)
        assertFalse(p.island.recentsTapHome)
    }
}