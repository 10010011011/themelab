package app.themelab.launcher.theme

import app.themelab.launcher.logic.GridSpec
import app.themelab.launcher.logic.ClockFace
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.Orbit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The outline icons are cut to. SYSTEM is what the phone maker chose. */
enum class IconShape(val id: String, val label: String) {
    SYSTEM("system", "System"),
    CIRCLE("circle", "Circle"),
    SQUIRCLE("squircle", "Squircle"),
    ROUNDED("rounded", "Rounded"),
    SQUARE("square", "Square"),
    TEARDROP("teardrop", "Teardrop"),

    // Shapes in the spirit of Material 3 Expressive.
    COOKIE("cookie", "Cookie"),
    CLOVER("clover", "Clover"),
    FLOWER("flower", "Flower"),
    SUNNY("sunny", "Sunny"),
    ;

    companion object {
        fun of(id: String): IconShape? = entries.firstOrNull { it.id == id }
    }
}

enum class IconLook(val id: String, val label: String) {
    ORIGINAL("original", "Original"),

    /** One colour on a plain plate, from the icon's own monochrome layer when it has one. */
    MONO("mono", "One colour"),
    GLASS("glass", "Glass"),

    /** The icon's glyph in its own colour on a dark disc. */
    PLATE("plate", "Dark disc"),

    /** The whole icon in black and white with an inked outline. */
    INK("ink", "Manga ink"),
    ;

    companion object {
        fun of(id: String): IconLook? = entries.firstOrNull { it.id == id }
    }
}

/** Every colour the launcher draws with, as ARGB. */
data class ThemeColors(
    val accent: Int = 0xFFFFFFFF.toInt(),
    val onAccent: Int = 0xFF000000.toInt(),
    /** Take the accent from the wallpaper colours (Material You) in place of [accent]. */
    val accentFromWallpaper: Boolean = false,
    /** Take the backgrounds and text colours from the wallpaper too, as Material 3 does. */
    val surfacesFromWallpaper: Boolean = false,
    val sheet: Int = 0xFA0E0E10.toInt(),
    val card: Int = 0xFF1C1C1F.toInt(),
    val cardHigh: Int = 0xFF2B2B2F.toInt(),
    val text: Int = 0xFFFFFFFF.toInt(),
    val textDim: Int = 0xFFA1A1A8.toInt(),
    val homeText: Int = 0xFFFFFFFF.toInt(),
    val dock: Int = 0x47000000,
    val folder: Int = 0x47FFFFFF,
    val scrim: Int = 0x8F000000.toInt(),
    val good: Int = 0xFF30D158.toInt(),
    val warn: Int = 0xFFFFB340.toInt(),
    val danger: Int = 0xFFFF6961.toInt(),
    /** A ruled edge around cards, the dock and menus; fully transparent draws none. */
    val border: Int = 0,
)

/** Corner radii in dp. */
data class ThemeShapes(
    val card: Int = 24,
    val chip: Int = 20,
    val menu: Int = 26,
    val folder: Int = 18,
    val dock: Int = 30,
    val widget: Int = 24,
    /** Space around each widget inside its cells: half of what is seen between two of them. */
    val gap: Int = 6,
)

data class ThemeIcons(
    val shape: IconShape = IconShape.SYSTEM,
    val look: IconLook = IconLook.ORIGINAL,
    /** Colours of the one-colour look. */
    val fg: Int = 0xFFFFFFFF.toInt(),
    val bg: Int = 0xFF1C1C1F.toInt(),
)

data class ThemeType(
    /** A .ttf or .otf file inside the pack, or null for the phone's own font. */
    val font: String? = null,
    val clockWeight: Int = 300,
    /** The phone's fixed-width face, when the pack brings no font file. */
    val monospace: Boolean = false,
)

data class ThemeIsland(val fill: Int = 0xFF000000.toInt(), val radius: Int = 38)

