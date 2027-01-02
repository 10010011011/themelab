package app.themelab.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.themelab.launcher.BuildConfig
import app.themelab.launcher.Lab
import app.themelab.launcher.data.AppState
import app.themelab.launcher.data.HomeStore
import app.themelab.launcher.logic.DrawerStyle
import app.themelab.launcher.logic.GestureAction
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.LeftPage
import app.themelab.launcher.logic.Pages
import app.themelab.launcher.system.Perm
import app.themelab.launcher.system.ShizukuBridge
import app.themelab.launcher.system.ShizukuState
import app.themelab.launcher.system.SystemActions
import app.themelab.launcher.theme.IconLook
import app.themelab.launcher.theme.IconPack
import app.themelab.launcher.theme.IconShape
import app.themelab.launcher.theme.ThemeLayout
import app.themelab.launcher.theme.ThemeSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Page(val title: String) {
    HUB("Home settings"), HOME("Home screen"), DRAWER("App drawer"), GESTURES("Gestures"), LOOK("Theme and icons"),
    HIDDEN("Hidden apps"), PAUSED("Paused apps"), BACKUP("Backup"),
}

@Composable
fun HomeSettings(store: HomeStore, appState: AppState, env: ItemEnv, actions: HomeActions, onScreen: (Screen) -> Unit, onClose: () -> Unit) {
    var page by remember { mutableStateOf(Page.HUB) }
    val state = store.state
    val c = state.config

    fun set(change: (HomeConfig) -> HomeConfig) {
        val old = store.state.config
        store.update { s ->
            val next = change(s.config)
            val items = if (next.grid != s.config.grid) HomeLayout.fitToGrid(s.items, next.grid, next.autoRemovePages) else s.items
            Pages.tidy(s.copy(config = next, items = items))
        }
        val new = store.state.config
        if (old.accent != new.accent || listOf(old.iconPack, old.iconShape, old.iconLook, old.themeId) != listOf(new.iconPack, new.iconShape, new.iconLook, new.themeId)) Lab.apps.refresh()
    }

    androidx.activity.compose.BackHandler(enabled = page != Page.HUB) { page = Page.HUB }
    val lists = page == Page.HIDDEN
    LabPage(page.title, onDone = onClose, onBack = if (page == Page.HUB) null else ({ page = Page.HUB }), scroll = !lists) {
        when (page) {
            Page.HUB -> Hub(c, state.hidden.size, onPage = { page = it }, onScreen = onScreen)
            Page.HOME -> HomePage(c, ::set, state.pageCount, onScreen)
            Page.DRAWER -> DrawerPage(c, ::set, state.removedFromHome.size) { store.update { it.copy(removedFromHome = emptySet()) } }
            Page.GESTURES -> GesturePage(c, ::set, actions)
            Page.LOOK -> LookPage(store, ::set)
            Page.HIDDEN -> HiddenPage(store, appState, env)
            Page.PAUSED -> PausedPage(appState, env, onScreen)
            Page.BACKUP -> BackupPage(actions)
        }
    }
}

@Composable
private fun Hub(c: HomeConfig, hidden: Int, onPage: (Page) -> Unit, onScreen: (Screen) -> Unit) {
    val paused by Lab.pause.book.collectAsState()
    Group {
        NavRow("Home screen", "Grid, labels, icon size, dock", UiIcons.Home, "${c.cols} \u00d7 ${c.rows}") { onPage(Page.HOME) }
        NavRow("App drawer", "Style, columns, suggestions", UiIcons.Apps) { onPage(Page.DRAWER) }
        NavRow("Gestures", "Swipe down, double tap, the left page", UiIcons.Touch) { onPage(Page.GESTURES) }
        NavRow("Theme and icons", "Theme packs, icon shape, icon packs", UiIcons.Palette) { onPage(Page.LOOK) }
        NavRow("Widget & app links", "Sonora, Google Weather, timers and linked apps", UiIcons.Widgets) { onScreen(Screen.WidgetLinks()) }
    }
    Group {
        NavRow("Dynamic Island", "What it shows, position and size", UiIcons.Island) { onScreen(Screen.Island) }
        NavRow("Permissions", "What ThemeLab may do, and why", UiIcons.Shield) { onScreen(Screen.Permissions) }
    }
    Group {
        NavRow("Hidden apps", icon = UiIcons.Hide, value = if (hidden > 0) "$hidden" else "") { onPage(Page.HIDDEN) }
        NavRow("Paused apps", icon = UiIcons.Hourglass, value = if (paused.until.isNotEmpty()) "${paused.until.size}" else "") { onPage(Page.PAUSED) }
        NavRow("Backup", "Save or bring back layout and settings", UiIcons.Save) { onPage(Page.BACKUP) }
    }
    Note("ThemeLab ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}). Free software under the GNU GPL v3. Internet is used only for weather and the optional Web Sandbox.")
}

