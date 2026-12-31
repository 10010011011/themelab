package app.themelab.launcher.logic

import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** A rectangle in screen pixels. */
data class Area(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    fun has(x: Float, y: Float): Boolean = x in left..right && y in top..bottom

    companion object {
        val NONE = Area(0f, 0f, 0f, 0f)
    }
}

/** Where everything is on the screen while something is dragged. */
data class DragGeometry(
    val grid: Area,
    val dock: Area,
    val screenWidth: Float,
    /** Width of the strips at both sides that turn the page. */
    val edge: Float,
    /** Above this line sit the Remove and Uninstall targets. */
    val barBottom: Float,
    /** The open folder and how its icons are laid out; null when none is open. */
    val folder: FolderGeometry? = null,
)

data class FolderGeometry(val id: String, val panel: Area, val icons: Area, val cols: Int, val cellHeight: Float, val count: Int)

/** Turns a finger position into what is under it. Pure, so the whole drag can be tested without a screen. */
object DragMath {
    /** How close (in cells) the middle of an icon must come to the middle of another one to make a folder. */
    const val FOLDER_REACH = 0.30f

    /** The cell whose corner is closest to the corner of the dragged thing, kept inside the grid. */
    fun snap(left: Float, top: Float, cellW: Float, cellH: Float, spanX: Int, spanY: Int, grid: GridSpec): Pair<Int, Int> {
        val col = (left / cellW).roundToInt().coerceIn(0, (grid.cols - spanX).coerceAtLeast(0))
        val row = (top / cellH).roundToInt().coerceIn(0, (grid.rows - spanY).coerceAtLeast(0))
        return col to row
    }

    /** The app or folder that the middle of a dragged icon is over, if letting go there would put them together. */
    fun folderTarget(items: List<HomeItem>, page: Int, mover: HomeItem, cx: Float, cy: Float, cellW: Float, cellH: Float): HomeItem? =
        items.firstOrNull { t ->
            t.page == page && Folders.canJoin(mover, t) && run {
                val dx = (t.col + t.spanX / 2f) * cellW - cx
                val dy = (t.row + t.spanY / 2f) * cellH - cy
                hypot(dx, dy) <= min(cellW, cellH) * FOLDER_REACH * min(t.spanX, t.spanY)
            }
        }

    /** Where in a dock of [count] icons a new one goes when the finger is at [x]. */
    fun dockIndex(x: Float, dock: Area, count: Int): Int =
        floor((x - dock.left) / (dock.width / (count + 1))).toInt().coerceIn(0, count)

    fun dockTarget(dock: List<HomeItem>, area: Area, mover: HomeItem, x: Float): HomeItem? {
        if (dock.isEmpty()) return null
        val slot = area.width / dock.size
        val index = floor((x - area.left) / slot).toInt().coerceIn(0, dock.size - 1)
        val middle = area.left + (index + 0.5f) * slot
        return dock[index].takeIf { Folders.canJoin(mover, it) && kotlin.math.abs(x - middle) <= min(slot, area.height) * 0.22f }
    }

