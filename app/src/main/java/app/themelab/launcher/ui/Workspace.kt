package app.themelab.launcher.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.logic.Area
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeLayout
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.Pages
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape

/** The outline of where the dragged item would land. */
data class Ghost(val page: Int, val col: Int, val row: Int, val spanX: Int, val spanY: Int, val fits: Boolean)

/** What can be done with an item, wherever it is shown. */
class ItemCallbacks(
    val onTap: (HomeItem, Rect) -> Unit,
    val onPress: (HomeItem, Rect) -> Unit,
    /** An app that is tapped inside a large folder. */
    val onApp: (AppInfo, Rect) -> Unit,
    val onSetUp: (HomeItem) -> Unit,
)

/** The pages of icons, folders and widgets. It draws [items] as they are given; the drag decides what those are. */
@Composable
fun Workspace(
    items: List<HomeItem>,
    env: ItemEnv,
    pagerState: PagerState,
    drag: DragController,
    ghost: Ghost?,
    folderTarget: String?,
    calls: ItemCallbacks,
    onEmptyPress: (Offset) -> Unit,
    onEmptyDoubleTap: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Set<String> = emptySet(),
    carrying: Boolean = false,
    /** Set, a tap on bare page is reported, for a theme that draws its own icons under the pages. */
    onEmptyTap: ((Offset) -> Unit)? = null,
) {
    val emptyTap by rememberUpdatedState(onEmptyTap)
    val emptyPress by rememberUpdatedState(onEmptyPress)
    val emptyDouble by rememberUpdatedState(onEmptyDoubleTap)
    BoxWithConstraints(
        modifier.onGloballyPositioned {
            val p = it.positionInRoot()
            drag.grid = Area(p.x, p.y, p.x + it.size.width, p.y + it.size.height)
            drag.cell = Size(it.size.width / env.config.cols.toFloat(), it.size.height / env.config.rows.toFloat())
        },
    ) {
        val cellW = maxWidth / env.config.cols
        val cellH = maxHeight / env.config.rows
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().testTag("pager"),
            userScrollEnabled = !drag.busy,
            // The neighbours stay ready, so a page turn during a drag shows a finished page.
            beyondViewportPageCount = 1,
        ) { page ->
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize().pointerInput(onEmptyTap != null) {
                        // With taps to report, waiting to rule out a double tap would delay every app; the caller tells them apart.
                        if (emptyTap != null) detectTapGestures(onLongPress = { emptyPress(it) }, onTap = { emptyTap?.invoke(it) })
                        else detectTapGestures(onLongPress = { emptyPress(it) }, onDoubleTap = { emptyDouble() })
                    },
                )
                if (ghost != null && ghost.page == page) GhostFrame(ghost, cellW, cellH)
                items.filter { it.page == page }.forEach { item ->
                    key(item.id) { PlacedItem(item, env, cellW, cellH, item.id == folderTarget, calls, item.id in selected, carrying) }
                }
            }
        }
    }
}

@Composable
private fun GhostFrame(g: Ghost, cellW: Dp, cellH: Dp) {
    val t = LocalLab.current
    val spec = spring<Dp>(dampingRatio = 0.8f, stiffness = 700f)
    val x by animateDpAsState(cellW * g.col, spec, label = "ghostX")
    val y by animateDpAsState(cellH * g.row, spec, label = "ghostY")
    val color = if (g.fits) t.accent else t.danger
    Box(
        Modifier.offset { IntOffset(x.roundToPx(), y.roundToPx()) }.size(cellW * g.spanX, cellH * g.spanY).padding(5.dp)
            .clip(t.widgetShape).background(color.copy(alpha = 0.13f)).border(1.5.dp, color.copy(alpha = 0.6f), t.widgetShape),
    )
}