@Composable
private fun HomePage(c: HomeConfig, set: ((HomeConfig) -> HomeConfig) -> Unit, pages: Int, onScreen: (Screen) -> Unit) {
    Group {
        SwitchRow("Taskbar", c.taskbar, "The row of favourite apps at the bottom. Off gives the pages more room; its icons are kept.") { v ->
            set { it.copy(taskbar = v) }
        }
        SwitchRow("Remove empty pages automatically", c.autoRemovePages, "Off: an empty page stays until you remove it.") { v ->
            set { it.copy(autoRemovePages = v) }
        }
        NavRow("Pages", "Add, move or remove pages", UiIcons.Apps, "$pages") { onScreen(Screen.Pages) }
    }
    Group {
        ChoiceRow("Columns", listOf("3" to 3, "4" to 4, "5" to 5, "6" to 6), c.cols) { v -> set { it.copy(cols = v) } }
        ChoiceRow("Rows", listOf("5" to 5, "6" to 6, "7" to 7, "8" to 8, "12" to 12, "16" to 16), c.rows) { v -> set { it.copy(rows = v) } }
        StepRow("Icon size", "${c.iconScale}%", { set { it.copy(iconScale = (it.iconScale - 5).coerceAtLeast(70)) } }) {
            set { it.copy(iconScale = (it.iconScale + 5).coerceAtMost(130)) }
        }
        SwitchRow("App labels", c.showLabels) { v -> set { it.copy(showLabels = v) } }
        SwitchRow("Dock background", c.dockBackground) { v -> set { it.copy(dockBackground = v) } }
    }
    Group {
        SwitchRow("Notification dots", c.dots, "A dot on apps with something new. Needs notification access.") { v -> set { it.copy(dots = v) } }
        SwitchRow("Add new apps to the home screen", c.addNewApps) { v -> set { it.copy(addNewApps = v) } }
        SwitchRow("Lock the layout", c.locked, "Long press still opens menus, but nothing moves.") { v -> set { it.copy(locked = v) } }
    }
}

@Composable
private fun DrawerPage(c: HomeConfig, set: ((HomeConfig) -> HomeConfig) -> Unit, removedCount: Int, onRestoreRemoved: () -> Unit) {
    Group {
        ChoiceRow(
            "Style",
            listOf("Swipe-up drawer" to DrawerStyle.SWIPE_UP, "Side tray" to DrawerStyle.SIDE_TRAY, "No drawer (all apps on home)" to DrawerStyle.NONE),
            c.drawer,
        ) { v -> set { it.copy(drawer = v) } }
        SwitchRow(
            "Show all apps on home pages",
            c.showAllAppsOnHome,
            "Places every app on your home pages while keeping the app drawer available. Apps you remove stay removed.",
        ) { v -> set { it.copy(showAllAppsOnHome = v, orbitAll = v) } }
        if (removedCount > 0 && (c.showAllAppsOnHome || c.drawer == DrawerStyle.NONE)) {
            NavRow("Restore removed apps", "Bring back apps you removed from home pages", value = "$removedCount") { onRestoreRemoved() }
        }
        ChoiceRow("Columns", listOf("3" to 3, "4" to 4, "5" to 5, "6" to 6), c.drawerCols) { v -> set { it.copy(drawerCols = v) } }
        SwitchRow("Suggested apps", c.suggestions, "A first row with the apps you open most. It is counted on the phone and stays there.") { v ->
            set { it.copy(suggestions = v) }
            if (!v) Lab.launches.forget()
        }
    }
}

