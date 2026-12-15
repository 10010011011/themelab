package app.themelab.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.data.AppState
import app.themelab.launcher.data.HomeStore
import app.themelab.launcher.logic.DrawerStyle
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.ItemKind
import kotlin.math.roundToInt

private sealed interface Overlay {
    data object None : Overlay
    data object Drawer : Overlay
    data object Settings : Overlay
    data object Island : Overlay
    data object HomeMenu : Overlay
    data class ItemMenu(val item: HomeItem) : Overlay
    data class AppMenu(val app: AppInfo) : Overlay
}

@Composable
fun HomeRoot(
    appState: AppState,
    store: HomeStore,
    homeTick: Int,
    onLaunch: (AppInfo) -> Unit,
    onAppInfo: (AppInfo) -> Unit,
    onWallpaper: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOwnAppInfo: () -> Unit,
) {
    val home = store.state
    val cfg = home.config
    val appsByKey = remember(appState.all) { appState.all.associateBy { it.key } }
    val installed = remember(appState.all) { appState.all.map { it.key } }

    var overlay by remember { mutableStateOf<Overlay>(Overlay.None) }
    var scrollTo by remember { mutableStateOf<Int?>(null) }
    val drag = remember { DragController() }

    val pageCount = HomeLayout.pageCount(home.items) + if (drag.active) 1 else 0
    val pagerState = rememberPagerState(pageCount = { pageCount })

    // The home content fades out behind full-screen overlays so it does not ghost through them.
    val coversHome = (overlay == Overlay.Drawer && cfg.drawer == DrawerStyle.SWIPE_UP) ||
        overlay == Overlay.Settings || overlay == Overlay.Island
    val homeAlpha by animateFloatAsState(targetValue = if (coversHome) 0f else 1f, label = "homeAlpha")

    // Keep the layout in sync with the installed apps; in "no drawer" mode every app gets an icon.
    LaunchedEffect(installed, cfg.drawer) {
        if (installed.isEmpty()) return@LaunchedEffect
        store.update { s ->
            val cleaned = s.items.filter { it.kind != ItemKind.APP || it.ref in installed }
            val synced = if (s.config.drawer == DrawerStyle.NONE) {
                HomeLayout.syncApps(cleaned, s.config.grid, installed)
            } else {
                cleaned
            }
            s.copy(items = HomeLayout.compactPages(synced))
        }
    }
    // Home pressed: close everything and return to the first page.
    LaunchedEffect(homeTick) {
        overlay = Overlay.None
        if (homeTick > 0) pagerState.animateScrollToPage(0)
    }
    LaunchedEffect(scrollTo) {
        val target = scrollTo ?: return@LaunchedEffect
        pagerState.animateScrollToPage(target.coerceIn(0, pagerState.pageCount - 1))
        scrollTo = null
    }
    // A launcher has nothing to go back to, so back only closes overlays.
    BackHandler(enabled = true) { overlay = Overlay.None }

    fun showItem(id: String) {
        store.state.items.firstOrNull { it.id == id }?.let { scrollTo = it.page }
    }

    fun addToHome(app: AppInfo) {
        val id = HomeLayout.appId(app.key)
        store.update { s -> s.copy(items = HomeLayout.add(s.items, s.config.grid, ItemKind.APP, app.key, id)) }
        overlay = Overlay.None
        showItem(id)
    }

    fun addClock() {
        store.update { s ->
            s.copy(items = HomeLayout.add(s.items, s.config.grid, ItemKind.WIDGET, "clock", "w:clock", 4, 2))
        }
        overlay = Overlay.None
        showItem("w:clock")
    }

    fun removeItem(item: HomeItem) {
        store.update { s -> s.copy(items = HomeLayout.compactPages(HomeLayout.remove(s.items, item.id))) }
        overlay = Overlay.None
    }

    fun openDrawer() {
        if (cfg.drawer != DrawerStyle.NONE && overlay == Overlay.None) overlay = Overlay.Drawer
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .alpha(homeAlpha)
                .pointerInput(cfg.drawer) {
                    if (cfg.drawer != DrawerStyle.SWIPE_UP) return@pointerInput
                    val threshold = 56.dp.toPx()
                    var total = 0f
                    detectVerticalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = { if (total < -threshold) openDrawer() },
                        onDragCancel = { total = 0f },
                        onVerticalDrag = { change, amount ->
                            total += amount
                            change.consume()
                        },
                    )
                }
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Spacer(Modifier.height(56.dp))
            Workspace(
                state = home,
                apps = appsByKey,
                pagerState = pagerState,
                drag = drag,
                onLaunch = onLaunch,
                onItemMenu = { overlay = Overlay.ItemMenu(it) },
                onEmptyLongPress = { overlay = Overlay.HomeMenu },
                onDrop = { item, page, col, row ->
                    store.update { s ->
                        s.copy(
                            items = HomeLayout.compactPages(
                                HomeLayout.move(s.items, s.config.grid, item.id, page, col, row),
                            ),
                        )
                    }
                },
                onRemove = { item -> removeItem(item) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            )
            PageDots(HomeLayout.pageCount(home.items), pagerState.currentPage)
            Dock(appState.dock, onLaunch)
        }

        if (cfg.drawer == DrawerStyle.SIDE_TRAY && overlay == Overlay.None && !drag.active) {
            EdgeHandle(onOpen = { overlay = Overlay.Drawer })
        }

        val dragged = drag.itemId?.let { id -> home.items.firstOrNull { it.id == id } }
        if (dragged != null) {
            val topLeft = drag.pointer - drag.grab
            Box(
                Modifier
                    .offset { IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()) }
                    .size(drag.cellW * dragged.spanX, drag.cellH * dragged.spanY)
                    .alpha(0.92f),
            ) {
                ItemContent(dragged, appsByKey[dragged.ref], cfg.showLabels)
            }
            RemoveHint(highlight = drag.pointer.y < drag.removeLine)
        }

        AnimatedVisibility(
            visible = overlay == Overlay.Drawer && cfg.drawer == DrawerStyle.SWIPE_UP,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        ) {
            AppDrawer(
                apps = appState.all,
                onLaunch = { app ->
                    overlay = Overlay.None
                    onLaunch(app)
                },
                onAppLongPress = { overlay = Overlay.AppMenu(it) },
                onClose = { overlay = Overlay.None },
                modifier = Modifier.fillMaxSize(),
            )
        }
        AnimatedVisibility(
            visible = overlay == Overlay.Drawer && cfg.drawer == DrawerStyle.SIDE_TRAY,
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
        ) {
            SideTray(
                apps = appState.all,
                onLaunch = { app ->
                    overlay = Overlay.None
                    onLaunch(app)
                },
                onAppLongPress = { overlay = Overlay.AppMenu(it) },
                onClose = { overlay = Overlay.None },
            )
        }

        when (val o = overlay) {
            is Overlay.AppMenu -> ContextMenu(
                title = o.app.label,
                entries = listOf<Pair<String, () -> Unit>>(
                    "Add to home" to { addToHome(o.app) },
                    "App info" to {
                        onAppInfo(o.app)
                        overlay = Overlay.None
                    },
                ),
                onDismiss = { overlay = Overlay.Drawer },
            )
            is Overlay.ItemMenu -> {
                val item = o.item
                val app = appsByKey[item.ref]
                val entries = buildList<Pair<String, () -> Unit>> {
                    add("Remove from home" to { removeItem(item) })
                    if (item.kind == ItemKind.APP && app != null) {
                        add(
                            "App info" to {
                                onAppInfo(app)
                                overlay = Overlay.None
                            },
                        )
                    }
                }
                ContextMenu(
                    title = app?.label ?: NativeWidgets.label(item.ref),
                    entries = entries,
                    onDismiss = { overlay = Overlay.None },
                )
            }
            Overlay.HomeMenu -> {
                val hasClock = home.items.any { it.id == "w:clock" }
                val entries = buildList<Pair<String, () -> Unit>> {
                    add("Home settings" to { overlay = Overlay.Settings })
                    add("Dynamic Island" to { overlay = Overlay.Island })
                    add(
                        "Wallpaper" to {
                            onWallpaper()
                            overlay = Overlay.None
                        },
                    )
                    if (!hasClock) add("Add clock widget" to { addClock() })
                }
                ContextMenu(title = "Home", entries = entries, onDismiss = { overlay = Overlay.None })
            }
            Overlay.Settings -> HomeSettings(
                config = cfg,
                onChange = { c ->
                    store.update { s -> s.copy(config = c, items = HomeLayout.fitToGrid(s.items, c.grid)) }
                },
                onClose = { overlay = Overlay.None },
            )
            Overlay.Island -> IslandSettingsScreen(
                onClose = { overlay = Overlay.None },
                onOpenAccessibility = onOpenAccessibility,
                onOpenAppInfo = onOpenOwnAppInfo,
            )
            Overlay.None, Overlay.Drawer -> Unit
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int) {
    if (count <= 1) return
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        repeat(count) { i ->
            Box(
                Modifier
                    .padding(horizontal = 4.dp)
                    .size(if (i == current) 8.dp else 6.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (i == current) 0.95f else 0.4f)),
            )
        }
    }
}

@Composable
private fun Dock(items: List<AppInfo>, onLaunch: (AppInfo) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(Color.Black.copy(alpha = 0.38f))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { app ->
            AppIcon(app, showLabel = false, onClick = { onLaunch(app) })
        }
    }
}

/** Thin handle on the right edge: swipe left (or tap) to open the side tray. */
@Composable
private fun BoxScope.EdgeHandle(onOpen: () -> Unit) {
    Box(
        Modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight(0.5f)
            .width(28.dp)
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total < -40.dp.toPx()) onOpen() },
                    onDragCancel = { total = 0f },
                    onHorizontalDrag = { change, amount ->
                        total += amount
                        change.consume()
                    },
                )
            }
            .pointerInput(Unit) { detectTapGestures { onOpen() } },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(
            Modifier
                .padding(end = 4.dp)
                .width(4.dp)
                .height(64.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.5f)),
        )
    }
}

@Composable
private fun BoxScope.RemoveHint(highlight: Boolean) {
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (highlight) Color(0xCCE53935) else Color(0x99000000))
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Text("Remove", color = Color.White, fontSize = 14.sp)
    }
}
