package app.themelab.launcher.ui

import app.themelab.launcher.logic.PanelTrigger
import app.themelab.launcher.logic.PanelFlip
import app.themelab.launcher.data.PanelStore
import androidx.compose.ui.platform.LocalContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.widget.Toast
import app.themelab.launcher.logic.Orbit
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.layout.navigationBars
import android.os.SystemClock
import androidx.compose.ui.input.pointer.PointerEventPass
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.themelab.launcher.Lab
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.AppState
import app.themelab.launcher.data.HomeStore
import app.themelab.launcher.island.IslandHub
import app.themelab.launcher.logic.AppSearch
import app.themelab.launcher.logic.DragMath
import app.themelab.launcher.logic.DragOrigin
import app.themelab.launcher.logic.DrawerStyle
import app.themelab.launcher.logic.Folders
import app.themelab.launcher.logic.GestureAction
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.HomeOps
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.LeftPage
import app.themelab.launcher.logic.Pages
import app.themelab.launcher.logic.Hover
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.Area
import app.themelab.launcher.logic.Reconcile
import app.themelab.launcher.logic.ShortcutRef
import app.themelab.launcher.logic.WidgetSizing
import app.themelab.launcher.widgets.WidgetEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** How long an icon must stay over an occupied place before the others make room. */
private const val MAKE_ROOM_MS = 160L

/** How far the Remove and Uninstall targets reach down from the status bar. */
private const val DROP_BAR_DP = 42

/** How long the finger must stay at the edge before the page turns. */
private const val TURN_PAGE_MS = 520

