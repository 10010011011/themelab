package app.themelab.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.themelab.launcher.data.AppInfo
import app.themelab.launcher.logic.HomeItem
import app.themelab.launcher.logic.HomeState
import app.themelab.launcher.logic.ItemKind
import app.themelab.launcher.logic.Orbit
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The Freefall theme's app pages. Every icon is drawn on one canvas that follows the pager, so the swipe from the
// arrangement to the ordinary pages is one movement under the finger; the widgets above are the usual workspace.

/** One thing in the arrangement: an app, a pinned shortcut or a group, which stays a group. */
class OrbitEntry(
    val item: HomeItem,
    val label: String,
    val icons: List<ImageBitmap>,
    val dot: Boolean,
    val paused: Boolean,
    /** The app, when the entry is one. */
    val app: AppInfo?,
    /** Gathered from the drawer's list: it has no place on the home screen to be moved or removed from. */
    val loose: Boolean = false,
)

fun orbitEntries(env: ItemEnv, state: HomeState, apps: List<AppInfo>, all: Boolean): List<OrbitEntry> {
    val placed = Orbit.order(state.dock.orEmpty(), state.items)
    val entries = placed.mapNotNull { item ->
        when (item.kind) {
            ItemKind.APP -> env.apps[item.ref]?.let {
                OrbitEntry(item, env.label(it), listOf(it.icon), env.hasDot(it.pkg), env.isPaused(it), it)
            }
            ItemKind.SHORTCUT -> env.pinned[item.ref]?.let { pin ->
                pin.icon?.let { OrbitEntry(item, pin.label, listOf(it), dot = false, paused = !pin.enabled, app = null) }
            }
            ItemKind.FOLDER -> item.children.mapNotNull { env.apps[it] }.let { inside ->
                OrbitEntry(item, item.ref, inside.take(4).map { it.icon }, inside.any { env.hasDot(it.pkg) }, paused = false, app = null)
            }
            else -> null
        }
    }
    if (!all) return entries
    val there = placed.flatMap { if (it.kind == ItemKind.FOLDER) it.children else listOf(it.ref) }.toSet()
    return entries + apps.filter { it.key !in there && it.key !in state.hidden }.sortedBy { env.label(it).lowercase() }.map {
        OrbitEntry(
            HomeItem("all:${it.key}", ItemKind.APP, it.key, 0, 0, 0), env.label(it), listOf(it.icon),
            env.hasDot(it.pkg), env.isPaused(it), it, loose = true,
        )
    }
}

/** Where everything stands on a screen of [width] by [height] dp; the arrangement is page [first]. */
class OrbitScene(
    val entries: List<OrbitEntry>,
    val layout: Orbit.Layout,
    val grid: Orbit.Grid,
    val first: Int,
    val width: Float,
) {
    val pages get() = first + 1 + grid.pages(entries.size)

    /** The entry under a finger at [x], [y] dp while the pager stands at [scroll], with where it is drawn. */
    fun hit(x: Float, y: Float, scroll: Float): Pair<Int, Orbit.Placement>? {
        var best: Pair<Int, Orbit.Placement>? = null
        var nearest = Float.MAX_VALUE
        for (i in entries.indices) {
            val at = Orbit.place(i, scroll, first, layout, grid, width) ?: continue
            val d = hypot(at.x - x, at.y - y)
            if (d < at.size * 0.66f && d < nearest) {
                nearest = d
                best = i to at
            }
        }
        return best
    }
}

/** The arrangement is worked out off the main thread, and again when the apps, the screen or the clear area change. */
@Composable
fun rememberOrbitScene(
    entries: List<OrbitEntry>,
    shapes: Orbit.Shapes,
    painted: String,
    first: Int,
    width: Float,
    height: Float,
    top: Float,
    bottom: Float,
): OrbitScene {
    val grid = remember(width, height, top, bottom) { Orbit.Grid.fit(width, height, top + 8, bottom) }
    val layout by produceState(Orbit.Layout(54f, emptyList()), entries.size, shapes, painted, width, height, top, bottom) {
        value = withContext(Dispatchers.Default) {
            val aspect = width / height
            val mask = Orbit.Mask.fromText(painted) ?: Orbit.Mask.of(shapes, aspect)
            val (fx, fy) = Orbit.toScreen(shapes.focusX, shapes.focusY, shapes.aspect, aspect)
            Orbit.arrange(entries.size, width, height, top, bottom, mask, fx, fy)
        }
    }
    return OrbitScene(entries, layout, grid, first, width)
}

