package app.themelab.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.themelab.launcher.logic.AppSearch
import app.themelab.launcher.logic.GridSpec
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.WidgetSizing
import app.themelab.launcher.widgets.WidgetController
import app.themelab.launcher.widgets.WidgetEntry
import app.themelab.launcher.widgets.WidgetGroup
import kotlin.math.min
import kotlin.math.roundToInt

private const val PREVIEW_H = 150

/** Every widget on the phone with its preview. Tap one to add it, or hold it and carry it to a place. */
@Composable
fun WidgetPicker(
    only: String?,
    widgets: WidgetController,
    version: Int,
    grid: GridSpec,
    cell: Size,
    onAdd: (WidgetEntry, Int, Int) -> Unit,
    onLift: (WidgetEntry, Int, Int) -> Unit,
    onClose: () -> Unit,
) {
    val t = LocalLab.current
    var query by remember { mutableStateOf("") }
    var openPkg by remember { mutableStateOf(only) }
    val all by produceState<List<WidgetGroup>?>(null, version) { value = widgets.catalog() }
    val groups = remember(all, query, only) {
        val base = all.orEmpty().filter { only == null || it.pkg == only }
        val q = AppSearch.fold(query.trim())
        if (q.isEmpty()) base else base.mapNotNull { g ->
            if (q in AppSearch.fold(g.label)) g else g.copy(entries = g.entries.filter { q in AppSearch.fold(it.label) }).takeIf { it.entries.isNotEmpty() }
        }
    }
    LabPage(if (only == null) "Widgets" else groups.firstOrNull()?.let { "${it.label} widgets" } ?: "Widgets", onDone = onClose, scroll = false) {
        if (only == null) LabField(query, "Search widgets", { query = it }, Modifier.padding(bottom = 10.dp), icon = UiIcons.Search)
        if (all == null) {
            Note("Looking for widgets\u2026")
            return@LabPage
        }
        if (groups.isEmpty()) Note(if (query.isBlank()) "This app has no widgets." else "No widget matches \u201c$query\u201d.")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            items(groups, key = { it.pkg + it.label }) { g ->
                val open = only != null || query.isNotBlank() || openPkg == g.pkg + g.label || openPkg == null && g.pkg == groups.first().pkg
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(t.cardShape).background(t.card)) {
                    if (only == null) GroupHeader(g, open) { openPkg = if (open) "" else g.pkg + g.label }
                    if (open) {
                        LazyRow(contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = if (only != null) 14.dp else 0.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(g.entries) { e -> WidgetCard(e, widgets, grid, cell, onAdd, onLift) }
                        }
                    }
                }
            }
            item { Note("Tap a widget to add it, or hold it and drag it to a place. The first time, Android asks whether ThemeLab may show widgets of other apps.") }
        }
    }
}

@Composable
private fun GroupHeader(g: WidgetGroup, open: Boolean, onClick: () -> Unit) {
    val t = LocalLab.current
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (g.icon != null) {
            Image(g.icon, null, Modifier.size(36.dp))
        } else {
            Box(Modifier.size(36.dp).clip(CircleShape).background(t.accent), contentAlignment = Alignment.Center) {
                Icon(UiIcons.Widgets, null, Modifier.size(20.dp), tint = t.onAccent)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            LabText(g.label, size = 16, lines = 1)
            LabText(if (g.entries.size == 1) "1 widget" else "${g.entries.size} widgets", size = 13, color = t.textDim)
        }
        Icon(UiIcons.Expand, null, Modifier.size(22.dp).rotate(if (open) 180f else 0f), tint = t.textDim)
    }
}

@Composable
private fun WidgetCard(
    e: WidgetEntry,
    widgets: WidgetController,
    grid: GridSpec,
    cell: Size,
    onAdd: (WidgetEntry, Int, Int) -> Unit,
    onLift: (WidgetEntry, Int, Int) -> Unit,
) {
    val t = LocalLab.current
    val haptics = LocalHapticFeedback.current
    val (w, h) = remember(e, cell, grid) { WidgetSizing.initial(e.spec, cell.width, cell.height, grid) }
    val lift by rememberUpdatedState(onLift)
    val add by rememberUpdatedState(onAdd)
    // Wide widgets get a wider card, so previews keep a size that can be read.
    val cardW = (if (w >= 4) 268 else if (w == 3) 216 else 164).dp
    Column(
        Modifier.width(cardW).clip(t.cardShape).background(t.cardHigh)
            .pointerInput(e) {
                detectTapGestures(
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        lift(e, w, h)
                    },
                    onTap = { add(e, w, h) },
                )
            }.padding(10.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(PREVIEW_H.dp), contentAlignment = Alignment.Center) { Preview(e, widgets, w, h, cell, cardW.value - 20f) }
        LabText(e.label, Modifier.padding(top = 8.dp), size = 14, lines = 1)
        LabText("$w \u00d7 $h" + if (e.about.isNotBlank()) " \u00b7 ${e.about}" else "", size = 12, color = t.textDim, lines = 2)
    }
}