@Composable
fun HomeRoot(appState: AppState, store: HomeStore, homeTick: Int, actions: HomeActions) {
    val t = LocalLab.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val widgets = Lab.widgets
    val state = store.state
    val cfg = state.config

    val apps = remember(appState.all) { appState.all.associateBy { it.key } }
    val book by Lab.pause.book.collectAsState()
    val dots by IslandHub.dots.collectAsState()
    val pinned by Lab.shortcuts.pinned.collectAsState()
    val launches by Lab.launches.book.collectAsState()
    val widgetVersion by widgets.version.collectAsState()
    val widgetCounts by produceState(emptyMap<String, Int>(), widgetVersion, appState.all) { value = runCatching { widgets.counts() }.getOrDefault(emptyMap()) }
    val env = remember(apps, state.names, cfg, book, dots, pinned, widgetVersion) {
        ItemEnv(apps, state.names, cfg, book.until.keys, dots, pinned, widgets, widgetVersion)
    }

    val ui = remember { HomeUi() }
    val drawer = remember { DrawerState(scope) }
    val drag = remember { DragController() }
    val panel = remember { LeftPanel(scope) }
    // Read through a state: the swipe handler below is made once, and the setting can change after that.
    val feed by rememberUpdatedState(actions.feed)
    /** The widget from the picker that is being dragged. */
    var carried by remember { mutableStateOf<WidgetEntry?>(null) }

    // What the pages show: the home screen without the thing in the air, or how it would be if it were let go now.
    var preview by remember { mutableStateOf<HomeState?>(null) }
    var ghost by remember { mutableStateOf<Ghost?>(null) }
    val dragItem = drag.item
    val base = remember(state, drag.phase, dragItem, drag.origin, drag.landingId) {
        when {
            dragItem == null || drag.phase == DragPhase.IDLE || drag.phase == DragPhase.PRESSED -> state
            drag.phase == DragPhase.DRAGGING -> HomeOps.lift(state, drag.origin, dragItem)
            else -> state.copy(items = state.items.filter { it.id != drag.landingId }, dock = state.dock?.filter { it.id != drag.landingId })
        }
    }
    val shown = preview?.takeIf { drag.dragging }?.let { p -> p.copy(items = p.items.filter { it.id != drag.landingId }) } ?: base

    // Freefall: after the widgets come the icons round the wallpaper's subject, then ordinary pages of them.
    val shapes = LocalLab.current.orbit
    val orbit = if (shapes == null) null else {
        val window = LocalWindowInfo.current.containerSize
        val top = WindowInsets.statusBars.getTop(density) / density.density
        // Room for the page dots over the navigation bar.
        val bottom = WindowInsets.navigationBars.getBottom(density) / density.density + 34f
        val entries = remember(env, state.items, state.dock, state.hidden, cfg.orbitAll, appState.all) {
            orbitEntries(env, state, appState.all, cfg.orbitAll)
        }
        rememberOrbitScene(
            entries, shapes, cfg.orbitMask, Orbit.widgetPages(state.items), window.width / density.density,
            window.height / density.density, top, bottom,
        )
    }
    var pressedIcon by remember { mutableIntStateOf(-1) }
    LaunchedEffect(pressedIcon) {
        if (pressedIcon >= 0) {
            delay(180)
            pressedIcon = -1
        }
    }
    var lastBareTap by remember { mutableLongStateOf(0L) }
    val pages = orbit?.pages ?: pagesFor(if (drag.dragging) base else state, drag.dragging || ui.selection?.carrying == true)
    val pagerState = rememberPagerState(initialPage = state.mainPage.coerceIn(0, pages - 1), pageCount = { pages })

    fun geometryHover(page: Int, edges: Boolean): Hover {
        val item = drag.item ?: return Hover.Nowhere
        val p = drag.pointer
        return DragMath.hover(drag.geometry, p.x, p.y, drag.grab.x, drag.grab.y, item, HomeOps.lift(store.state, drag.origin, item), page, edges)
    }

    val hover by remember { derivedStateOf { if (drag.dragging) geometryHover(pagerState.currentPage, edges = true) else Hover.Nowhere } }

    fun folderTitle(item: HomeItem, targetId: String): String {
        val other = store.state.find(targetId)?.ref
        return Folders.suggestTitle(apps[item.ref]?.category ?: -1, apps[other]?.category ?: -2)
    }

    // Show where the thing would land. Others only move aside after a moment, so passing over them does not stir the page.
    LaunchedEffect(hover, pagerState.isScrollInProgress, drag.phase) {
        val item = drag.item
        val h = hover
        if (!drag.dragging || item == null || pagerState.isScrollInProgress) {
            preview = null
            ghost = null
            return@LaunchedEffect
        }
        when (h) {
            is Hover.Cell -> {
                val next = HomeOps.drop(store.state, drag.origin, item, h, "", "")
                ghost = Ghost(h.page, h.col, h.row, item.spanX, item.spanY, next != null)
                if (next != null && HomeOps.pushesOthers(store.state, next, drag.landingId.orEmpty())) delay(MAKE_ROOM_MS)
                preview = next
            }
            is Hover.InFolder -> {
                ghost = null
                preview = HomeOps.drop(store.state, drag.origin, item, h, "", "")
            }
            else -> {
                ghost = null
                preview = null
            }
        }
        if (h is Hover.Folder || h is Hover.Remove || h is Hover.Uninstall) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }

    // Carrying an icon out of an open folder closes the folder, and the drag goes on over the pages.
    LaunchedEffect(hover, drag.folder) {
        val f = drag.folder
        if (drag.dragging && f != null && !f.panel.has(drag.pointer.x, drag.pointer.y)) {
            ui.folderId = null
            drag.folder = null
        }
    }

    // Holding at an edge turns the page, again and again while the finger stays there.
    val edge = (hover as? Hover.Edge)?.direction ?: 0
    val turning = remember { Animatable(0f) }
    LaunchedEffect(edge) {
        turning.snapTo(0f)
        while (edge != 0) {
            val target = pagerState.currentPage + edge
            if (target !in 0 until pagerState.pageCount) break
            turning.snapTo(0f)
            turning.animateTo(1f, tween(TURN_PAGE_MS, easing = LinearEasing))
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            pagerState.animateScrollToPage(target)
        }
    }

    fun reveal(id: String) {
        val page = store.state.items.firstOrNull { it.id == id }?.page ?: return
        scope.launch { pagerState.animateScrollToPage(page) }
    }

    fun startSelection(ids: Set<String>) {
        ui.resizeId = null
        ui.folderId = null
        drawer.close()
        panel.close()
        ui.selection = SelectState(store.state, ids)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    /** Done keeps what was moved and offers Undo; Cancel puts everything back. */
    fun finishSelection(cancel: Boolean) {
        val s = ui.selection ?: return
        ui.selection = null
        if (!s.changed(store.state)) return
        if (cancel) store.update { s.restore(it) }
        else ui.say(Hint("Home screen changed", "Undo", onAction = { store.update { s.restore(it) } }))
    }

    val menus = HomeMenus(
        store, ui, env, actions, Lab.pause, widgetCounts,
        page = { pagerState.currentPage }, onAdded = { reveal(it) },
        onLiftShortcut = { s ->
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            drag.press(HomeItem("s:${actions.refOf(s)}", ItemKind.SHORTCUT, actions.refOf(s), 0, 0, 0), DragOrigin.Outside)
        },
        closeDrawer = { drawer.close() },
        onSelect = { startSelection(it) },
    )

    fun centreOf(cellCol: Int, cellRow: Int, sx: Int, sy: Int) =
        Offset(drag.grid.left + (cellCol + sx / 2f) * drag.cell.width, drag.grid.top + (cellRow + sy / 2f) * drag.cell.height)

    /** Where on the screen an item is, as the middle of its place. */
    fun placeOf(s: HomeState, id: String): Offset? {
        s.items.firstOrNull { it.id == id }?.let { return centreOf(it.col, it.row, it.spanX, it.spanY) }
        val dock = s.dock.orEmpty()
        val i = dock.indexOfFirst { it.id == id }
        if (i < 0) return null
        return Offset(drag.dock.left + drag.dock.width * (i + 0.5f) / dock.size, (drag.dock.top + drag.dock.bottom) / 2f)
    }

    fun cornerFor(item: HomeItem, middle: Offset) = middle - Offset(drag.cell.width * item.spanX / 2f, drag.cell.height * item.spanY / 2f)

    /** The thing glides back to where it was, or disappears when it came from outside. */
    fun giveUp() {
        val item = drag.item ?: return drag.reset()
        val home = placeOf(store.state, if (drag.origin is DragOrigin.Folder) (drag.origin as DragOrigin.Folder).folderId else item.id)
        val here = (drag.origin as? DragOrigin.Grid)?.let { item.page == pagerState.currentPage } ?: true
        drag.landingId = item.id
        scope.launch {
            if (home != null && here) drag.settle(cornerFor(item, home), vanish = drag.origin is DragOrigin.Folder)
            else drag.settle(drag.pointer - drag.grab, vanish = true)
        }
    }

    fun land() {
        val item = drag.item ?: return drag.reset()
        val origin = drag.origin
        // Let go while the page is still turning: it lands on the page that is coming.
        val page = if (pagerState.isScrollInProgress) pagerState.targetPage else pagerState.currentPage
        val target = geometryHover(page, edges = false)
        // Only a widget lifted in the picker is a carried one; a lift that was let go again leaves nothing behind.
        val entry = carried?.takeIf { origin == DragOrigin.Outside && item.id == "w:new" }
        carried = null

        if (target == Hover.Uninstall) {
            apps[item.ref]?.let { if (it.system) ui.say("${env.label(it)} is part of the phone and cannot be uninstalled") else actions.uninstall(it) }
            return giveUp()
        }
        if (entry?.info != null) {
            // Another app's widget still has to be allowed and set up; it takes its place after that.
            val next = HomeOps.drop(store.state, origin, item, target, "", "")
            if (target is Hover.Cell && next != null) actions.addWidget(entry, item.spanX, item.spanY, app.themelab.launcher.logic.Slot(target.page, target.col, target.row))
            else if (target !is Hover.Remove) ui.say("There is no room for this widget here")
            return giveUp()
        }
        val folderId = "f:${System.currentTimeMillis()}"
        val title = (target as? Hover.Folder)?.let { folderTitle(item, it.targetId) }.orEmpty()
        val next = HomeOps.drop(store.state, origin, item, target, folderId, title)
        if (next == null) {
            haptics.performHapticFeedback(HapticFeedbackType.Reject)
            if (target is Hover.Cell) ui.say("There is no room here")
            if (target == Hover.Nowhere && drag.folder == null) ui.say("The dock is full")
            return giveUp()
        }
        val landing = HomeOps.landingId(store.state, origin, item)
        val done = Pages.tidy(next.copy(pages = next.pageCount))
        if (target == Hover.Remove && origin != DragOrigin.Outside) {
            store.updateWithUndo { done }
            ui.say(Hint("Removed from home", "Undo", onAction = { store.undo() }, onGone = { WidgetIds.release(widgets, store.state) }))
        } else {
            store.update { done }
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        drag.landingId = landing
        val vanish = target is Hover.Folder || target == Hover.Remove
        val goal = when (target) {
            is Hover.Folder -> placeOf(done, target.targetId) ?: placeOf(done, folderId)
            is Hover.InFolder -> drag.folder?.let { f ->
                val w = f.icons.width / f.cols
                Offset(f.icons.left + (target.index % f.cols + 0.5f) * w, f.icons.top + (target.index / f.cols + 0.5f) * f.cellHeight)
            }
            Hover.Remove -> null
            else -> placeOf(done, landing)
        }
        val newPage = done.items.firstOrNull { it.id == landing || it.id == folderId || it.id == (target as? Hover.Folder)?.targetId }?.page
        scope.launch {
            // With automatic removal the page may have another number now; that must not be seen as a jump.
            if (target is Hover.Cell && newPage != null && newPage != pagerState.currentPage) pagerState.scrollToPage(newPage)
            drag.settle(if (goal != null) cornerFor(item, goal) else drag.pointer - drag.grab, vanish)
        }
    }

    drag.locked = cfg.locked
    val statusBar = WindowInsets.statusBars.getTop(density)
    with(density) {
        drag.edge = 26.dp.toPx()
        drag.slop = 10.dp.toPx()
        drag.barBottom = statusBar + DROP_BAR_DP.dp.toPx()
    }
    drag.onStart = {
        val item = drag.item
        if (item != null) drag.landingId = HomeOps.landingId(store.state, drag.origin, item)
        ui.menu = null
        ui.screen = null
        ui.resizeId = null
        drawer.close()
        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }
    drag.onDrop = { land() }
    drag.onCancel = { carried = null; giveUp() }

    fun open(app: AppInfo, from: Rect?) {
        if (env.isPaused(app)) {
            ui.asleep = app
            return
        }
        actions.launch(app, from)
        if (drawer.isOpen) scope.launch { delay(250); drawer.close() }
        ui.folderId = null
    }

    fun lift(item: HomeItem, origin: DragOrigin, at: Rect) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val picture = widgets.live(item.widgetId)?.let { v -> runCatching { v.drawToBitmap().asImageBitmap() }.getOrNull() }
        drag.press(item, origin, at.takeIf { origin == DragOrigin.Grid }, picture)
        ui.menu = MenuTarget.Item(item, at)
    }

    val tapNow by rememberUpdatedState { item: HomeItem, at: Rect ->
        when (item.kind) {
            ItemKind.APP -> apps[item.ref]?.let { open(it, at) }
            ItemKind.FOLDER -> ui.folderId = item.id
            ItemKind.SHORTCUT -> actions.startPinned(item.ref, at)
            else -> Unit
        }
    }
    val pressNow by rememberUpdatedState { item: HomeItem, at: Rect ->
        lift(item, if (store.state.items.any { it.id == item.id }) DragOrigin.Grid else DragOrigin.Dock, at)
    }
    val openNow by rememberUpdatedState { app: AppInfo, at: Rect -> open(app, at) }
    // One set of callbacks for good: with it only the icons that change are drawn again while something is dragged.
    val calls = remember {
        ItemCallbacks({ i, at -> tapNow(i, at) }, { i, at -> pressNow(i, at) }, { a, at -> openNow(a, at) }, { actions.setUpWidget(it) })
    }

    // Keep the layout in step with the installed apps, fill the dock once, and give new apps an icon if that is wanted.
    var known by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(appState, cfg.drawer, cfg.taskbar, cfg.showAllAppsOnHome, LocalLab.current.orbit != null) {
        if (!appState.loaded) return@LaunchedEffect
        val installed = appState.all.map { it.key }
        val missing = (state.placedApps() + state.removedFromHome) - installed.toSet()
        val (alive, dock) = withContext(Dispatchers.IO) {
            missing.filter { Lab.apps.isInstalled(it) }.toSet() to if (state.dock == null) Lab.apps.defaultDock(appState.all) else emptyList()
        }
        val fresh = known?.let { installed.toSet() - it }.orEmpty()
        known = installed.toSet()
        val isOrbit = Lab.theme().orbit != null
        store.update { s ->
            // Whatever turned up only now was not checked, so it is kept until the next round.
            var next = Reconcile.apps(s, installed) { it in alive || it !in missing }
            if (next.dock == null && dock.isNotEmpty()) next = next.copy(dock = dock.map { HomeItem(HomeLayout.appId(it), ItemKind.APP, it, 0, 0, 0) })
            // Icons in a hidden taskbar cannot be reached, so they do not count as placed.
            val inDock = if (next.config.taskbar) next.dock.orEmpty().flatMap { listOf(it.ref) + it.children }.toSet() else emptySet()
            val grid = next.config.grid
            val items = when {
                isOrbit -> next.items
                next.config.drawer == DrawerStyle.NONE || next.config.showAllAppsOnHome ->
                    HomeLayout.syncApps(next.items, grid, installed, inDock + next.hidden + next.removedFromHome)
                next.config.addNewApps -> fresh.filter { it !in next.placedApps() }.fold(next.items) { all, key ->
                    HomeLayout.add(all, grid, ItemKind.APP, key, HomeLayout.appId(key))
                }
                else -> next.items
            }
            Pages.tidy(next.copy(items = items))
        }
    }

    // Pinned shortcuts: tell Android which ones are in use, and read their names and pictures.
    val pins = remember(state.items, state.dock) { (state.items + state.dock.orEmpty()).filter { it.kind == ItemKind.SHORTCUT }.map { it.ref }.toSet() }
    val shortcutTick by Lab.apps.shortcutChanges.collectAsState()
    var lastPins by remember { mutableStateOf(pins) }
    LaunchedEffect(pins, shortcutTick) {
        val gone = (lastPins - pins).mapNotNull { ShortcutRef.decode(it)?.pkg }.toSet()
        lastPins = pins
        Lab.shortcuts.syncPins(store.state, gone)
    }

    LaunchedEffect(actions) { actions.messages.collect { ui.say(it) } }
    LaunchedEffect(actions) { actions.added.collect { id -> store.state.items.firstOrNull { it.id == id }?.let { pagerState.animateScrollToPage(it.page) } } }

    // Back from an app the home screen is clean at once, with no drawer still sliding away. Settings stay open: they send people to system screens.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        drawer.closeNow()
        ui.menu = null
        ui.folderId = null
        ui.resizeId = null
        panel.close()
    }

    // Home pressed: close everything, and go to the first page when nothing was open.
    LaunchedEffect(homeTick) {
        if (homeTick == 0) return@LaunchedEffect
        val wasOpen = drawer.isOpen || panel.visible || ui.selection != null || ui.back()
        finishSelection(cancel = false)
        ui.closeAll()
        drawer.close()
        panel.close()
        feed?.close()
        if (!wasOpen) pagerState.animateScrollToPage(store.state.mainPage.coerceIn(0, store.state.pageCount - 1))
    }
    // A launcher has nothing to go back to, so back only closes what is open.
    BackHandler(enabled = true) {
        when {
            ui.selection != null && ui.screen == null -> finishSelection(cancel = false)
            panel.visible && ui.screen == null -> panel.close()
            !ui.back() -> drawer.close()
        }
    }

    val folder = ui.folderId?.let { id -> (preview ?: state).find(id)?.takeIf { it.kind == ItemKind.FOLDER } }
    LaunchedEffect(ui.folderId, state) { if (ui.folderId != null && state.find(ui.folderId.orEmpty())?.kind != ItemKind.FOLDER) ui.folderId = null }

    val covered by animateFloatAsState(if (ui.screen != null) 1f else if (folder != null) 0.6f else 0f, tween(200), label = "covered")
    WallpaperBlur { maxOf(drawer.progress, covered) }

    fun gesture(g: GestureAction) {
        if (g == GestureAction.SEARCH) drawer.open(search = true) else actions.gesture(g)?.let { ui.say(it) }
    }
    val links = HomeLinks(
        ask = { actions.ask(it) }, search = { drawer.open(search = true) }, open = { actions.open(it) },
        name = { ui.naming = it },
        edit = { change -> store.update { it.copy(config = change(it.config)) } },
        command = { mode, text -> ui.command = CommandRequest(mode, text) },
        launch = { name ->
            val best = AppSearch.filter(appState.all.filter { it.key !in state.hidden }, name, { env.label(it) }).firstOrNull()
            best?.let { actions.launch(it, null) }
            best != null
        },
        panels = { ui.panels = true },
        editSandbox = { id -> ui.screen = Screen.SandboxEditor(id) },
        linkWidget = { target -> ui.screen = Screen.WidgetLinks(target) },
    )
    val lab = LocalLab.current
    val panelHost = LocalContext.current
    val homeInView = ui.screen == null && !drawer.isOpen
    val panels = if (lab.manga) rememberPanels(cfg, homeInView) else null
    val addPanels = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            Toast.makeText(panelHost, "Adding panels…", Toast.LENGTH_SHORT).show()
            scope.launch {
                val added = withContext(Dispatchers.IO) { PanelStore.add(panelHost, uris) }
                Toast.makeText(panelHost, if (added == 1) "Added 1 page" else "Added $added pages", Toast.LENGTH_SHORT).show()
            }
        }
    }
    // Launchpad draws its own header and has no dock, whatever the taskbar setting says.
    val taskbar = cfg.taskbar && !lab.pad && orbit == null

    /** The icon drawn under a finger at [at] on the page, with its index and where it is on the screen. */
    fun iconAt(at: Offset): Triple<OrbitEntry, Int, Rect>? {
        val scene = orbit ?: return null
        val d = density.density
        val (i, place) = scene.hit(
            (at.x + drag.grid.left) / d, (at.y + drag.grid.top) / d, pagerState.currentPage + pagerState.currentPageOffsetFraction,
        ) ?: return null
        return Triple(scene.entries[i], i, place.bounds(d))
    }
    val iconTap: (Offset) -> Unit = { at ->
        val hit = iconAt(at)
        if (hit != null) {
            pressedIcon = hit.second
            tapNow(hit.first.item, hit.third)
        } else {
            val now = SystemClock.uptimeMillis()
            if (now - lastBareTap < 300) gesture(cfg.doubleTap)
            lastBareTap = now
        }
    }
    LaunchedEffect(ui.masking) { if (ui.masking && orbit != null) pagerState.animateScrollToPage(orbit.first) }
    val onPage = remember(shown.items, orbit != null) {
        if (orbit == null) shown.items else shown.items.filter { it.kind == ItemKind.WIDGET || it.kind == ItemKind.APPWIDGET }
    }

    val selecting = ui.selection
    val topRoom by animateDpAsState(if (selecting != null) 58.dp else 0.dp, spring(dampingRatio = 0.75f, stiffness = 380f), label = "topRoom")
    val toolRoom by animateDpAsState(if (selecting != null) 68.dp else 0.dp, spring(dampingRatio = 0.75f, stiffness = 380f), label = "toolRoom")
    if (!taskbar) SideEffect { drag.dock = Area.NONE }
    var useGoogle by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalLinks provides links) {
        Box(
            Modifier.fillMaxSize().testTag("home").onSizeChanged { drag.screenWidth = it.width.toFloat() }.dragOwner(drag)
                .then(pageTurns(PanelTrigger.of(cfg.panelTrigger), panels != null && homeInView && !ui.panels) { panels?.turn?.invoke() })
                .pinchIn(enabled = { !drag.busy && !drawer.isOpen && !panel.visible && ui.screen == null && ui.folderId == null && ui.selection == null }) {
                    ui.menu = null
                    ui.screen = Screen.Pages
                },
        ) {
            // The clear area is matched to a still picture, so the wallpaper does not slide with the pages here.
            if (panels != null) MangaWallpaper(panels.files, panels.page, PanelFlip.of(cfg.panelFlip))
            else HomeWallpaper(if (orbit != null) cfg.copy(wallpaperMotion = false) else cfg, pagerState, ui.screen == null && !drawer.isOpen && !panel.visible)
            if (orbit != null) {
                OrbitLayer(
                    orbit, pagerState, cfg.showLabels, pressedIcon,
                    Modifier.graphicsLayer { alpha = 1f - maxOf(drawer.progress, covered) },
                )
            }
            // White page margins keep the system icons readable over a black panel.
            if (lab.framed || lab.manga) WindowFrame()
            if (lab.pad) PadHeader()
            PadBars(lab.pad || lab.manga, hide = lab.pad && ui.screen == null && !drawer.isOpen && !panel.visible)
            val swipe by rememberUpdatedState(cfg)
            Column(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val away = maxOf(drawer.progress.takeIf { swipe.drawer != DrawerStyle.SIDE_TRAY } ?: 0f, covered)
                        val left = maxOf(panel.progress.value, feed?.progress ?: 0f)
                        alpha = (1f - away) * (1f - 0.7f * left)
                        translationX = left * size.width * 0.3f
                        scaleX = 1f - 0.06f * away
                        scaleY = scaleX
                    }
                    .swipeFromFirstPage(
                        enabled = {
                            swipe.leftPage != LeftPage.NONE && pagerState.currentPage == 0 && !pagerState.isScrollInProgress &&
                                !drag.busy && ui.selection == null && !drawer.isOpen && ui.folderId == null &&
                                ui.resizeId == null && ui.screen == null && ui.menu == null && !panel.visible
                        },
                        onStart = {
                            useGoogle = swipe.leftPage == LeftPage.DISCOVER && feed?.available == true
                            if (useGoogle) feed?.startScroll()
                        },
                        onMove = { p -> if (useGoogle) feed?.scroll(p) else panel.drag(p) },
                        onEnd = { p, v -> if (useGoogle) feed?.endScroll() else panel.settle(swipeOpens(p, v)) },
                    )
                    .homeSwipes(
                        blocked = { drag.busy || widgets.ownsVertical || Lab.sandboxTouch || drawer.isOpen || ui.resizeId != null },
                        onUp = { if (swipe.drawer == DrawerStyle.SWIPE_UP) drawer.dragBy(it) },
                        onUpEnd = { if (swipe.drawer == DrawerStyle.SWIPE_UP) drawer.settle(it) },
                        onDown = { gesture(swipe.swipeDown) },
                    )
                    // The header stands where the status bar was, so Launchpad's card starts just under the screen's edge.
                    .then(if (lab.pad) Modifier else Modifier.statusBarsPadding()).navigationBarsPadding(),
            ) {
                Spacer(Modifier.height((if (lab.pad) 12.dp else if (lab.framed || orbit != null) 4.dp else if (lab.manga) 6.dp else 18.dp) + topRoom))
                Workspace(
                    onPage, env, pagerState, drag, ghost, (hover as? Hover.Folder)?.targetId, calls,
                    onEmptyPress = { at ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val p = Offset(at.x + drag.grid.left, at.y + drag.grid.top)
                        val hit = iconAt(at)
                        ui.menu = when {
                            hit == null -> MenuTarget.Home(Rect(p.x, p.y, p.x, p.y))
                            // Gathered from the app list only: it has the drawer's menu.
                            hit.first.loose -> hit.first.app?.let { MenuTarget.InDrawer(it, hit.third) }
                            else -> MenuTarget.Item(hit.first.item, hit.third)
                        }
                    },
                    onEmptyDoubleTap = { gesture(cfg.doubleTap) },
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = if (lab.pad) 14.dp - lab.gap else if (orbit != null) 16.dp - lab.gap else if (lab.framed) 6.dp - lab.gap else if (lab.manga) 10.dp - lab.gap else 10.dp),
                    selected = selecting?.ids.orEmpty(),
                    carrying = selecting?.carrying == true,
                    onEmptyTap = if (orbit != null) iconTap else null,
                )
                Spacer(Modifier.height(toolRoom))
                PageDots(
                    pages, pagerState.currentPage, adding = drag.dragging || selecting?.carrying == true,
                    onLongPress = { if (!drag.busy && ui.selection == null) ui.screen = Screen.Pages },
                )
                if (taskbar) {
                    DockBar(
                        shown.dock.orEmpty(), env, drag, (hover as? Hover.Dock)?.index, (hover as? Hover.Folder)?.targetId, calls,
                        selected = selecting?.ids.orEmpty(), carrying = selecting?.carrying == true,
                    )
                } else {
                    Spacer(Modifier.height(10.dp))
                }
                if (lab.framed) CommandBar(Modifier.padding(horizontal = 6.dp - lab.gap).height(48.dp + lab.gap * 2))
            }

            if (cfg.drawer == DrawerStyle.SIDE_TRAY && !drag.busy && selecting == null) EdgeHandle(drawer, Modifier.align(Alignment.CenterEnd))

            if (selecting != null) {
                SelectLayer(
                    selecting, store, env, drag, pagerState,
                    bottomRoom = 20.dp + (if (taskbar) env.iconSize + (if (lab.framed) 10.dp else 46.dp) else 10.dp) +
                        if (lab.framed) 54.dp else 0.dp,
                    say = { ui.say(it) },
                    onDone = { finishSelection(cancel = false) },
                    onCancel = { finishSelection(cancel = true) },
                )
            }

            if (panel.visible) {
                GlancePanel(
                    panel, env, appState.all.filter { it.key !in state.hidden }, actions,
                    explainDiscover = cfg.leftPage == LeftPage.DISCOVER,
                    onSearch = { drawer.open(search = true) },
                    onOpenApp = { open(it, null) },
                    onAsk = { actions.ask(it) },
                )
            }

            if (cfg.drawer != DrawerStyle.NONE || drawer.visible) {
                val listed = remember(appState.all, state.hidden, state.names) { AppSearch.sorted(appState.all.filter { it.key !in state.hidden }) { env.label(it) } }
                val suggested = remember(launches, listed, cfg.suggestions, cfg.drawerCols) {
                    val byKey = listed.associateBy { it.key }
                    if (!cfg.suggestions) emptyList() else launches.top(cfg.drawerCols, System.currentTimeMillis()) { it in byKey }.mapNotNull { byKey[it] }
                }
                // Built once the home screen has settled and kept, so the first swipe does not have to wait for it.
                var warm by remember { mutableStateOf(false) }
                LaunchedEffect(listed.isNotEmpty()) { delay(1_200); warm = listed.isNotEmpty() }
                if (drawer.visible || warm) {
                    AppDrawer(
                        listed, suggested, env, drawer, side = cfg.drawer == DrawerStyle.SIDE_TRAY,
                        onTap = { app, at -> open(app, at) },
                        onPress = { app, at ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            drag.press(HomeItem(HomeLayout.appId(app.key), ItemKind.APP, app.key, 0, 0, 0), DragOrigin.Outside)
                            ui.menu = MenuTarget.InDrawer(app, at)
                        },
                    )
                }
            }

            if (folder != null) {
                FolderView(
                    folder, env, drag,
                    onApp = { app, at -> open(app, at) },
                    onPress = { app, at ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        drag.press(HomeItem(HomeLayout.appId(app.key), ItemKind.APP, app.key, 0, 0, 0), DragOrigin.Folder(folder.id))
                        ui.menu = MenuTarget.InFolder(folder.id, app, at)
                    },
                    onRename = { ui.naming = Naming("Folder name", folder.ref, "Folder") { name -> store.update { Folders.rename(it, folder.id, name) } } },
                    onClose = { ui.folderId = null },
                )
            }

            ui.resizeId?.let { id -> state.items.firstOrNull { it.id == id && it.page == pagerState.currentPage } }?.let { item ->
                val grid = cfg.grid
                val spec = widgets.info(item.widgetId)?.let { widgets.specOf(it) }
                val free = item.kind != ItemKind.APPWIDGET
                ResizeFrame(
                    item, drag,
                    columns = if (free) 1..grid.cols else spec?.let { WidgetSizing.columns(it, item.spanX, drag.cell.width, grid) } ?: item.spanX..item.spanX,
                    rows = if (free) 1..grid.rows else spec?.let { WidgetSizing.rows(it, item.spanY, drag.cell.height, grid) } ?: item.spanY..item.spanY,
                    onResize = { c, r, sx, sy ->
                        val next = HomeLayout.resize(store.state.items, grid, item.id, c, r, sx, sy)
                        if (next != null) store.update { it.copy(items = next) }
                        next != null
                    },
                    onDone = { ui.resizeId = null },
                )
            }

            if (drag.dragging && drag.folder == null) {
                DropBar(hover, removable = drag.origin != DragOrigin.Outside, uninstallable = dragItem?.kind == ItemKind.APP)
                if (edge != 0 && pagerState.currentPage + edge in 0 until pages) TurnHint(edge) { turning.value }
            }

            Screens(ui, store, env, widgetVersion, drag, actions, appState, onOpenPage = { page ->
                ui.screen = null
                scope.launch { pagerState.animateScrollToPage(page) }
            }, onLift = { e, w, h ->
                carried = e
                drag.press(widgetItem(store.state, e, w, h), DragOrigin.Outside)
            }, onAdd = { e, w, h ->
                ui.screen = null
                if (e.nativeRef == null) {
                    actions.addWidget(e, w, h, null)
                } else {
                    val item = widgetItem(store.state, e, w, h)
                    store.update { s -> s.copy(items = HomeLayout.addItem(s.items, s.config.grid, item, pagerState.currentPage)) }
                    reveal(item.id)
                }
            })

            ui.menu?.let { m ->
                // Built once per opening: a new one would read the app's shortcuts again.
                val spec = remember(m, env.paused, widgetCounts) { menus.of(m) }
                AnchoredMenu(m.anchor, spec, onDismiss = { if (!drag.busy) ui.menu = null })
                // The item itself stays bright while its menu is open.
                if (m is MenuTarget.Item && m.item.kind != ItemKind.APPWIDGET) {
                    val w = with(density) { m.anchor.width.toDp() }
                    val h = with(density) { m.anchor.height.toDp() }
                    Box(Modifier.offset { IntOffset(m.anchor.left.roundToInt(), m.anchor.top.roundToInt()) }.size(w, h), contentAlignment = Alignment.Center) {
                        ItemContent(m.item, env, w, h, showLabel = cfg.showLabels && state.items.any { it.id == m.item.id })
                    }
                }
            }
            if (ui.panels && panels != null) {
                PanelSettings(
                    panels.files.size, cfg, { change -> store.update { it.copy(config = change(it.config)) } },
                    onAdd = { addPanels.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "image/*")) },
                    onClear = { PanelStore.clear(panelHost) }, onDone = { ui.panels = false },
                )
            }
            if (ui.masking && shapes != null) {
                ClearAreaEditor(shapes, cfg.orbitMask) { painted ->
                    if (painted != null) store.update { it.copy(config = it.config.copy(orbitMask = painted)) }
                    ui.masking = false
                }
            }
            ui.command?.let { request ->
                val listed = remember(appState.all, state.hidden, state.names) { AppSearch.sorted(appState.all.filter { it.key !in state.hidden }) { env.label(it) } }
                CommandSheet(request, listed, { env.label(it) }, onApp = { actions.launch(it, null) }, onDone = { ui.command = null })
            }
            ui.naming?.let { n ->
                NameDialog(n.title, n.start, n.hint, onSave = { n.onSave(it); ui.naming = null }, onDismiss = { ui.naming = null })
            }
            ui.asleep?.let { app -> AsleepDialog(app, env, onDismiss = { ui.asleep = null }, onOpen = { actions.launch(app, null) }) }

            if (dragItem != null && (drag.phase == DragPhase.DRAGGING || drag.phase == DragPhase.SETTLING)) DragPicture(dragItem, drag, env)
            HintBar(ui)
            TextureOverlay()
        }
    }
}

