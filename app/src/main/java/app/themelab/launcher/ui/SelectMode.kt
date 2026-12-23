package app.themelab.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.themelab.launcher.data.HomeStore
import app.themelab.launcher.logic.DragMath
import app.themelab.launcher.logic.Folders
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.Pages
import app.themelab.launcher.logic.PickGeometry
import app.themelab.launcher.logic.Selection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToInt

/** Picking several icons at once. [before] is the layout as it was, for Cancel and Undo. */
@Stable
class SelectState(val before: HomeState, initial: Set<String> = emptySet()) {
    var ids by mutableStateOf(initial)

    /** The box being drawn with the finger. */
    var box by mutableStateOf<Rect?>(null)

    /** Where the finger is while the picked icons are carried. */
    var carry by mutableStateOf<Offset?>(null)

    /** The icon the finger took hold of; it lands where the finger lets go. */
    var carriedBy: String? = null

    val carrying: Boolean get() = carry != null

    fun toggle(id: String) {
        ids = if (id in ids) ids - id else ids + id
    }

    fun changed(now: HomeState): Boolean =
        now.items.toSet() != before.items.toSet() || now.dock != before.dock || now.pageCount != before.pageCount

    fun restore(now: HomeState): HomeState = now.copy(items = before.items, dock = before.dock, pages = before.pageCount, mainPage = before.mainPage)
}

private const val TURN_MS = 620L

/**
 * Everything of the selection mode that lies over the home screen. A finger draws a box like a mouse does on a
 * computer, a tap picks or drops one icon, and dragging a picked icon carries all of them, also to another page.
 */