/** What a theme puts on the home screen when it is applied: its widgets, and the grid they were made for. */
data class ThemeHome(val grid: GridSpec?, val labels: Boolean?, val items: List<HomeItem>, val dock: Int = 0)

/**
 * A whole look. A theme pack is a folder in assets/themes with a theme.json (and optionally a wallpaper, a preview
 * picture and a font); anything it leaves out keeps the value of [STOCK]. See docs/THEMES.md.
 */
data class ThemeSpec(
    val id: String,
    val name: String,
    val author: String = "",
    val about: String = "",
    val colors: ThemeColors = ThemeColors(),
    val shapes: ThemeShapes = ThemeShapes(),
    val icons: ThemeIcons = ThemeIcons(),
    val type: ThemeType = ThemeType(),
    val island: ThemeIsland = ThemeIsland(),
    /** File names inside the pack. */
    val wallpaper: String? = null,
    val preview: String? = null,
    val home: ThemeHome? = null,
    /** A picture tiled pixel for pixel over the home screen, whatever wallpaper is under it: paper grain. */
    val texture: String? = null,
    /** Set, the home screen gathers its icons round this picture's subject instead of laying them in a grid. */
    val orbit: Orbit.Shapes? = null,
    /** Where the pack lives in the assets; empty for the built-in one. */
    val dir: String = "",
) {
    companion object {
        val STOCK = ThemeSpec("stock", "Default", "ThemeLab", "The original ThemeLab layout and system icons.",
            dir = "stock", preview = "preview.jpg", wallpaper = "wallpaper.jpg")
        val baseIds = listOf("stock", "expressive", "liquid", "one95", "one10", "focus", "nord", "bloom", "matcha", "dune", "nocturne", "paper", "window", "launchpad", "freefall", "manga")
    }
}

/** Reads theme.json. A mistake in one value is reported and that value keeps its default; the rest still loads. */
object ThemeJson {
    const val SCHEMA = 1
    private val ID = Regex("[a-z0-9_-]{1,40}")
    private val FILE = Regex("[A-Za-z0-9._-]{1,80}")

    class Parsed(val spec: ThemeSpec?, val problems: List<String>)

    /** #RGB, #RRGGBB or #AARRGGBB. */
    fun color(text: String): Int? {
        val h = text.trim().removePrefix("#")
        if (!text.trim().startsWith("#") || h.any { it.digitToIntOrNull(16) == null }) return null
        return when (h.length) {
            3 -> color("#" + h.map { "$it$it" }.joinToString(""))
            6 -> (0xFF000000L or h.toLong(16)).toInt()
            8 -> h.toLong(16).toInt()
            else -> null
        }
    }

    private class Reader(val o: JSONObject, val path: String, val problems: MutableList<String>) {
        fun color(key: String, old: Int): Int {
            if (!o.has(key)) return old
            return color(o.optString(key)) ?: old.also { problems += "$path.$key is not a colour (#RRGGBB or #AARRGGBB)" }
        }

        fun int(key: String, old: Int, range: IntRange): Int {
            if (!o.has(key)) return old
            val v = (o.opt(key) as? Number)?.toInt()
            if (v == null || v !in range) {
                problems += "$path.$key must be a number from ${range.first} to ${range.last}"
                return old
            }
            return v
        }

        fun file(key: String): String? {
            val v = o.optString(key)
            if (v.isEmpty()) return null
            if (FILE.matches(v)) return v
            problems += "$path.$key must be a plain file name inside the pack"
            return null
        }
    }

    private fun JSONObject.part(name: String, problems: MutableList<String>) = Reader(optJSONObject(name) ?: JSONObject(), name, problems)