/** What hangs under the finger. */
@Composable
private fun DragPicture(item: HomeItem, drag: DragController, env: ItemEnv) {
    val density = LocalDensity.current
    val t = LocalLab.current
    val w = with(density) { (drag.cell.width * item.spanX).toDp() }
    val h = with(density) { (drag.cell.height * item.spanY).toDp() }
    val raise by animateFloatAsState(if (drag.phase == DragPhase.DRAGGING) 1.08f else 1f, label = "raise")
    Box(
        Modifier.offset { drag.corner.let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }.size(w, h).testTag("dragged")
            .graphicsLayer {
                val s = raise * (0.4f + 0.6f * drag.presence.value)
                scaleX = s
                scaleY = s
                alpha = 0.95f * drag.presence.value
            },
        contentAlignment = Alignment.Center,
    ) {
        val picture = drag.picture
        when {
            picture != null -> Image(picture, null, Modifier.fillMaxSize().padding(6.dp).clip(t.widgetShape))
            item.kind == ItemKind.APPWIDGET -> Box(
                Modifier.fillMaxSize().padding(6.dp).clip(t.widgetShape).background(t.folder), contentAlignment = Alignment.Center,
            ) { Icon(UiIcons.Widgets, null, Modifier.size(32.dp), tint = t.homeText) }
            else -> ItemContent(item, env, w, h, showLabel = false)
        }
    }
}