@Composable
fun OrbitLayer(scene: OrbitScene, pager: PagerState, showLabels: Boolean, pressed: Int, modifier: Modifier = Modifier) {
    val t = LocalLab.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val base = LocalTextStyle.current
    // Names are laid out once; drawing them every frame of a swipe then costs nothing.
    val names: List<TextLayoutResult?> = remember(scene.entries, scene.grid.cellWidth, base, showLabels) {
        if (!showLabels) List(scene.entries.size) { null }
        else with(density) {
            val style = base.copy(color = Color.White, fontSize = 11.dp.toSp(), shadow = Shadow(Color.Black, Offset(0f, 1f), 6f))
            val widest = Constraints(maxWidth = (scene.grid.cellWidth - 10).dp.roundToPx().coerceAtLeast(1))
            scene.entries.map { measurer.measure(it.label, style, TextOverflow.Ellipsis, maxLines = 1, constraints = widest) }
        }
    }
    Canvas(modifier.fillMaxSize()) {
        // Read here and nowhere else: a swipe redraws the canvas without recomposing anything.
        val scroll = pager.currentPage + pager.currentPageOffsetFraction
        val side = scene.grid.icon.dp.toPx()
        scene.entries.forEachIndexed { i, entry ->
            val at = Orbit.place(i, scroll, scene.first, scene.layout, scene.grid, scene.width) ?: return@forEachIndexed
            val k = at.size / scene.grid.icon * if (i == pressed) 0.86f else 1f
            val tx = at.x.dp.toPx()
            val ty = at.y.dp.toPx()
            withTransform({
                translate(tx, ty)
                rotate(at.turn, pivot = Offset.Zero)
                scale(k, k, pivot = Offset.Zero)
            }) {
                entryPicture(entry, side, t.folder, t.accent)
                // Small icons go without names rather than with unreadable ones.
                names[i]?.takeIf { at.size >= 34 }?.let { drawText(it, topLeft = Offset(-it.size.width / 2f, side / 2 + 2.dp.toPx())) }
            }
        }
    }
}

private fun DrawScope.picture(image: ImageBitmap, left: Float, top: Float, side: Float, alpha: Float) {
    drawImage(
        image, dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(side.toInt(), side.toInt()),
        alpha = alpha, filterQuality = FilterQuality.Medium,
    )
}

private fun DrawScope.entryPicture(entry: OrbitEntry, side: Float, folder: Color, accent: Color) {
    val half = side / 2
    val alpha = if (entry.paused) 0.45f else 1f
    if (entry.item.kind == ItemKind.FOLDER) {
        drawRoundRect(folder, Offset(-half, -half), Size(side, side), CornerRadius(side * 0.3f))
        val mini = side * 0.36f
        entry.icons.forEachIndexed { n, icon ->
            picture(icon, -half + side * 0.1f + (n % 2) * (mini + side * 0.08f), -half + side * 0.1f + (n / 2) * (mini + side * 0.08f), mini, alpha)
        }
    } else {
        entry.icons.firstOrNull()?.let { picture(it, -half, -half, side, alpha) }
    }
    if (entry.dot) {
        drawCircle(Color.Black.copy(alpha = 0.4f), side * 0.14f, Offset(half * 0.8f, -half * 0.8f))
        drawCircle(accent, side * 0.11f, Offset(half * 0.8f, -half * 0.8f))
    }
}

/**
 * Paint over what icons must stay off, on whatever wallpaper is behind. [done] gets the painted area, "" to go back
 * to the theme's own, or null to leave things as they were.
 */
@Composable
fun ClearAreaEditor(shapes: Orbit.Shapes, painted: String, done: (String?) -> Unit) {
    var mask by remember { mutableStateOf<Orbit.Mask?>(Orbit.Mask.fromText(painted)) }
    var erase by remember { mutableStateOf(false) }
    var changed by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(shapes) {
                    detectTapGestures { p ->
                        mask = (mask ?: Orbit.Mask.of(shapes, size.width / size.height.toFloat()))
                            .paint(p.x / size.width, p.y / size.height, 2.4f, !erase)
                        changed = true
                    }
                }
                .pointerInput(shapes) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        mask = (mask ?: Orbit.Mask.of(shapes, size.width / size.height.toFloat()))
                            .paint(change.position.x / size.width, change.position.y / size.height, 2.4f, !erase)
                        changed = true
                    }
                },
        ) {
            val shown = mask ?: Orbit.Mask.of(shapes, size.width / size.height)
            val w = size.width / Orbit.COLS
            val h = size.height / Orbit.ROWS
            for (row in 0 until Orbit.ROWS) for (col in 0 until Orbit.COLS) {
                if (shown.blockedAt((col + 0.5f) / Orbit.COLS, (row + 0.5f) / Orbit.ROWS)) {
                    drawRect(Color(0x73FF3B30), Offset(col * w, row * h), Size(w + 1, h + 1))
                }
            }
        }
        Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorButton(if (erase) "Erasing" else "Painting") { erase = !erase }
            EditorButton("Reset") { done("") }
            EditorButton("Cancel") { done(null) }
            EditorButton("Done") { done(if (changed) mask?.toText() else null) }
        }
    }
}

@Composable
internal fun EditorButton(text: String, onClick: () -> Unit) {
    val t = LocalLab.current
    // The theme's surface, so that it keeps its ruled edge where the theme has one.
    Box(t.surface(RoundedCornerShape(18.dp), t.sheet).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp)) {
        LabText(text)
    }
}

/** Where a hit entry is drawn, in screen pixels, for the launch animation and the menu. */
fun Orbit.Placement.bounds(density: Float): Rect =
    Rect((x - size / 2) * density, (y - size / 2) * density, (x + size / 2) * density, (y + size / 2) * density)