    /**
     * What is under the finger at ([x], [y]). [grabX] and [grabY] are where the finger holds the item, from its corner.
     * With [edges] off the side strips count as part of the grid, which is what a drop needs.
     */
    fun hover(
        g: DragGeometry,
        x: Float,
        y: Float,
        grabX: Float,
        grabY: Float,
        item: HomeItem,
        lifted: HomeState,
        page: Int,
        edges: Boolean = true,
    ): Hover {
        g.folder?.let { f ->
            if (!f.panel.has(x, y)) return Hover.Nowhere
            val cellW = f.icons.width / f.cols
            val col = floor((x - f.icons.left) / cellW).toInt().coerceIn(0, f.cols - 1)
            val row = floor((y - f.icons.top) / f.cellHeight).toInt().coerceAtLeast(0)
            return Hover.InFolder(f.id, (row * f.cols + col).coerceIn(0, (f.count - 1).coerceAtLeast(0)))
        }
        val grid = lifted.config.grid
        if (y < g.barBottom) {
            return if (item.kind == ItemKind.APP && x > g.screenWidth / 2f) Hover.Uninstall else Hover.Remove
        }
        val dock = lifted.dock.orEmpty()
        if (g.dock.height > 0f && y >= g.dock.top && HomeOps.canDock(item)) {
            dockTarget(dock, g.dock, item, x)?.let { return Hover.Folder(it.id) }
            return if (dock.size >= lifted.config.dockMax) Hover.Nowhere else Hover.Dock(dockIndex(x, g.dock, dock.size))
        }
        if (edges) {
            if (x < g.edge) return Hover.Edge(-1)
            if (x > g.screenWidth - g.edge) return Hover.Edge(1)
        }
        val cellW = g.grid.width / grid.cols
        val cellH = g.grid.height / grid.rows
        if (cellW <= 0f || cellH <= 0f) return Hover.Nowhere
        val left = x - grabX - g.grid.left
        val top = y - grabY - g.grid.top
        folderTarget(lifted.items, page, item, left + cellW * item.spanX / 2f, top + cellH * item.spanY / 2f, cellW, cellH)
            ?.let { return Hover.Folder(it.id) }
        val (col, row) = snap(left, top, cellW, cellH, item.spanX, item.spanY, grid)
        return Hover.Cell(page, col, row)
    }
}

/** What an Android widget says about its size, in pixels. 0 means it says nothing. */
data class WidgetSpec(
    val minW: Int,
    val minH: Int,
    val minResizeW: Int = 0,
    val minResizeH: Int = 0,
    val maxResizeW: Int = 0,
    val maxResizeH: Int = 0,
    val targetCols: Int = 0,
    val targetRows: Int = 0,
    val resizeX: Boolean = false,
    val resizeY: Boolean = false,
)

/** Turns widget sizes into cells of this grid. */
object WidgetSizing {
    /** A widget that is a hair wider than a cell should not take a second one. */
    private const val SLACK = 0.12f

    fun cells(px: Int, cell: Float): Int = if (px <= 0 || cell <= 0f) 1 else kotlin.math.ceil(px / cell - SLACK).toInt().coerceAtLeast(1)

    private fun first(target: Int, min: Int, cell: Float, limit: Int) = (if (target > 0) target else cells(min, cell)).coerceIn(1, limit)

    /** The size a widget starts with: what it asks for in cells, or what its minimum size needs. */
    fun initial(w: WidgetSpec, cellW: Float, cellH: Float, grid: GridSpec): Pair<Int, Int> {
        var rows = first(w.targetRows, w.minH, cellH, grid.rows)
        // On a fine grid a row is about half a usual cell, so the rows a widget asks for may not cover its least height.
        if (grid.rows > 8) rows = maxOf(rows, cells(w.minH, cellH).coerceAtMost(grid.rows))
        return first(w.targetCols, w.minW, cellW, grid.cols) to rows
    }

    private fun range(can: Boolean, start: Int, minPx: Int, minResize: Int, maxPx: Int, cell: Float, limit: Int): IntRange {
        if (!can) return start..start
        val low = cells(if (minResize in 1 until minPx || minPx <= 0) minResize else minPx, cell).coerceIn(1, limit)
        val high = if (maxPx > 0 && maxPx >= minPx) floor(maxPx / cell + SLACK).toInt().coerceIn(low, limit) else limit
        return low..high
    }

    /** How many columns and rows a widget may take. [startX] and [startY] are kept for a widget that cannot be resized. */
    fun columns(w: WidgetSpec, startX: Int, cellW: Float, grid: GridSpec): IntRange =
        range(w.resizeX, startX, w.minW, w.minResizeW, w.maxResizeW, cellW, grid.cols)

    fun rows(w: WidgetSpec, startY: Int, cellH: Float, grid: GridSpec): IntRange =
        range(w.resizeY, startY, w.minH, w.minResizeH, w.maxResizeH, cellH, grid.rows)
}
