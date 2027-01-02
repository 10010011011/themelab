package app.themelab.launcher.logic

/** What sits in a cell. WIDGET is drawn by ThemeLab itself, APPWIDGET is an Android widget of another app. */
enum class ItemKind { APP, WIDGET, FOLDER, APPWIDGET, SHORTCUT }

enum class DrawerStyle { SWIPE_UP, SIDE_TRAY, NONE }

enum class Appearance { LIGHT, DARK, AUTO }
enum class HomeInk { AUTO, LIGHT, DARK }
enum class ClockFace(val label: String) {
    THEME("Theme"), DIGITAL("Digital"), DIAL("Analog"), SPLIT("Split"), STACKED("Stacked"), SERIF("Serif");

    fun resolved(themeId: String): ClockFace = if (this != THEME) this else when (themeId) {
        "expressive" -> SPLIT
        "matcha", "nord" -> DIAL
        "nocturne" -> STACKED
        "bloom", "paper" -> SERIF
        else -> DIGITAL
    }
}

enum class TimeFormat(val label: String) { AUTO("System"), H12("12-hour"), H24("24-hour") }
enum class DateStyle(val label: String) { FULL("Long"), SHORT("Short"), NONE("Hidden") }

/** What a swipe to the right on the first page shows. */
enum class LeftPage(val label: String) {
    /** Google's Discover feed where the phone allows it, ThemeLab's own page where it does not. */
    DISCOVER("Google feed"),
    GLANCE("Glance page"),
    NONE("Nothing"),
}

/** What a gesture on the empty home screen does. */
enum class GestureAction(val label: String) {
    NONE("Nothing"),
    NOTIFICATIONS("Notifications"),
    QUICK_SETTINGS("Quick settings"),
    SEARCH("Search apps"),
    LOCK("Lock the screen"),
    FLASHLIGHT("Flashlight"),
}

data class HomeItem(
    val id: String,
    val kind: ItemKind,
    /** APP: app key. WIDGET: native widget name. FOLDER: title. APPWIDGET: provider component. SHORTCUT: [ShortcutRef]. */
    val ref: String,
    val page: Int,
    val col: Int,
    val row: Int,
    val spanX: Int = 1,
    val spanY: Int = 1,
    /** FOLDER: the app keys inside, in order. */
    val children: List<String> = emptyList(),
    /** APPWIDGET: the id Android gave the widget. 0 means it still has to be set up (after a restore, or placed by a theme). */
    val widgetId: Int = 0,
)

data class GridSpec(val cols: Int, val rows: Int)

data class Slot(val page: Int, val col: Int, val row: Int)