    private fun items(list: JSONArray?, grid: GridSpec, problems: MutableList<String>): List<HomeItem> {
        val out = ArrayList<HomeItem>()
        for (i in 0 until (list?.length() ?: 0)) {
            val o = list?.optJSONObject(i) ?: continue
            val kind = ItemKind.entries.firstOrNull { it.name.equals(o.optString("kind"), ignoreCase = true) }
            val ref = o.optString("ref")
            if ((kind != ItemKind.WIDGET && kind != ItemKind.APPWIDGET) || ref.isEmpty()) {
                problems += "home.items[$i] needs kind (widget or appwidget) and ref"
                continue
            }
            val item = HomeItem(
                "t:$i:$ref", kind, ref, o.optInt("page"), o.optInt("col"), o.optInt("row"), o.optInt("w", 2), o.optInt("h", 2),
            )
            if (HomeLayout.fits(item, grid) && out.none { HomeLayout.overlaps(it, item) }) {
                out += item
            } else {
                problems += "home.items[$i] does not fit on a ${grid.cols}x${grid.rows} grid or covers another item"
            }
        }
        return out
    }

    fun parse(text: String, dir: String = ""): Parsed {
        val problems = ArrayList<String>()
        val o = try {
            JSONObject(text)
        } catch (e: JSONException) {
            return Parsed(null, listOf("theme.json is not valid JSON: ${e.message}"))
        }
        if (o.optInt("schema", SCHEMA) > SCHEMA) return Parsed(null, listOf("made for a newer ThemeLab (schema ${o.optInt("schema")})"))
        val id = o.optString("id")
        if (!ID.matches(id) || id == ThemeSpec.STOCK.id) return Parsed(null, listOf("id must be lower-case letters, digits, - or _"))

        val c = o.part("colors", problems)
        val s = o.part("shapes", problems)
        val i = o.part("icons", problems)
        val t = o.part("type", problems)
        val n = o.part("island", problems)
        val dc = ThemeColors()
        val ds = ThemeShapes()
        val di = ThemeIcons()
        val radius = 0..60
        fun <T> choice(key: String, old: T, of: (String) -> T?): T {
            val v = i.o.optString(key)
            return if (v.isEmpty()) old else of(v) ?: old.also { problems += "icons.$key does not know \"$v\"" }
        }
        val home = o.optJSONObject("home")?.let { h ->
            val r = Reader(h, "home", problems)
            val grid = GridSpec(r.int("cols", 4, 3..6), r.int("rows", 6, 3..16))
            ThemeHome(
                grid.takeIf { h.has("cols") || h.has("rows") },
                if (h.has("labels")) h.optBoolean("labels", true) else null,
                items(h.optJSONArray("items"), grid, problems),
                r.int("dock", 0, 0..8),
            )
        }
        val spec = ThemeSpec(
            id = id,
            name = o.optString("name").ifBlank { id },
            author = o.optString("author"),
            about = o.optString("about"),
            colors = ThemeColors(
                accent = if (c.o.optString("accent") == "wallpaper") dc.accent else c.color("accent", dc.accent),
                onAccent = c.color("onAccent", dc.onAccent),
                accentFromWallpaper = c.o.optString("accent") == "wallpaper",
                surfacesFromWallpaper = c.o.optString("surfaces") == "wallpaper",
                sheet = c.color("sheet", dc.sheet), card = c.color("card", dc.card), cardHigh = c.color("cardHigh", dc.cardHigh),
                text = c.color("text", dc.text), textDim = c.color("textDim", dc.textDim), homeText = c.color("homeText", dc.homeText),
                dock = c.color("dock", dc.dock), folder = c.color("folder", dc.folder), scrim = c.color("scrim", dc.scrim),
                good = c.color("good", dc.good), warn = c.color("warn", dc.warn), danger = c.color("danger", dc.danger), border = c.color("border", dc.border),
            ),
            shapes = ThemeShapes(
                card = s.int("card", ds.card, radius), chip = s.int("chip", ds.chip, radius), menu = s.int("menu", ds.menu, radius),
                folder = s.int("folder", ds.folder, radius), dock = s.int("dock", ds.dock, radius), widget = s.int("widget", ds.widget, radius), gap = s.int("gap", ds.gap, 0..12),
            ),
            icons = ThemeIcons(
                shape = choice("shape", di.shape) { IconShape.of(it) }, look = choice("look", di.look) { IconLook.of(it) },
                fg = i.color("fg", di.fg), bg = i.color("bg", di.bg),
            ),
            type = ThemeType(t.file("font"), t.int("clockWeight", 300, 100..900), t.o.optBoolean("monospace")),
            island = ThemeIsland(n.color("fill", ThemeIsland().fill), n.int("radius", ThemeIsland().radius, 0..44)),
            wallpaper = Reader(o, "theme", problems).file("wallpaper"),
            preview = Reader(o, "theme", problems).file("preview"),
            texture = Reader(o, "theme", problems).file("texture"),
            orbit = orbit(o.optJSONObject("orbit"), problems),
            home = home,
            dir = dir,
        )
        return Parsed(spec, problems)
    }