/** The targets on top of the screen while something is dragged. */
@Composable
private fun BoxScope.DropBar(hover: Hover, removable: Boolean, uninstallable: Boolean) {
    val t = LocalLab.current
    Row(
        Modifier.align(Alignment.TopCenter).statusBarsPadding().displayCutoutPadding().padding(top = 2.dp, start = 16.dp, end = 16.dp).fillMaxWidth().height((DROP_BAR_DP - 2).dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val remove = if (removable) "Remove" else "Cancel"
        listOfNotNull(Triple(remove, UiIcons.Close, Hover.Remove), if (uninstallable) Triple("Uninstall", UiIcons.Delete, Hover.Uninstall) else null)
            .forEach { (label, icon, target) ->
                val on = hover == target
                Row(
                    Modifier.weight(1f).clip(t.chipShape).background(if (on) t.danger else t.card.copy(alpha = 0.92f)).fillMaxHeight(),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    val color = if (on) t.sheet else t.text
                    Icon(icon, null, Modifier.size(18.dp), tint = color)
                    LabText(label, Modifier.padding(start = 8.dp), size = 14, color = color, lines = 1)
                }
            }
    }
}

/** Fills up while the finger waits at the edge, so the page never turns by surprise. */
@Composable
private fun BoxScope.TurnHint(direction: Int, progress: () -> Float) {
    val t = LocalLab.current
    Box(
        Modifier.align(if (direction < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 5.dp).width(5.dp).fillMaxHeight(0.42f)
            .clip(CircleShape).background(t.homeText.copy(alpha = 0.25f)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                scaleY = progress()
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
            }.background(t.accent),
        )
    }
}

@Composable
private fun BoxScope.HintBar(ui: HomeUi) {
    val t = LocalLab.current
    val hint = ui.hint
    var last by remember { mutableStateOf(hint) }
    if (hint != null) last = hint
    LaunchedEffect(hint) {
        if (hint == null) return@LaunchedEffect
        delay(if (hint.action != null) 4500 else 2800)
        ui.say(null as Hint?)
    }
    AnimatedVisibility(
        hint != null, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 118.dp),
        enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        val h = last ?: return@AnimatedVisibility
        Row(
            Modifier.clip(t.cardShape).background(t.cardHigh).padding(start = 18.dp, end = if (h.action != null) 6.dp else 18.dp, top = 6.dp, bottom = 6.dp).height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LabText(h.text, Modifier.weight(1f, fill = false), size = 14, lines = 2)
            if (h.action != null) {
                Spacer(Modifier.width(8.dp))
                LabButton(h.action, filled = true) {
                    h.onAction()
                    ui.say(null as Hint?)
                }
            }
        }
    }
}

