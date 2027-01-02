package app.themelab.launcher.ui

import android.content.Intent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.AppShortcut
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.GestureAction
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.Slot
import app.themelab.launcher.system.Perm
import app.themelab.launcher.widgets.WidgetEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Everything the home screen asks of the phone. The activity does it; UI tests put in one that only takes notes. */
open class HomeActions {
    /** Things to tell the user, from work that ends after the screen that started it is gone. */
    open val messages: Flow<String> = emptyFlow()

    /** Ids of items that were added from outside the home screen, so it can turn to their page. */
    open val added: Flow<String> = emptyFlow()

    open fun launch(app: AppInfo, from: Rect?) = Unit
    open fun appInfo(app: AppInfo) = Unit
    open fun appInfo(pkg: String) = Unit
    open fun uninstall(app: AppInfo) = Unit
    open fun wallpaper() = Unit
    open suspend fun shortcuts(app: AppInfo): List<AppShortcut> = emptyList()
    open fun startShortcut(s: AppShortcut, from: Rect?) = Unit
    open fun startPinned(ref: String, from: Rect?) = Unit
    open fun refOf(s: AppShortcut): String = "${s.pkg}|${s.id}|0"

    /** Adds a widget of another app at [slot], or where there is room; [replaces] is the empty frame it fills. */
    open fun addWidget(e: WidgetEntry, spanX: Int, spanY: Int, slot: Slot?, replaces: String? = null) = Unit
    open fun setUpWidget(item: HomeItem) = Unit
    open fun reconfigure(id: Int) = Unit
    open suspend fun minutesToday(pkg: String): Int? = null

    /** Does what a gesture is set to. Returns what to tell the user when it could not be done. */
    open fun gesture(g: GestureAction): String? = null
    open fun open(intent: Intent) = Unit
    open fun ask(p: Perm) = Unit
    /** Google's Discover panel drawn over the home screen, where the Google app allows it; null when there is none. */
    open val feed: FeedOverlay? get() = null

    open fun openGoogle() = Unit
    open fun backup() = Unit
    open fun restore() = Unit
}

/** What widgets drawn by ThemeLab can ask for. */
class HomeLinks(
    val ask: (Perm) -> Unit = {},
    val search: () -> Unit = {},
    val open: (Intent) -> Unit = {},
    /** Asks for a line of text. */
    val name: (Naming) -> Unit = {},
    /** Changes a setting a widget keeps. */
    val edit: ((HomeConfig) -> HomeConfig) -> Unit = {},
    val command: (CommandMode, String) -> Unit = { _, _ -> },
    /** Opens the app whose name matches best; false when none does. */
    val launch: (String) -> Boolean = { false },
    /** Opens the Manga theme's page settings. */
    val panels: () -> Unit = {},
    /** Opens the HTML/JS editor for a Web Sandbox widget instance. */
    val editSandbox: (String) -> Unit = {},
    /** Opens the Widget & app links settings for a target category. */
    val linkWidget: (app.themelab.launcher.logic.WidgetTarget) -> Unit = {},
)

val LocalLinks = staticCompositionLocalOf { HomeLinks() }

/** A short message at the bottom, with at most one thing to do about it. */
data class Hint(val text: String, val action: String? = null, val onAction: () -> Unit = {}, val onGone: () -> Unit = {})

/** What a long-press menu belongs to, and where that is on the screen. */
sealed interface MenuTarget {
    val anchor: Rect

    data class Item(val item: HomeItem, override val anchor: Rect) : MenuTarget
    data class InFolder(val folderId: String, val app: AppInfo, override val anchor: Rect) : MenuTarget
    data class InDrawer(val app: AppInfo, override val anchor: Rect) : MenuTarget
    data class Home(override val anchor: Rect) : MenuTarget
}

sealed interface Screen {
    data object Settings : Screen
    data object Island : Screen
    data object Permissions : Screen
    data object Pages : Screen
    data class WidgetLinks(val target: app.themelab.launcher.logic.WidgetTarget? = null) : Screen
    data class SandboxEditor(val itemId: String) : Screen

    /** The widget picker, for one app or for all. */
    data class Widgets(val pkg: String?) : Screen
}

/** Something that is being given a name. */
data class Naming(val title: String, val start: String, val hint: String, val onSave: (String) -> Unit)

/** What is open on top of the home screen. */
@Stable
class HomeUi {
    var menu by mutableStateOf<MenuTarget?>(null)
    var folderId by mutableStateOf<String?>(null)
    var screen by mutableStateOf<Screen?>(null)
    var resizeId by mutableStateOf<String?>(null)
    var naming by mutableStateOf<Naming?>(null)

    /** The command bar's input, while it is open. */
    var command by mutableStateOf<CommandRequest?>(null)

    /** The Freefall theme's clear area is being painted. */
    var masking by mutableStateOf(false)

    /** The Manga theme's page settings are open. */
    var panels by mutableStateOf(false)

    /** Set while several icons are being picked. */
    var selection by mutableStateOf<SelectState?>(null)

    /** A paused app that was tapped. */
    var asleep by mutableStateOf<AppInfo?>(null)
    var hint by mutableStateOf<Hint?>(null)
        private set

    fun say(h: Hint?) {
        val old = hint
        hint = h
        if (old != h) old?.onGone?.invoke()
    }

    fun say(text: String) = say(Hint(text))

    /** Closes what is on top. False when nothing was open. */
    fun back(): Boolean {
        when {
            naming != null -> naming = null
            command != null -> command = null
            masking -> masking = false
            panels -> panels = false
            asleep != null -> asleep = null
            menu != null -> menu = null
            resizeId != null -> resizeId = null
            screen != null -> screen = null
            folderId != null -> folderId = null
            else -> return false
        }
        return true
    }

    fun closeAll() {
        while (back()) Unit
    }
}