    private fun orbit(o: JSONObject?, problems: MutableList<String>): Orbit.Shapes? {
        if (o == null) return null
        fun numbers(a: JSONArray?): List<Float> =
            (0 until (a?.length() ?: 0)).map { a!!.optDouble(it, Double.NaN).toFloat() }.takeIf { list -> list.none { it.isNaN() } }.orEmpty()
        val hero = numbers(o.optJSONArray("hero"))
        val focus = numbers(o.optJSONArray("focus"))
        val aspect = o.optDouble("aspect", 0.0).toFloat()
        val walls = o.optJSONArray("walls")
        val others = (0 until (walls?.length() ?: 0)).map { numbers(walls!!.optJSONArray(it)) }
        if (aspect <= 0f || focus.size != 2 || hero.size < 6 || hero.size % 2 != 0 || others.any { it.size < 6 || it.size % 2 != 0 }) {
            problems += "orbit: needs aspect, focus [x, y], hero [x, y, ...] and walls [[x, y, ...]]"
            return null
        }
        return Orbit.Shapes(aspect, focus[0], focus[1], hero, others)
    }

}

/** What applying a theme does to the home screen. Pure. */
object ThemeLayout {

    /**
     * Takes over the look, and with [withLayout] also the theme's grid and widgets: they get their places first, what
     * was there before flows around them, and native widgets the theme brings itself are not doubled.
     */
    fun apply(state: HomeState, spec: ThemeSpec, withLayout: Boolean): HomeState {
        val config = state.config.copy(themeId = spec.id, iconShape = "", iconLook = "", accent = 0, clockWeight = 0,
            clockFace = ClockFace.THEME, systemPalette = false)
        val home = spec.home
        if (!withLayout || home == null) return state.copy(config = config)
        val grid = home.grid ?: config.grid
        val brought = home.items.map { it.ref }.toSet()
        val kept = state.items.filterNot { it.kind == ItemKind.WIDGET && it.ref in brought || it.id.startsWith("t:") }
            .map { rescale(it, state.config.rows, grid.rows) }
        return state.copy(
            config = config.copy(cols = grid.cols, rows = grid.rows, showLabels = home.labels ?: config.showLabels, dockSlots = home.dock),
            items = HomeLayout.fitToGrid(
                home.items + if (spec.orbit != null) Orbit.clearFirstPage(kept) else kept, grid, state.config.autoRemovePages,
            ),
        )
    }

    /** A grid of more than eight rows is a fine one: places and widget heights keep their size on screen across the change. */
    private fun rescale(item: HomeItem, from: Int, to: Int): HomeItem {
        if (from == to || maxOf(from, to) <= 8) return item
        val widget = item.kind == ItemKind.WIDGET || item.kind == ItemKind.APPWIDGET
        return item.copy(
            row = item.row * to / from,
            spanY = if (widget) ((item.spanY * to + from / 2) / from).coerceIn(1, to) else item.spanY,
        )
    }
}