/** Shown in place of an app that is paused. */
@Composable
private fun AsleepDialog(app: AppInfo, env: ItemEnv, onDismiss: () -> Unit, onOpen: () -> Unit) {
    val name = env.label(app)
    val ours = app.pkg in env.paused
    LabDialog(
        "$name is paused",
        if (ours) "You paused it for today. It is back at midnight." else "Android has paused it, for example through Digital Wellbeing. Tap Open to see why.",
        onDismiss,
    ) {
        LabButton("OK", onClick = onDismiss)
        LabButton(if (ours) "Resume now" else "Open", filled = true) {
            onDismiss()
            if (ours) Lab.pause.resume(listOf(app.pkg))
            onOpen()
        }
    }
}

/** Two fingers drawn together show all pages. */
private fun Modifier.pinchIn(enabled: () -> Boolean, onPinch: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var start = 0f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val fingers = event.changes.filter { it.pressed }
            if (fingers.size == 2) {
                val gap = (fingers[0].position - fingers[1].position).getDistance()
                if (start == 0f) {
                    start = gap
                } else if (gap < start * 0.7f && enabled()) {
                    onPinch()
                    // The rest of this gesture belongs to nobody.
                    var rest = event
                    while (rest.changes.any { it.pressed }) {
                        rest.changes.forEach { it.consume() }
                        rest = awaitPointerEvent(PointerEventPass.Initial)
                    }
                    return@awaitEachGesture
                }
            }
        } while (event.changes.any { it.pressed })
    }
}

