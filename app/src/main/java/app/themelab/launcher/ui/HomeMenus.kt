package app.themelab.launcher.ui

import app.themelab.launcher.Lab
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.HomeStore
import app.themelab.launcher.data.PauseManager
import app.themelab.launcher.logic.Folders
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.HomeOps
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.Pages
import app.themelab.launcher.logic.ShortcutRef

/** Builds the long-press menus. What an entry does is here too, so a menu and its effect are read in one place. */
class HomeMenus(
    private val store: HomeStore,
    private val ui: HomeUi,
    private val env: ItemEnv,
    private val actions: HomeActions,
    private val pause: PauseManager,
    /** How many widgets each package has. */
    private val widgetCounts: Map<String, Int>,
    private val page: () -> Int,
    private val onAdded: (String) -> Unit,
    private val onLiftShortcut: (app.themelab.launcher.data.AppShortcut) -> Unit,
    private val closeDrawer: () -> Unit,
    /** Starts picking several icons, with these already picked. */
    private val onSelect: (Set<String>) -> Unit,
) {
    private fun entry(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, danger: Boolean = false, act: () -> Unit) =
        MenuEntry(label, icon, danger) {
            ui.menu = null
            act()
        }

    fun of(target: MenuTarget): MenuSpec = when (target) {
        is MenuTarget.Home -> home()
        is MenuTarget.InDrawer -> app(target.app, inDrawer = true, remove = null)
        is MenuTarget.InFolder -> app(target.app, inDrawer = false) {
            store.updateWithUndo { s ->
                val taken = Folders.take(s, target.folderId, target.app.key)
                tidy(taken.copy(removedFromHome = taken.removedFromHome + target.app.key))
            }
            removed("Taken out of the folder")
        }
        is MenuTarget.Item -> item(target.item)
    }

    private fun tidy(s: app.themelab.launcher.logic.HomeState) = Pages.tidy(s)

    private fun removed(text: String) {
        ui.say(Hint(text, "Undo", onAction = { store.undo() }, onGone = { releaseWidgets() }))
    }

    /** Widgets are given back to Android only when the message with Undo is gone. */
    private fun releaseWidgets() {
        env.widgets?.let { w -> WidgetIds.release(w, store.state) }
    }

    fun remove(item: HomeItem) {
        store.updateWithUndo { HomeOps.remove(it, item.id) }
        removed("Removed from home")
    }

    /** A theme that gathers icons round the wallpaper: nothing there has a size or a selection. */
    private fun gathered() = Lab.themes.themes.value.any { it.id == store.state.config.themeId && it.orbit != null }

    private fun item(item: HomeItem): MenuSpec {
        val orbit = gathered()
        val removeEntry = entry("Remove from home", UiIcons.Close) { remove(item) }
        val resize = entry("Resize", UiIcons.Resize) { ui.resizeId = item.id }
        val inGrid = store.state.items.any { it.id == item.id }
        return when (item.kind) {
            ItemKind.APP -> env.apps[item.ref]?.let { a -> app(a, inDrawer = false, select = { onSelect(setOf(item.id)) }.takeIf { !orbit }) { remove(item) } }
                ?: MenuSpec("App", lines = listOf(removeEntry))
            ItemKind.FOLDER -> folder(item, removeEntry, resize.takeIf { inGrid && !orbit })
            ItemKind.SHORTCUT -> {
                val pkg = ShortcutRef.decode(item.ref)?.pkg.orEmpty()
                MenuSpec(nameOf(item, env), quick = listOf(entry("App info", UiIcons.Info) { actions.appInfo(pkg) }), lines = listOfNotNull(selectEntry(item.id).takeIf { !orbit }, removeEntry))
            }
            ItemKind.WIDGET -> {
                val target = app.themelab.launcher.logic.WidgetLinks.targetForWidget(item.ref)
                val quick = buildList {
                    add(resize)
                    if (item.ref == "sandbox") add(entry("Edit HTML/JS", UiIcons.Edit) { ui.screen = Screen.SandboxEditor(item.id) })
                    if (target != null) add(entry("Linked app", UiIcons.Open) { ui.screen = Screen.WidgetLinks(target) })
                }
                MenuSpec(NativeWidgets.label(item.ref), quick = quick, lines = listOf(removeEntry))
            }
            ItemKind.APPWIDGET -> {
                val info = env.widgets?.info(item.widgetId)
                val quick = buildList {
                    add(resize)
                    if (env.widgets?.canReconfigure(item.widgetId) == true) add(entry("Settings", UiIcons.Tune) { actions.reconfigure(item.widgetId) })
                    if (info != null) add(entry("App info", UiIcons.Info) { actions.appInfo(info.provider.packageName) })
                }
                MenuSpec(info?.let { env.widgetName(it) } ?: "Widget", quick = quick, lines = listOf(removeEntry))
            }
        }
    }

    private fun folder(item: HomeItem, removeEntry: MenuEntry, resize: MenuEntry?): MenuSpec {
        val pkgs = item.children.map { it.substringBefore('/') }
        val allPaused = pkgs.filter { pause.canPause(it) }.let { p -> p.isNotEmpty() && p.all { it in env.paused } }
        return MenuSpec(
            item.ref.ifBlank { "Folder" },
            quick = listOfNotNull(
                entry("Rename", UiIcons.Edit) {
                    ui.naming = Naming("Folder name", item.ref, "Folder") { name -> store.update { Folders.rename(it, item.id, name) } }
                },
                if (allPaused) entry("Resume all", UiIcons.Play) { pause.resume(pkgs) }
                else entry("Pause all today", UiIcons.Hourglass) { pauseToday(pkgs, "These apps are") },
                resize,
            ),
            lines = listOfNotNull(
                entry("Take apart", UiIcons.Apps) { store.updateWithUndo { tidy(Folders.ungroup(it, item.id)) }; removed("Folder taken apart") },
                selectEntry(item.id).takeIf { !gathered() },
                removeEntry,
            ),
        )
    }

    private fun selectEntry(id: String) = entry("Select multiple", UiIcons.Check) { onSelect(setOf(id)) }

    fun pauseToday(pkgs: List<String>, who: String) {
        pause.pauseToday(pkgs)
        ui.say(Hint("$who paused until midnight", "Undo", onAction = { pause.resume(pkgs) }))
    }

    private fun app(a: AppInfo, inDrawer: Boolean, select: (() -> Unit)? = null, remove: (() -> Unit)?): MenuSpec {
        val name = env.label(a)
        val quick = buildList {
            add(entry("App info", UiIcons.Info) { actions.appInfo(a) })
            if (a.pkg in env.paused) {
                add(entry("Resume", UiIcons.Play) { pause.resume(listOf(a.pkg)) })
            } else if (pause.canPause(a.pkg)) {
                add(entry("Pause today", UiIcons.Hourglass) { pauseToday(listOf(a.pkg), "$name is") })
            }
            if ((widgetCounts[a.pkg] ?: 0) > 0) {
                add(entry("Widgets", UiIcons.Widgets) { closeDrawer(); ui.screen = Screen.Widgets(a.pkg) })
            }
        }
        val lines = buildList {
            if (inDrawer) add(entry("Add to home", UiIcons.Add) { addToHome(a) })
            if (select != null) add(entry("Select multiple", UiIcons.Check) { select() })
            if (remove != null) add(entry("Remove from home", UiIcons.Close) { remove() })
            add(
                entry("Rename", UiIcons.Edit) {
                    ui.naming = Naming("Name", name, a.label) { text ->
                        val clean = text.trim()
                        store.update { s -> s.copy(names = if (clean.isEmpty() || clean == a.label) s.names - a.key else s.names + (a.key to clean)) }
                    }
                },
            )
            if (inDrawer) {
                add(
                    entry("Hide from drawer", UiIcons.Hide) {
                        store.updateWithUndo { it.copy(hidden = it.hidden + a.key) }
                        ui.say(Hint("$name is hidden. Home settings, Hidden apps brings it back.", "Undo", onAction = { store.undo() }))
                    },
                )
            }
            if (!a.system) add(entry("Uninstall", UiIcons.Delete, danger = true) { actions.uninstall(a) })
        }
        return MenuSpec(
            name,
            subtitle = { actions.minutesToday(a.pkg)?.takeIf { it > 0 }?.let { m -> (if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min") + " today" }.orEmpty() },
            quick = quick, lines = lines,
            shortcuts = { if (env.isPaused(a)) emptyList() else actions.shortcuts(a) },
            onShortcut = { s -> ui.menu = null; actions.startShortcut(s, null) },
            onShortcutPress = onLiftShortcut,
        )
    }

    /** Puts an app on the page that is showing, or on the next one that has room. */
    fun addToHome(a: AppInfo) {
        closeDrawer()
        val id = Folders.freshAppId(store.state, a.key)
        val existing = store.state.items.firstOrNull { it.kind == ItemKind.APP && it.ref == a.key }
        if (existing != null) {
            ui.say("${env.label(a)} is already on the home screen")
            onAdded(existing.id)
            return
        }
        store.update { s ->
            s.copy(
                items = HomeLayout.addItem(s.items, s.config.grid, HomeItem(id, ItemKind.APP, a.key, 0, 0, 0), page()),
                removedFromHome = s.removedFromHome - a.key,
            )
        }
        onAdded(id)
    }

    private fun home(): MenuSpec {
        val locked = store.state.config.locked
        val current = page()
        val removable = Pages.isEmpty(store.state, current) && store.state.pageCount > 1
        // A theme that gathers icons round the wallpaper has two choices of its own.
        val orbit = gathered()
        val every = store.state.config.orbitAll
        return MenuSpec(
            "Home screen",
            lines = listOfNotNull(
                entry("Manga panels", UiIcons.Palette) { ui.panels = true }.takeIf { store.state.config.themeId == "manga" },
                entry("Edit clear area", UiIcons.Check) { ui.masking = true }.takeIf { orbit },
                entry(if (every) "Only home screen apps" else "Show every app", UiIcons.Apps) {
                    store.update { it.copy(config = it.config.copy(orbitAll = !every)) }
                }.takeIf { orbit },
                entry("Widgets", UiIcons.Widgets) { ui.screen = Screen.Widgets(null) },
                entry("Wallpaper", UiIcons.Wallpaper) { actions.wallpaper() },
                entry("Home settings", UiIcons.Settings) { ui.screen = Screen.Settings },
                entry("Select multiple apps", UiIcons.Check) { onSelect(emptySet()) }.takeIf { !locked && !orbit },
                entry("Edit pages", UiIcons.Apps) { ui.screen = Screen.Pages }.takeIf { !locked },
                entry("Remove this empty page", UiIcons.Delete) {
                    store.updateWithUndo { Pages.remove(it, current) ?: it }
                    removed("Page removed")
                }.takeIf { removable && !locked },
                entry("Dynamic Island", UiIcons.Island) { ui.screen = Screen.Island },
                entry(if (locked) "Unlock layout" else "Lock layout", UiIcons.Lock) {
                    store.update { it.copy(config = it.config.copy(locked = !locked)) }
                    ui.say(if (locked) "Icons can be moved again" else "Icons and widgets stay where they are")
                },
            ),
        )
    }
}

fun ItemEnv.widgetName(info: android.appwidget.AppWidgetProviderInfo): String =
    apps.values.firstOrNull { it.pkg == info.provider.packageName }?.let { label(it) } ?: "Widget"