@Composable
private fun GesturePage(c: HomeConfig, set: ((HomeConfig) -> HomeConfig) -> Unit, actions: HomeActions) {
    val all = GestureAction.entries.map { it.label to it }
    Group {
        ChoiceRow("Swipe down", all, c.swipeDown) { v -> set { it.copy(swipeDown = v) } }
        ChoiceRow("Double tap", all, c.doubleTap) { v -> set { it.copy(doubleTap = v) } }
    }
    Group {
        ChoiceRow(
            "Swipe right on the first page", LeftPage.entries.map { it.label to it }, c.leftPage,
            "Google feed shows Google's own panel where Google allows it, otherwise ThemeLab's page slides in the same way. A swipe never opens an app.",
        ) { v -> set { it.copy(leftPage = v) } }
    }
    if (GestureAction.LOCK in listOf(c.swipeDown, c.doubleTap) && !SystemActions.canLock()) {
        Group {
            StatusRow(
                "Locking the screen", "Android lets only an accessibility service (or Shizuku) lock the screen without breaking fingerprint unlock.",
                good = false, state = "Not possible yet", action = "Turn on",
            ) { actions.ask(Perm.ACCESSIBILITY) }
        }
    }
    Note("Swipe up opens the app drawer. Double tap and long press work on empty places of the home screen.")
}

@Composable
private fun LookPage(store: HomeStore, set: ((HomeConfig) -> HomeConfig) -> Unit) {
    val context = LocalContext.current
    val c = store.state.config
    val themes by Lab.themes.themes.collectAsState()
    val problems by Lab.themes.problems.collectAsState()
    val packs by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { IconPack.installed(context) } }
    Heading("Device themes (${themes.size})")
    var selected by remember(c.themeId) { mutableStateOf(c.themeId) }
    val current = themes.find { it.id == selected } ?: themes.first()
    ThemeStrip(themes, current.id) { selected = it }
    androidx.compose.runtime.key(current.id) { ThemeCard(current, current.id == c.themeId, store) }
    problems.forEach { Note(it, LocalLab.current.warn) }
    AppearanceControls(c, themes, set)
    Heading("Icons")
    Group {
        ChoiceRow("Shape", listOf("From theme" to "") + IconShape.entries.map { it.label to it.id }, c.iconShape) { v -> set { it.copy(iconShape = v) } }
        ChoiceRow(
            "Look", listOf("From theme" to "") + IconLook.entries.map { it.label to it.id }, c.iconLook,
            "One colour uses the monochrome picture that many apps ship; the others are toned to match.",
        ) { v -> set { it.copy(iconLook = v) } }
        ChoiceRow(
            "Icon pack", listOf("None" to "") + packs.map { (pkg, label) -> label to pkg }, c.iconPack,
            if (packs.isEmpty()) "None found. Packs made for Nova, ADW and most other launchers work." else null,
        ) { v -> set { it.copy(iconPack = v) } }
    }
}

@Composable
fun ThemeStrip(themes: List<ThemeSpec>, selected: String, onSelect: (String) -> Unit) {
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(selected, themes) {
        val index = themes.indexOfFirst { it.id == selected }
        if (index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == index }) list.scrollToItem(index)
    }
    androidx.compose.foundation.lazy.LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        items(themes, key = { it.id }) { spec ->
            ThemePoster(spec, selected == spec.id) { onSelect(spec.id) }
        }
    }
}