/** Vertical swipes on the pages and the dock. Up drags the drawer along, down does what is set for it. */
private fun Modifier.homeSwipes(blocked: () -> Boolean, onUp: (Float) -> Unit, onUpEnd: (Float) -> Unit, onDown: () -> Unit): Modifier = pointerInput(Unit) {
    val far = 44.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        // A list inside a widget keeps its own scrolling.
        if (blocked()) return@awaitEachGesture
        var up = false
        var total = 0f
        val first = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
            up = over < 0f
            total = over
            change.consume()
        } ?: return@awaitEachGesture
        if (blocked()) return@awaitEachGesture
        val speed = VelocityTracker()
        var fired = false
        if (up) onUp(total)
        val finished = verticalDrag(first.id) { change ->
            speed.addPosition(change.uptimeMillis, change.position)
            val step = change.positionChange().y
            total += step
            change.consume()
            if (up) {
                onUp(step)
            } else if (!fired && total > far) {
                fired = true
                onDown()
            }
        }
        if (up) onUpEnd(if (finished) speed.calculateVelocity().y else 0f)
    }
}

/** Blurs the wallpaper behind the drawer and the settings on phones that can do it. The dark sheet works without. */
@Composable
private fun WallpaperBlur(amount: () -> Float) {
    val activity = LocalActivity.current ?: return
    val window = activity.window ?: return
    val density = LocalDensity.current.density
    val now by rememberUpdatedState(amount)
    LaunchedEffect(window) {
        val manager = window.context.getSystemService(WindowManager::class.java)
        if (manager?.isCrossWindowBlurEnabled != true) return@LaunchedEffect
        var seeThrough = false
        snapshotFlow { (now() * 10f).roundToInt() }.collect {
            runCatching {
                // Blur needs a see-through window, only for as long as it shows: otherwise the app behind keeps drawing.
                if ((it > 0) != seeThrough) {
                    seeThrough = it > 0
                    activity.setTranslucent(seeThrough)
                }
                window.setBackgroundBlurRadius((it * 6 * density).toInt())
            }
        }
    }
}