@Composable
private fun PlacedItem(item: HomeItem, env: ItemEnv, cellW: Dp, cellH: Dp, joining: Boolean, calls: ItemCallbacks, picked: Boolean, carrying: Boolean) {
    val t = LocalLab.current
    val spot = rememberSpot()
    val now by rememberUpdatedState(item)
    val act by rememberUpdatedState(calls)
    // Icons that make room glide aside.
    val glide = spring<Dp>(dampingRatio = 0.82f, stiffness = 480f)
    val x by animateDpAsState(cellW * item.col, glide, label = "itemX")
    val y by animateDpAsState(cellH * item.row, glide, label = "itemY")
    val grow by animateFloatAsState(if (joining) 1.12f else 1f, label = "join")
    // Picked icons give a little, with a bounce.
    val give by animateFloatAsState(if (picked) 0.9f else 1f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "picked")
    val icon = item.kind == ItemKind.APP || item.kind == ItemKind.SHORTCUT || item.kind == ItemKind.FOLDER && !(item.spanX > 1 && item.spanY > 1)
    val width = cellW * item.spanX
    val height = cellH * item.spanY
    Box(
        Modifier
            .offset { IntOffset(x.roundToPx(), y.roundToPx()) }
            .size(width, height)
            .spot(spot)
            .testTag("item:${item.id}")
            .graphicsLayer {
                scaleX = grow * give
                scaleY = grow * give
                alpha = if (picked && carrying) 0.25f else 1f
            }
            .then(
                if (icon) {
                    Modifier.iconPress(nameOf(item, env), stateOf(item, env), { calls.onTap(now, spot.rect) }, { calls.onPress(now, spot.rect) })
                } else {
                    Modifier.watchLongPress(item.id) { act.onPress(now, spot.rect) }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (joining) Box(Modifier.size(env.iconSize * 1.3f).clip(t.folderShape).background(t.folder).border(1.5.dp, t.accent, t.folderShape))
        if (picked) PickedPlate()
        ItemContent(
            item, env, width, height,
            onApp = calls.onApp, onOpen = { calls.onTap(now, spot.rect) }, onSetUp = { calls.onSetUp(now) },
        )
        if (picked) PickedCheck(item.id)
    }
}

@Composable
private fun BoxScope.PickedPlate() {
    val t = LocalLab.current
    Box(
        Modifier.matchParentSize().padding(2.dp).clip(RoundedCornerShape(26.dp)).background(t.accent.copy(alpha = 0.22f))
            .border(2.dp, t.accent, RoundedCornerShape(26.dp)),
    )
}

@Composable
private fun BoxScope.PickedCheck(id: String) {
    val t = LocalLab.current
    Box(Modifier.align(Alignment.TopEnd).size(22.dp).testTag("picked:$id").clip(CircleShape).background(t.accent), contentAlignment = Alignment.Center) {
        Icon(UiIcons.Check, "Selected", Modifier.size(15.dp), tint = t.onAccent)
    }
}

fun nameOf(item: HomeItem, env: ItemEnv): String = when (item.kind) {
    ItemKind.APP -> env.apps[item.ref]?.let { env.label(it) } ?: "app"
    ItemKind.FOLDER -> item.ref.ifBlank { "Folder" }
    ItemKind.SHORTCUT -> env.pinned[item.ref]?.label ?: "Shortcut"
    ItemKind.WIDGET -> NativeWidgets.label(item.ref)
    ItemKind.APPWIDGET -> "Widget"
}

private fun stateOf(item: HomeItem, env: ItemEnv): String? {
    val app = env.apps[item.ref]?.takeIf { item.kind == ItemKind.APP } ?: return null
    return if (env.isPaused(app)) "Paused" else if (env.hasDot(app.pkg)) "Has notifications" else null
}

/** The row of favourites that stays on every page. The icons share the width evenly and close ranks around a gap. */
@Composable
fun DockBar(
    items: List<HomeItem>,
    env: ItemEnv,
    drag: DragController,
    gap: Int?,
    folderTarget: String?,
    calls: ItemCallbacks,
    modifier: Modifier = Modifier,
    selected: Set<String> = emptySet(),
    carrying: Boolean = false,
) {
    val t = LocalLab.current
    val height = env.iconSize + if (t.framed) 4.dp else 26.dp
    val plate = env.config.dockBackground && (items.isNotEmpty() || drag.dragging)
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(horizontal = if (t.framed) 6.dp else 14.dp, vertical = if (t.framed) 3.dp else 10.dp).height(height)
            .then(if (plate) t.surface(t.dockShape, t.dock) else Modifier)
            .onGloballyPositioned {
                val p = it.positionInRoot()
                drag.dock = Area(p.x, p.y, p.x + it.size.width, p.y + it.size.height)
            },
    ) {
        val slots = (items.size + if (gap != null) 1 else 0).coerceAtLeast(1)
        val slotW = maxWidth / slots
        items.forEachIndexed { index, item ->
            key(item.id) {
                val spot = rememberSpot()
                val now by rememberUpdatedState(item)
                val place = if (gap != null && index >= gap) index + 1 else index
                val x by animateDpAsState(slotW * place, spring(dampingRatio = 0.82f, stiffness = 520f), label = "dockX")
                val grow by animateFloatAsState(if (item.id == folderTarget) 1.15f else 1f, label = "dockJoin")
                Box(
                    Modifier.offset { IntOffset(x.roundToPx(), 0) }.width(slotW).height(height).spot(spot).testTag("dock:${item.id}")
                        .graphicsLayer {
                            scaleX = grow
                            scaleY = grow
                            alpha = if (carrying && item.id in selected) 0.25f else 1f
                        }
                        .iconPress(nameOf(item, env), stateOf(item, env), { calls.onTap(now, spot.rect) }, { calls.onPress(now, spot.rect) }),
                    contentAlignment = Alignment.Center,
                ) {
                    if (item.id in selected) PickedPlate()
                    ItemContent(item, env, slotW, height, showLabel = false)
                    if (item.id in selected) PickedCheck(item.id)
                }
            }
        }
    }
}

/** Which page is showing. During a drag the last mark is a plus: a new page. */
@Composable
fun PageDots(count: Int, current: Int, adding: Boolean, onLongPress: () -> Unit = {}) {
    val t = LocalLab.current
    Row(
        Modifier.fillMaxWidth().height(if (t.framed || t.pad) 12.dp else 20.dp).pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (count <= 1) return@Row
        repeat(count) { i ->
            val on = i == current
            val width by animateDpAsState(if (on) 22.dp else 7.dp, spring(dampingRatio = 0.5f, stiffness = 500f), label = "dot")
            if (adding && i == count - 1) {
                Icon(UiIcons.Add, null, Modifier.padding(horizontal = 2.dp).size(14.dp), tint = t.homeText.copy(alpha = if (on) 1f else 0.6f))
            } else {
                Box(Modifier.padding(horizontal = 3.dp).size(width.coerceAtLeast(0.dp), 7.dp).clip(CircleShape).background(t.homeText.copy(alpha = if (on) 0.95f else 0.4f)))
            }
        }
    }
}

/** How many pages the pager has: while something is dragged, one more when the last page is not empty already. */
fun pagesFor(state: HomeState, dragging: Boolean): Int {
    val count = state.pageCount
    return count + if (dragging && !Pages.isEmpty(state, count - 1)) 1 else 0
}