@Composable
private fun ThemePoster(spec: ThemeSpec, selected: Boolean, onSelect: () -> Unit) {
    val t = LocalLab.current
    val preview by produceState<ImageBitmap?>(null, spec.id) { value = withContext(Dispatchers.IO) { Lab.themes.picture(spec, spec.preview) } }
    val radius by androidx.compose.animation.core.animateDpAsState(if (selected) 26.dp else 18.dp, Motion.spatialFast(), label = "theme")
    val corner = androidx.compose.foundation.shape.RoundedCornerShape(radius)
    Column(Modifier.size(112.dp, 200.dp).clickable(onClick = onSelect), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(112.dp, 154.dp).border(2.dp, if (selected) t.accent else Color.Transparent, corner)
            .padding(5.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(radius - 4.dp)).background(Color(spec.colors.card)), contentAlignment = Alignment.TopCenter) {
            preview?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            val time = if (spec.id == "nocturne" || spec.id == "expressive") "09\n41" else "9:41"
            val ink = if (spec.id == "expressive") Color(spec.colors.onAccent) else Color(spec.colors.homeText)
            LabText(time, Modifier.padding(top = 11.dp), 24, ink, androidx.compose.ui.text.font.FontWeight(spec.type.clockWeight),
                align = androidx.compose.ui.text.style.TextAlign.Center)
            if (selected) Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(23.dp).background(t.accent, CircleShape), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(UiIcons.Check, "Selected", Modifier.size(16.dp), tint = t.onAccent)
            }
        }
        LabText(spec.name, size = 13, color = if (selected) t.accent else t.text, align = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun ThemeCard(spec: ThemeSpec, active: Boolean, store: HomeStore) {
    val t = LocalLab.current
    var wallpaper by remember { mutableStateOf(true) }
    var layout by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).then(t.surface(t.cardShape, t.card)).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                LabText(spec.name, size = 17)
                LabText(spec.about.ifBlank { spec.author }, size = 13, color = t.textDim)
            }
            listOf(spec.colors.accent, spec.colors.card, spec.colors.text).forEach {
                Box(Modifier.padding(start = 5.dp).size(18.dp).clip(CircleShape).background(Color(it)).border(1.dp, t.textDim.copy(alpha = 0.4f), CircleShape))
            }
        }
        if (active) LabText("In use", Modifier.padding(top = 6.dp), size = 13, color = t.good)
        if (spec.wallpaper != null || spec.home != null || !active) {
            if (spec.wallpaper != null) SwitchRow("Use its wallpaper", wallpaper) { wallpaper = it }
            if (spec.home != null) SwitchRow("Use its widgets and grid", layout, "Your icons stay and move around them.") { layout = it }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                LabButton(if (active) "Reapply defaults" else "Apply", filled = true) {
                    store.updateWithUndo {
                        val next = ThemeLayout.apply(it, spec, layout)
                        if (wallpaper && spec.wallpaper != null) next.copy(config = next.config.copy(wallpaper = spec.id)) else next
                    }
                    Lab.apps.refresh()
                }
            }
        }
    }
}

@Composable
private fun HiddenPage(store: HomeStore, appState: AppState, env: ItemEnv) {
    val hidden = store.state.hidden
    val sorted = remember(appState.all) { appState.all.sortedByDescending { it.key in hidden } }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Note("Hidden apps are left out of the drawer. They stay installed, and icons you placed yourself stay too.") }
        items(sorted, key = { it.key }) { app ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(app.icon, null, Modifier.size(38.dp))
                Box(Modifier.weight(1f)) {
                    SwitchRow(env.label(app), app.key in hidden) { v -> store.update { it.copy(hidden = if (v) it.hidden + app.key else it.hidden - app.key) } }
                }
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
}

@Composable
private fun PausedPage(appState: AppState, env: ItemEnv, onScreen: (Screen) -> Unit) {
    val t = LocalLab.current
    val book by Lab.pause.book.collectAsState()
    val strict by Lab.pause.strict.collectAsState()
    val shizuku by ShizukuBridge.state.collectAsState()
    if (book.until.isEmpty()) {
        Note("Nothing is paused. Long-press an app and choose Pause today: its icon turns grey, its notifications wait, and it is back at midnight.")
    } else {
        Group {
            book.until.keys.sorted().forEach { pkg ->
                val app = appState.all.firstOrNull { it.pkg == pkg }
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (app != null) AppPicture(app.icon, 38.dp, paused = true)
                    LabText(app?.let { env.label(it) } ?: pkg, Modifier.weight(1f).padding(horizontal = 14.dp), size = 16, lines = 1)
                    LabButton("Resume") { Lab.pause.resume(listOf(pkg)) }
                }
            }
        }
    }
    Heading("How strict")
    Group {
        SwitchRow(
            "Also pause in Android itself", strict,
            "Android then refuses to open the app from anywhere, even with ThemeLab's services off. Needs Shizuku, also to lift the pause again: if Shizuku is not running at midnight, the app stays paused until it is.",
            enabled = strict || shizuku == ShizukuState.READY,
        ) { Lab.pause.setStrict(it) }
        if (shizuku != ShizukuState.READY) NavRow("Set up Shizuku", "Optional", UiIcons.Shield) { onScreen(Screen.Permissions) }
    }
    Note("Without Shizuku a pause still holds: ThemeLab does not open the app, notification access holds its notifications back, and the accessibility service closes it when something else opens it.", t.textDim)
}

@Composable
private fun BackupPage(actions: HomeActions) {
    Group {
        NavRow("Save a backup", "Pages, dock, folders, names, settings and the island, in one text file where you choose", UiIcons.Save) { actions.backup() }
        NavRow("Bring back a backup", "Replaces the layout and settings you have now", UiIcons.Open) { actions.restore() }
    }
    Note("Widgets of other apps come back as frames: tap one to set it up again. Android gives every widget a new identity on each phone, so this step cannot be skipped.")
}
