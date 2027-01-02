package app.themelab.launcher.theme

import app.themelab.launcher.island.IslandSettings
import app.themelab.launcher.island.IslandTheme
import app.themelab.launcher.island.Side
import app.themelab.launcher.logic.ClockFace
import app.themelab.launcher.logic.DateStyle
import app.themelab.launcher.logic.HomeCodec
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.TimeFormat
import app.themelab.launcher.ui.NativeWidgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CollectionTest {
    @Test fun eachShippedThemeHasUniqueArtworkAndValidWidgets() {
        val packs = ThemeSpec.baseIds.drop(1).map { id ->
            val pack = File("src/main/assets/themes/$id")
            val spec = ThemeJson.parse(File(pack, "theme.json").readText()).spec!!
            assertEquals(id, spec.id)
            val layout = spec.home!!
            layout.items.forEach { item ->
                assertTrue(HomeLayout.fits(item, layout.grid!!))
                assertTrue(item.ref, NativeWidgets.all.any { it.ref == item.ref })
            }
            // Themes made for the user's own pictures bring no wallpaper.
            spec.wallpaper?.let { File(pack, it).readBytes().contentHashCode() } ?: id.hashCode()
        }
        assertEquals(16, ThemeSpec.baseIds.size)
        assertEquals(packs.size, packs.distinct().size)
    }

    @Test fun clockAndDockPersistAndUnknownFieldsHaveDefaults() {
        val custom = HomeState(config = HomeConfig(clockFace = ClockFace.STACKED, dateStyle = DateStyle.SHORT,
            timeFormat = TimeFormat.H24, dockOpacity = 55, wallpaper = "gradient:sunset", wallpaperMotion = true))
        val text = HomeCodec.encode(custom)
        assertEquals(custom, HomeCodec.decode(text))
        assertEquals(ClockFace.THEME, HomeCodec.decode(text.replace("STACKED", "UNKNOWN"))!!.config.clockFace)
        assertEquals(ClockFace.DIAL, ClockFace.THEME.resolved("matcha"))
        assertEquals(ClockFace.DIGITAL, ClockFace.DIGITAL.resolved("matcha"))
        assertEquals(ClockFace.SERIF, ClockFace.THEME.resolved("paper"))
    }

    @Test fun studioKeepsIndependentStyleAndIgnoresPermissionControls() {
        val source = """{"format":"themelab-studio-v1","device":{"themeId":"nocturne","wallpaper":"gradient:ink",
            "appearance":"LIGHT","timeFormat":"H12","dateStyle":"NONE","clockFace":"DIAL","dockOpacity":2},
            "island":{"islandTheme":"AURORA","mediaArt":false,"alertMs":9500,"bubbleSide":"LEFT","enabled":true}}"""
        val preset = StudioPreset.decode(source, HomeConfig(), IslandSettings())!!
        assertEquals(ClockFace.DIAL, preset.device.clockFace)
        assertEquals(TimeFormat.H12, preset.device.timeFormat)
        assertEquals(DateStyle.NONE, preset.device.dateStyle)
        assertEquals(10, preset.device.dockOpacity)
        assertEquals(Side.LEFT, preset.island.bubbleSide)
        assertEquals(IslandTheme.AURORA, preset.island.islandTheme)
        assertEquals(8000, preset.island.alertMs)
        assertFalse(preset.island.enabled || preset.island.mediaArt)
        assertNull(StudioPreset.decode(source.replace("LEFT", "INVALID"), HomeConfig(), IslandSettings()))
    }

    @Test fun exportIsPortableWithoutAppListsPermissionsOrPrivateFilenames() {
        val config = HomeConfig(wallpaper = "wall-secret.img", accent = 0xFF517473.toInt(), clockFace = ClockFace.SPLIT,
            dateStyle = DateStyle.SHORT, timeFormat = TimeFormat.H12, dockOpacity = 50, iconShape = "circle", iconLook = "glass",
            clockWeight = 450, iconPack = "private.package")
        val island = IslandSettings(blocked = setOf("private.package"), enabled = true, recentsTapHome = true,
            bubbleSide = Side.LEFT, mediaArt = false, alertMs = 2500, islandTheme = IslandTheme.ONEUI, islandAccent = 0xFFFAA274.toInt())
        val image = "data:image/gif;base64,aGVsbG8="
        val json = StudioPreset.encode(config, island, ThemeSpec.STOCK, image)
        for (privateKey in listOf("private.package", "enabled", "recentsTapHome", "wall-secret")) assertFalse(json.contains(privateKey))
        val restored = StudioPreset.decode(json, HomeConfig(), IslandSettings(recentsTapHome = false))!!
        assertEquals(image, restored.image)
        assertEquals(config.copy(iconPack = "", wallpaper = "custom"), restored.device)
        assertEquals(island.copy(blocked = emptySet(), enabled = false, recentsTapHome = false), restored.island)
    }
}