/** The widget as it will look: drawn live when the app offers that, else the app's picture. */
@Composable
private fun Preview(e: WidgetEntry, widgets: WidgetController, spanX: Int, spanY: Int, cell: Size, roomW: Float) {
    val context = LocalContext.current
    val t = LocalLab.current
    val density = LocalDensity.current.density
    val natural = Size((cell.width * spanX / density).coerceAtLeast(60f), (cell.height * spanY / density).coerceAtLeast(40f))
    val k = min(1f, min(roomW / natural.width, PREVIEW_H / natural.height))
    val info = e.info
    val live = remember(e) { info?.let { widgets.livePreview(context, it) } }
    val picture by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, e) { if (info != null && live == null) value = widgets.preview(info) }
    when {
        e.nativeRef != null -> Box(Modifier.requiredSize(natural.width.dp, natural.height.dp).scale(k)) { NativeWidget(e.nativeRef, preview = true) }
        live != null -> AndroidView({ live }, Modifier.requiredSize(natural.width.dp, natural.height.dp).scale(k).clip(t.widgetShape))
        picture != null -> picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        else -> Icon(UiIcons.Widgets, null, Modifier.size(40.dp), tint = t.textDim)
    }
    // The preview is only to look at: its buttons must not work here.
    Box(Modifier.fillMaxSize().pointerInput(Unit) { })
}

/** An item for a widget that is added now. ThemeLab's own can be there more than once. */
fun widgetItem(state: HomeState, e: WidgetEntry, spanX: Int, spanY: Int): HomeItem {
    val ref = e.nativeRef
    if (ref == null) return HomeItem("w:new", ItemKind.APPWIDGET, e.info?.provider?.flattenToString().orEmpty(), 0, 0, 0, spanX, spanY)
    val taken = state.items.map { it.id }.toSet()
    val id = generateSequence(1) { it + 1 }.map { if (it == 1) "w:$ref" else "w:$ref#$it" }.first { it !in taken }
    return HomeItem(id, ItemKind.WIDGET, ref, 0, 0, 0, spanX, spanY)
}

/** Keeps Android's list of widget ids in step with the layout. */
object WidgetIds {
    fun used(state: HomeState): Set<Int> = state.items.map { it.widgetId }.filter { it != 0 }.toSet()
    fun release(w: WidgetController, state: HomeState) = w.deleteUnused(used(state))
}

/**
 * A frame around a widget with a handle on each side that can move. Sizes go in whole cells, neighbours make room as
 * the frame grows, and it never leaves the limits the widget itself sets.
 */
@Composable
fun ResizeFrame(
    item: HomeItem,
    drag: DragController,
    columns: IntRange,
    rows: IntRange,
    onResize: (col: Int, row: Int, spanX: Int, spanY: Int) -> Boolean,
    onDone: () -> Unit,
) {
    val t = LocalLab.current
    val haptics = LocalHapticFeedback.current
    val done by rememberUpdatedState(onDone)
    val density = LocalDensity.current
    val now by rememberUpdatedState(item)
    val cell = drag.cell
    val corner = Offset(drag.grid.left + item.col * cell.width, drag.grid.top + item.row * cell.height)
    val w = with(density) { (cell.width * item.spanX).toDp() }
    val h = with(density) { (cell.height * item.spanY).toDp() }

    fun tryTo(col: Int, row: Int, sx: Int, sy: Int): Boolean {
        if (sx !in columns || sy !in rows) return false
        val ok = onResize(col, row, sx, sy)
        if (ok) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        return ok
    }

    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { done() } })
    Box(
        Modifier.offset { IntOffset(corner.x.roundToInt(), corner.y.roundToInt()) }.size(w, h).padding(2.dp).border(2.dp, t.accent, t.widgetShape),
    ) {
        if (columns.first != columns.last) {
            Handle(Modifier.align(Alignment.CenterStart), cell.width, true) { d -> now.let { tryTo(it.col + d, it.row, it.spanX - d, it.spanY) } }
            Handle(Modifier.align(Alignment.CenterEnd), cell.width, true) { d -> now.let { tryTo(it.col, it.row, it.spanX + d, it.spanY) } }
        }
        if (rows.first != rows.last) {
            Handle(Modifier.align(Alignment.TopCenter), cell.height, false) { d -> now.let { tryTo(it.col, it.row + d, it.spanX, it.spanY - d) } }
            Handle(Modifier.align(Alignment.BottomCenter), cell.height, false) { d -> now.let { tryTo(it.col, it.row, it.spanX, it.spanY + d) } }
        }
        if (columns.first == columns.last && rows.first == rows.last) {
            LabText("This widget has a fixed size", Modifier.align(Alignment.Center).clip(t.chipShape).background(t.card).padding(12.dp), size = 13)
        } else {
            LabText(
                "${item.spanX} \u00d7 ${item.spanY}",
                Modifier.align(Alignment.Center).clip(t.chipShape).background(t.card.copy(alpha = 0.9f)).padding(horizontal = 14.dp, vertical = 6.dp),
                size = 13,
            )
        }
    }
}

/** Reports a step of one cell each time the finger has gone more than half a cell further. */
@Composable
private fun Handle(modifier: Modifier, cellPx: Float, horizontal: Boolean, onStep: (Int) -> Boolean) {
    val t = LocalLab.current
    val step by rememberUpdatedState(onStep)
    val size by rememberUpdatedState(cellPx)
    Box(
        modifier.size(44.dp).pointerInput(horizontal) {
            var gone = 0f
            detectDragGestures(onDragStart = { gone = 0f }) { change, amount ->
                change.consume()
                gone += if (horizontal) amount.x else amount.y
                val dir = if (gone > size * 0.5f) 1 else if (gone < -size * 0.5f) -1 else 0
                if (dir != 0 && step(dir)) gone -= dir * size
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(if (horizontal) 10.dp else 32.dp, if (horizontal) 32.dp else 10.dp).clip(CircleShape).background(t.accent))
    }
}
