package app.themelab.launcher.theme

import app.themelab.launcher.logic.GridSpec
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What someone who designs a theme relies on: the example works, and mistakes are named and not fatal. */
class ThemeJsonTest {

    @Test
    fun theExampleInTheDocsIsATheme() {
        val file = File("../docs/theme-template/theme.json")
        assertTrue("run from the app module: ${file.absolutePath}", file.exists())
        val parsed = ThemeJson.parse(file.readText(), "themes/template")
        assertEquals(emptyList<String>(), parsed.problems)
        val t = parsed.spec!!
        assertEquals("template", t.id)
        assertEquals("themes/template", t.dir)
        assertTrue("it shows how widgets are placed", t.home!!.items.isNotEmpty())
        t.home.items.forEach { assertTrue(HomeLayout.fits(it, t.home.grid!!)) }
    }

    @Test
    fun everyPackInTheAppLoadsWithoutAMistake() {
        val root = File("src/main/assets/themes")
        root.listFiles { f -> f.isDirectory }.orEmpty().forEach { dir ->
            val parsed = ThemeJson.parse(File(dir, "theme.json").readText(), "themes/${dir.name}")
            assertEquals("problems in ${dir.name}", emptyList<String>(), parsed.problems)
            val spec = parsed.spec!!
            listOfNotNull(spec.wallpaper, spec.preview, spec.type.font).forEach { assertTrue("${dir.name}/$it is missing", File(dir, it).exists()) }
        }
    }

    @Test
    fun whatIsLeftOutKeepsTheStockValue() {
        val t = ThemeJson.parse("""{"id":"night","colors":{"accent":"#7FF"}}""").spec!!
        assertEquals("night", t.name)
        assertEquals(0xFF77FFFF.toInt(), t.colors.accent)
        assertEquals(ThemeSpec.STOCK.colors.copy(accent = 0xFF77FFFF.toInt()), t.colors)
        assertEquals(ThemeSpec.STOCK.shapes, t.shapes)
        assertNull(t.home)
        assertTrue(ThemeJson.parse("""{"id":"you","colors":{"accent":"wallpaper"}}""").spec!!.colors.accentFromWallpaper)
    }

    @Test
    fun aMistakeIsNamedAndTheRestStillLoads() {
        val p = ThemeJson.parse(
            """{"id":"x","name":"X","colors":{"card":"blue","text":"#80FFFFFF"},"shapes":{"card":900},"icons":{"shape":"star"},"wallpaper":"../secret.jpg",
               "home":{"cols":4,"rows":6,"items":[{"kind":"widget","ref":"clock","col":0,"row":0,"w":4,"h":2},{"kind":"widget","ref":"battery","col":3,"row":0,"w":2,"h":2},{"kind":"app","ref":"a"}]}}""",
        )
        val t = p.spec!!
        assertEquals(6, p.problems.size)
        assertTrue(p.problems[0], p.problems.any { it.startsWith("colors.card") })
        assertEquals(ThemeColors().card, t.colors.card)
        assertEquals(0x80FFFFFF.toInt(), t.colors.text)
        assertEquals(ThemeShapes().card, t.shapes.card)
        assertEquals(IconShape.SYSTEM, t.icons.shape)
        assertNull("a file name cannot leave the pack", t.wallpaper)
        assertEquals(listOf("clock"), t.home!!.items.map { it.ref })
    }

    @Test
    fun aPackThatCannotBeUsedIsRefused() {
        assertNull(ThemeJson.parse("{").spec)
        assertNull(ThemeJson.parse("""{"id":"Has Spaces"}""").spec)
        assertNull("stock is taken", ThemeJson.parse("""{"id":"stock"}""").spec)
        assertNull(ThemeJson.parse("""{"id":"later","schema":99}""").spec)
    }

    @Test
    fun applyingALookKeepsEveryIcon() {
        val clock = HomeItem("w:clock", ItemKind.WIDGET, "clock", 0, 0, 0, 4, 2)
        val apps = (0..3).map { HomeItem("app:a$it", ItemKind.APP, "a$it", 0, it, 2) }
        val state = HomeState(HomeConfig(iconShape = "circle", iconPack = "p"), listOf(clock) + apps)
        val home = ThemeHome(GridSpec(5, 6), false, listOf(HomeItem("t:0:clock", ItemKind.WIDGET, "clock", 0, 0, 1, 5, 2)))
        val spec = ThemeSpec("mono", "Mono", home = home)

        val look = ThemeLayout.apply(state, spec, withLayout = false)
        assertEquals(state.items, look.items)
        assertEquals("mono", look.config.themeId)
        assertEquals("the theme's own shape shows", "", look.config.iconShape)
        assertEquals("an icon pack is the user's choice", "p", look.config.iconPack)

        val all = ThemeLayout.apply(state, spec, withLayout = true)
        assertEquals(5, all.config.cols)
        assertFalse(all.config.showLabels)
        assertEquals("one clock, the theme's", listOf("t:0:clock"), all.items.filter { it.ref == "clock" }.map { it.id })
        assertEquals(4, all.items.count { it.kind == ItemKind.APP })
        for (a in all.items) for (b in all.items) if (a !== b) assertFalse(HomeLayout.overlaps(a, b))
        // Applying it again does not pile widgets up.
        assertEquals(all.items.size, ThemeLayout.apply(all, spec, withLayout = true).items.size)
    }
}