/** The full-screen pages: settings, permissions, island, widgets. */
@Composable
private fun Screens(
    ui: HomeUi,
    store: HomeStore,
    env: ItemEnv,
    widgetVersion: Int,
    drag: DragController,
    actions: HomeActions,
    appState: AppState,
    onOpenPage: (Int) -> Unit,
    onLift: (WidgetEntry, Int, Int) -> Unit,
    onAdd: (WidgetEntry, Int, Int) -> Unit,
) {
    var last by remember { mutableStateOf(ui.screen) }
    if (ui.screen != null) last = ui.screen
    val close = { ui.screen = null }
    AnimatedVisibility(ui.screen != null, enter = fadeIn(tween(160)) + slideInVertically { it / 12 }, exit = fadeOut(tween(140))) {
        when (val s = last) {
            Screen.Settings -> HomeSettings(store, appState, env, actions, onScreen = { ui.screen = it }, onClose = close)
            Screen.Island -> IslandSettingsScreen(onClose = close, onPermissions = { ui.screen = Screen.Permissions })
            Screen.Permissions -> PermissionScreen(actions, onClose = close)
            Screen.Pages -> PageEditor(store, env, onOpenPage, onClose = close)
            is Screen.WidgetLinks -> WidgetLinksScreen(store, appState, env, actions, initialTarget = s.target, onClose = close)
            is Screen.SandboxEditor -> SandboxEditorScreen(s.itemId, onClose = close)
            is Screen.Widgets -> WidgetPicker(
                s.pkg, Lab.widgets, widgetVersion, env.config.grid, drag.cell, onAdd, onLift, onClose = close,
            )
            null -> Unit
        }
    }
}