@Composable
fun BoxScope.SelectLayer(
    select: SelectState,
    store: HomeStore,
    env: ItemEnv,
    drag: DragController,
    pagerState: PagerState,
    /** Room the dock and the page dots take at the bottom. */
    bottomRoom: Dp,
    say: (String) -> Unit,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val t = LocalLab.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    fun geometry() = PickGeometry(
        drag.grid, drag.cell.width, drag.cell.height, drag.dock, pagerState.currentPage, store.state.config.taskbar,
    )

    fun drop(at: Offset) {
        val state = store.state
        val g = geometry()
        val page = if (pagerState.isScrollInProgress) pagerState.targetPage else pagerState.currentPage
        val next = when {
            g.showDock && g.dock.has(at.x, at.y) ->
                Selection.toDock(state, select.ids, DragMath.dockIndex(at.x, g.dock, state.dock.orEmpty().count { it.id !in select.ids }))
            at.y >= g.grid.top && g.cellW > 0f -> {
                val col = floor((at.x - g.grid.left) / g.cellW).toInt().coerceIn(0, state.config.cols - 1)
                val row = floor((at.y - g.grid.top) / g.cellH).toInt().coerceIn(0, state.config.rows - 1)
                Selection.move(state, select.ids, select.carriedBy, page, col, row)
            }
            else -> return
        }
        if (next == null) {
            haptics.performHapticFeedback(HapticFeedbackType.Reject)
            say("There is no room there")
        } else {
            store.update { next }
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
    }

    Box(
        Modifier.fillMaxSize().testTag("select").pointerInput(select) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val from = down.position
                val hit = Selection.at(store.state, geometry(), from.x, from.y)
                val base = select.ids
                val onPicked = hit != null && hit in base
                var moved = false
                var at = from
                try {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        at = c.position
                        c.consume()
                        if (!moved && (at - from).getDistance() > viewConfiguration.touchSlop) {
                            moved = true
                            if (onPicked) {
                                select.carriedBy = hit
                                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            }
                        }
                        if (moved) {
                            if (onPicked) {
                                select.carry = at
                            } else {
                                select.box = Rect(minOf(from.x, at.x), minOf(from.y, at.y), maxOf(from.x, at.x), maxOf(from.y, at.y))
                                val next = base + Selection.within(store.state, geometry(), from.x, from.y, at.x, at.y)
                                if (next.size > select.ids.size) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                select.ids = next
                            }
                        }
                        if (!c.pressed) break
                    }
                    when {
                        !moved && hit != null -> {
                            select.toggle(hit)
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        moved && onPicked -> drop(at)
                    }
                } finally {
                    select.box = null
                    select.carry = null
                }
            }
        },
    )

    select.box?.let { box ->
        val accent = t.accent
        Canvas(Modifier.fillMaxSize().testTag("selectionBox")) {
            val corner = CornerRadius(10.dp.toPx())
            val size = Size(box.width, box.height)
            drawRoundRect(accent.copy(alpha = 0.16f), box.topLeft, size, corner)
            drawRoundRect(accent.copy(alpha = 0.9f), box.topLeft, size, corner, style = Stroke(1.5.dp.toPx()))
        }
    }

    // Holding the carried icons at an edge turns the page.
    val edge by remember(select) {
        derivedStateOf {
            val c = select.carry
            when {
                c == null -> 0
                c.x < drag.edge -> -1
                c.x > drag.screenWidth - drag.edge -> 1
                else -> 0
            }
        }
    }
    LaunchedEffect(edge) {
        while (edge != 0) {
            delay(TURN_MS)
            val target = pagerState.currentPage + edge
            if (target !in 0 until pagerState.pageCount) break
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            pagerState.animateScrollToPage(target)
        }
    }

    // The picked icons as a little stack under the finger.
    select.carry?.let { at ->
        val stack = Selection.ordered(store.state, select.ids).sortedByDescending { it.id == select.carriedBy }.take(3)
        val w = with(density) { drag.cell.width.toDp() }
        val h = with(density) { drag.cell.height.toDp() }
        stack.asReversed().forEachIndexed { i, item ->
            val depth = stack.size - 1 - i
            val step = with(density) { 9.dp.toPx() }
            Box(
                Modifier
                    .offset { IntOffset((at.x - drag.cell.width / 2 + depth * step).roundToInt(), (at.y - drag.cell.height / 2 - depth * step).roundToInt()) }
                    .size(w, h)
                    .graphicsLayer { rotationZ = depth * 6f; scaleX = 1.08f; scaleY = 1.08f },
                contentAlignment = Alignment.Center,
            ) { ItemContent(item, env, w, h, showLabel = false) }
        }
        Box(
            Modifier.offset { IntOffset((at.x + 18.dp.toPx()).roundToInt(), (at.y - 58.dp.toPx()).roundToInt()) }
                .size(28.dp).clip(CircleShape).background(t.accent),
            contentAlignment = Alignment.Center,
        ) { LabText("${select.ids.size}", size = 13, color = t.onAccent, weight = FontWeight.Bold) }
    }

    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 420f)) }
    val count = select.ids.size

    // Top: how many are picked, and the way out.
    Row(
        Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()
            .graphicsLayer { translationY = -(1f - enter.value) * 90.dp.toPx() }
            .clip(RoundedCornerShape(32.dp)).background(t.card).pointerInput(Unit) { detectTapGestures { } }.padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(UiIcons.Close, "Cancel selection", onCancel)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            LabText(if (count == 1) "1 selected" else "$count selected", size = 18, weight = FontWeight.SemiBold, lines = 1)
            LabText("Drag a box, or drag picked icons", size = 12, color = t.textDim, lines = 1)
        }
        LabButton("Done", filled = true, onClick = onDone)
    }

    // Bottom: the floating toolbar.
    val page = pagerState.currentPage
    val elsewhere = Selection.ordered(store.state, select.ids).any { s -> store.state.items.none { it.id == s.id && it.page == page } }
    val apps = Selection.ordered(store.state, select.ids).sumOf { if (it.kind == ItemKind.FOLDER) it.children.size else if (it.kind == ItemKind.APP) 1 else 0 }
    val atEnd = page >= store.state.pageCount - 1
    FloatingToolbar(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 4.dp, end = 4.dp, bottom = bottomRoom + 6.dp)
            .graphicsLayer {
                translationY = (1f - enter.value) * 140.dp.toPx()
                alpha = enter.value.coerceIn(0f, 1f)
            }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        // On a narrow phone the buttons share the width instead of running off the edge.
        val share = Modifier.weight(1f, fill = false)
        ToolButton(UiIcons.Back, "Previous", share, enabled = page > 0) { scope.launch { pagerState.animateScrollToPage(page - 1) } }
        ToolButton(UiIcons.Select, "All", share) {
            val state = store.state
            val here = (state.items.filter { it.page == page && Selection.selectable(it) } +
                if (state.config.taskbar) state.dock.orEmpty() else emptyList()).map { it.id }.toSet()
            select.ids = if (select.ids.containsAll(here)) select.ids - here else select.ids + here
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
        ToolButton(UiIcons.MoveHere, "Move here", share.width(72.dp), enabled = count > 0 && elsewhere, filled = count > 0 && elsewhere) {
            val first = Selection.ordered(store.state, select.ids).firstOrNull() ?: return@ToolButton
            Selection.move(store.state, select.ids, first.id, page, first.col, first.row)?.let { next -> store.update { next } }
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        ToolButton(UiIcons.Folder, "Folder", share, enabled = apps >= 2) {
            val id = "f:${System.currentTimeMillis()}"
            val two = Selection.ordered(store.state, select.ids).filter { it.kind == ItemKind.APP }.take(2)
            val title = if (two.size == 2) Folders.suggestTitle(env.apps[two[0].ref]?.category ?: -1, env.apps[two[1].ref]?.category ?: -2) else "Folder"
            Selection.toFolder(store.state, select.ids, id, title)?.let { next ->
                store.update { next }
                select.ids = setOf(id)
            }
        }
        ToolButton(UiIcons.Delete, "Remove", share, enabled = count > 0, danger = true) {
            val ids = select.ids
            store.update { Selection.remove(it, ids) }
            select.ids = emptySet()
        }
        ToolButton(if (atEnd) UiIcons.Add else UiIcons.Forward, if (atEnd) "New page" else "Next", share) {
            if (atEnd && !Pages.isEmpty(store.state, page)) store.update { Pages.add(it) }
            scope.launch { pagerState.animateScrollToPage(page + 1) }
        }
    }
}