data class HomeConfig(
    val cols: Int = 4,
    val rows: Int = 6,
    val showLabels: Boolean = true,
    val drawer: DrawerStyle = DrawerStyle.SWIPE_UP,
    /** Icon size in percent. */
    val iconScale: Int = 100,
    val drawerCols: Int = 4,
    val dockBackground: Boolean = true,
    /** Icons and widgets cannot be moved by accident. */
    val locked: Boolean = false,
    /** A dot on apps that have notifications. */
    val dots: Boolean = true,
    /** A row of often used apps on top of the drawer. */
    val suggestions: Boolean = true,
    /** Put newly installed apps on the home screen. */
    val addNewApps: Boolean = false,
    val swipeDown: GestureAction = GestureAction.NOTIFICATIONS,
    val doubleTap: GestureAction = GestureAction.LOCK,
    val themeId: String = "stock",
    /** How many icons the dock holds; 0 goes by the columns. */
    val dockSlots: Int = 0,
    /** "latitude, longitude" for sunrise and sunset, typed by the user. */
    val skyPlace: String = "",
    /** The name on the system card. */
    val fetchName: String = "",
    /** What the command bar does with what is typed. */
    val commandMode: String = "",
    /** The Launchpad card's reminders, one a line. */
    val reminders: String = "",
    /** The name on the Launchpad header. */
    val osName: String = "",
    /** The app behind the Launchpad chip, by name. */
    val chipApp: String = "",
    /** The part of the screen the arrangement keeps clear, painted by hand; empty goes by the theme's picture. */
    val orbitMask: String = "",
    /** Show every installed non-hidden app on home pages while keeping the app drawer on. */
    val showAllAppsOnHome: Boolean = true,
    /** Gather every installed app round the subject, not only those on the home screen. */
    val orbitAll: Boolean = true,
    /** Weather provider: auto, open_meteo, google, or breezy. */
    val weatherSource: String = "auto",
    /** Optional linked app package per [WidgetTarget.id] (e.g. music -> app.sonora.player). */
    val widgetApps: Map<String, String> = emptyMap(),
    /** When the Manga theme turns the page, how, and every how many minutes; empty and 0 take the defaults. */
    val panelTrigger: String = "",
    val panelFlip: String = "",
    val panelMinutes: Int = 0,
    /** Empty means the theme decides. */
    val iconShape: String = "",
    val iconLook: String = "",
    /** Package name of an icon pack, or empty. */
    val iconPack: String = "",
    /** Off: a page with nothing on it stays until the person removes it. */
    val autoRemovePages: Boolean = false,
    /** The row of favourites at the bottom. Its icons are kept while it is off. */
    val taskbar: Boolean = true,
    val leftPage: LeftPage = LeftPage.DISCOVER,
    val accent: Int = 0,
    val systemPalette: Boolean = false,
    val appearance: Appearance = Appearance.DARK,
    val ink: HomeInk = HomeInk.AUTO,
    val clockScale: Int = 100,
    val clockWeight: Int = 0,
    val clockFace: ClockFace = ClockFace.THEME,
    val timeFormat: TimeFormat = TimeFormat.AUTO,
    val dateStyle: DateStyle = DateStyle.FULL,
    val dockOpacity: Int = 100,
    /** Empty follows the system. Otherwise an asset ID or the ID of a private imported image. */
    val wallpaper: String = "",
    val wallpaperDim: Int = 0,
    val wallpaperBlur: Int = 0,
    val wallpaperSaturation: Int = 100,
    val wallpaperMotion: Boolean = false,
) {
    val grid: GridSpec get() = GridSpec(cols, rows)

    /** How many icons fit in the dock. */
    val dockMax: Int get() = if (dockSlots > 0) dockSlots else (cols + 1).coerceAtMost(6)
}

data class HomeState(
    val config: HomeConfig = HomeConfig(),
    val items: List<HomeItem> = emptyList(),
    /** Null until the first start has filled it with the phone, messages, browser and camera. */
    val dock: List<HomeItem>? = null,
    /** App keys that the drawer leaves out. */
    val hidden: Set<String> = emptySet(),
    /** App keys the user removed from the home screen while showAllAppsOnHome is on. */
    val removedFromHome: Set<String> = emptySet(),
    /** Names the user gave to apps, by app key. */
    val names: Map<String, String> = emptyMap(),
    /** How many pages there are, so that empty ones are remembered. Never less than the items need. */
    val pages: Int = 1,
    /** The page the Home button goes to. */
    val mainPage: Int = 0,
) {
    val pageCount: Int get() = maxOf(pages, HomeLayout.pageCount(items), 1)

    fun find(id: String): HomeItem? = items.firstOrNull { it.id == id } ?: dock.orEmpty().firstOrNull { it.id == id }

    /** Every app key that already has a place on the home screen, in the dock or in a folder. */
    fun placedApps(): Set<String> = (items + dock.orEmpty()).flatMap {
        when (it.kind) {
            ItemKind.APP -> listOf(it.ref)
            ItemKind.FOLDER -> it.children
            else -> emptyList()
        }
    }.toSet()
}

/** Text that may hold anything, made safe for the tab-separated files. */
object Esc {
    private const val SPECIAL = "%\t\n\r|,"

    fun enc(s: String): String {
        if (s.none { it in SPECIAL }) return s
        return buildString { for (c in s) if (c in SPECIAL) append('%').append("%02X".format(c.code)) else append(c) }
    }

    fun dec(s: String): String {
        if ('%' !in s) return s
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val code = if (s[i] == '%' && i + 3 <= s.length) s.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (code != null) {
                out.append(code.toChar())
                i += 3
            } else {
                out.append(s[i])
                i++
            }
        }
        return out.toString()
    }
}

/** Names one pinned shortcut of an app ("New chat", a saved web page). */
data class ShortcutRef(val pkg: String, val id: String, val user: Long) {
    fun encode(): String = listOf(Esc.enc(pkg), Esc.enc(id), user.toString()).joinToString("|")

    companion object {
        fun decode(text: String): ShortcutRef? {
            val p = text.split('|')
            if (p.size != 3) return null
            return ShortcutRef(Esc.dec(p[0]), Esc.dec(p[1]), p[2].toLongOrNull() ?: return null)
        }
    }
}
