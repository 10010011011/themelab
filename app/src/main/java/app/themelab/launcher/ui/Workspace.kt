package app.themelab.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Paged icon and widget grid. Long-press an item to drag it; release without moving to open its menu. */
@Composable
fun Workspace(
    state: HomeState,
    apps: Map<String, AppInfo>,
    pagerState: PagerState,
    drag: DragController,
    onLaunch: (AppInfo) -> Unit,
    onItemMenu: (HomeItem) -> Unit,
    onEmptyLongPress: () -> Unit,
    onDrop: (item: HomeItem, page: Int, col: Int, row: Int) -> Unit,
    onRemove: (HomeItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var gridRoot by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(modifier.onGloballyPositioned { gridRoot = it.positionInRoot() }) {
        val cols = state.config.cols
        val rows = state.config.rows
        val cellW = maxWidth / cols
        val cellH = maxHeight / rows
        val cellWPx = with(density) { cellW.toPx() }
        val cellHPx = with(density) { cellH.toPx() }
        val widthPx = with(density) { maxWidth.toPx() }

        SideEffect {
            drag.cellW = cellW
            drag.cellH = cellH
            drag.removeLine = gridRoot.y
        }

        // Holding a dragged item at a screen edge flips the page.
        val edge = with(density) { 36.dp.toPx() }
        val relX = drag.pointer.x - gridRoot.x
        val zone = if (!drag.active) 0 else if (relX < edge) -1 else if (relX > widthPx - edge) 1 else 0
        LaunchedEffect(zone) {
            while (zone != 0) {
                delay(600)
                val target = (pagerState.currentPage + zone).coerceIn(0, pagerState.pageCount - 1)
                if (target == pagerState.currentPage) break
                pagerState.animateScrollToPage(target)
            }
        }

        val handleDrop: (HomeItem, Offset) -> Unit = { item, pointer ->
            if (pointer.y < gridRoot.y) {
                onRemove(item)
            } else {
                val topLeft = pointer - drag.grab - gridRoot
                val col = (topLeft.x / cellWPx).roundToInt().coerceIn(0, (cols - item.spanX).coerceAtLeast(0))
                val row = (topLeft.y / cellHPx).roundToInt().coerceIn(0, (rows - item.spanY).coerceAtLeast(0))
                onDrop(item, pagerState.currentPage, col, row)
            }
        }

        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            Box(Modifier.fillMaxSize()) {
                // Empty space: long-press opens the home menu. Items sit above this layer.
                Box(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures(onLongPress = { onEmptyLongPress() })
                    },
                )
                state.items.filter { it.page == page }.forEach { item ->
                    key(item.id) {
                        HomeItemView(
                            item = item,
                            app = apps[item.ref],
                            cellW = cellW,
                            cellH = cellH,
                            showLabels = state.config.showLabels,
                            drag = drag,
                            onLaunch = onLaunch,
                            onItemMenu = onItemMenu,
                            onDrop = handleDrop,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeItemView(
    item: HomeItem,
    app: AppInfo?,
    cellW: Dp,
    cellH: Dp,
    showLabels: Boolean,
    drag: DragController,
    onLaunch: (AppInfo) -> Unit,
    onItemMenu: (HomeItem) -> Unit,
    onDrop: (HomeItem, Offset) -> Unit,
) {
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier
            .offset(cellW * item.col, cellH * item.row)
            .size(cellW * item.spanX, cellH * item.spanY)
            .onGloballyPositioned { rootPos = it.positionInRoot() }
            .alpha(if (drag.itemId == item.id) 0f else 1f)
            .pointerInput(item) {
                detectTapGestures(onTap = {
                    if (System.currentTimeMillis() > drag.suppressTapUntil && app != null) onLaunch(app)
                })
            }
            .pointerInput(item) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { local ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        drag.start(item.id, rootPos + local, local)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        drag.pointer += amount
                        drag.travel += amount.getDistance()
                    },
                    onDragEnd = {
                        val pointer = drag.pointer
                        val moved = drag.moved
                        drag.stop()
                        if (moved) onDrop(item, pointer) else onItemMenu(item)
                    },
                    onDragCancel = { drag.stop() },
                )
            },
    ) {
        ItemContent(item, app, showLabels)
    }
}

@Composable
fun ItemContent(item: HomeItem, app: AppInfo?, showLabels: Boolean) {
    when (item.kind) {
        ItemKind.APP -> if (app != null) {
            Column(
                Modifier.fillMaxSize().padding(2.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(bitmap = app.icon, contentDescription = app.label, modifier = Modifier.size(52.dp))
                if (showLabels) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        app.label,
                        color = Color.White,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1f), 4f)),
                    )
                }
            }
        }
        ItemKind.WIDGET -> NativeWidget(item.ref)
    }
}
