package app.themelab.launcher.logic

/** Where the icons are on the screen, for picking them with a finger. */
data class PickGeometry(val grid: Area, val cellW: Float, val cellH: Float, val dock: Area, val page: Int, val showDock: Boolean)

/**
 * Selecting several icons at once and doing one thing with all of them. Things that are not selected never move.
 */
object Selection {
    /** How much of an icon's place, from each side, a box must reach into before the icon counts as picked. */
    private const val INSET = 0.22f

    /** Icons and folders. Widgets are moved one at a time. */
    fun selectable(item: HomeItem): Boolean =
        item.kind == ItemKind.APP || item.kind == ItemKind.SHORTCUT || item.kind == ItemKind.FOLDER

    /** Where each selectable thing on the screen is. */
    private fun places(state: HomeState, g: PickGeometry): List<Pair<HomeItem, Area>> {
        val grid = state.items.filter { it.page == g.page && selectable(it) }.map {
            it to Area(
                g.grid.left + it.col * g.cellW, g.grid.top + it.row * g.cellH,
                g.grid.left + (it.col + it.spanX) * g.cellW, g.grid.top + (it.row + it.spanY) * g.cellH,
            )
        }
        val dock = if (g.showDock) state.dock.orEmpty() else emptyList()
        val w = if (dock.isEmpty()) 0f else g.dock.width / dock.size
        return grid + dock.mapIndexed { i, it -> it to Area(g.dock.left + i * w, g.dock.top, g.dock.left + (i + 1) * w, g.dock.bottom) }
    }

    /** The thing under the finger, or null. */
    fun at(state: HomeState, g: PickGeometry, x: Float, y: Float): String? =
        places(state, g).firstOrNull { it.second.has(x, y) }?.first?.id

    /** Everything a box drawn from one corner to the other touches. */
    fun within(state: HomeState, g: PickGeometry, x0: Float, y0: Float, x1: Float, y1: Float): Set<String> {
        val box = Area(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1))
        return places(state, g).filter { (_, a) ->
            val dx = a.width * INSET
            val dy = a.height * INSET
            box.left < a.right - dx && box.right > a.left + dx && box.top < a.bottom - dy && box.bottom > a.top + dy
        }.map { it.first.id }.toSet()
    }

    /** The selected things in reading order: pages, rows, columns, then the dock. */
    fun ordered(state: HomeState, ids: Set<String>): List<HomeItem> =
        state.items.filter { it.id in ids }.sortedWith(compareBy({ it.page }, { it.row }, { it.col })) +
            state.dock.orEmpty().filter { it.id in ids }

    /**
     * Moves the selection to [page] so that [anchorId] lands on ([col], [row]). When all of it comes from one page
     * and the shape fits there, the shape is kept. Otherwise it fills the free cells from that spot on, in reading
     * order, and goes on to the next pages when a page is full. Null when there is nothing to move.
     */
    fun move(state: HomeState, ids: Set<String>, anchorId: String?, page: Int, col: Int, row: Int): HomeState? {
        val picked = ordered(state, ids)
        if (picked.isEmpty() || page < 0) return null
        val grid = state.config.grid
        val rest = state.items.filter { it.id !in ids }
        val dock = state.dock?.filter { it.id !in ids }
        val anchor = picked.firstOrNull { it.id == anchorId } ?: picked.first()

        val fromOnePage = picked.all { p -> state.items.any { it.id == p.id } && p.page == anchor.page }
        if (fromOnePage) {
            val minC = picked.minOf { it.col - anchor.col }
            val maxC = picked.maxOf { it.col - anchor.col + it.spanX }
            val minR = picked.minOf { it.row - anchor.row }
            val maxR = picked.maxOf { it.row - anchor.row + it.spanY }
            if (maxC - minC <= grid.cols && maxR - minR <= grid.rows) {
                val c = col.coerceIn(-minC, grid.cols - maxC)
                val r = row.coerceIn(-minR, grid.rows - maxR)
                val moved = picked.map { it.copy(page = page, col = c + it.col - anchor.col, row = r + it.row - anchor.row) }
                if (moved.none { m -> rest.any { HomeLayout.overlaps(it, m) } }) {
                    return Pages.tidy(state.copy(items = rest + moved, dock = dock, pages = maxOf(state.pageCount, page + 1)))
                }
            }
        }

        val placed = ArrayList(rest)
        var p = page
        var start = row.coerceIn(0, grid.rows - 1) * grid.cols + col.coerceIn(0, grid.cols - 1)
        for (item in picked) {
            val sx = item.spanX.coerceIn(1, grid.cols)
            val sy = item.spanY.coerceIn(1, grid.rows)
            while (true) {
                val cells = (0 until grid.rows * grid.cols).sortedBy { if (it >= start) it - start else grid.rows * grid.cols + it }
                val free = cells.firstOrNull { i ->
                    val probe = item.copy(page = p, col = i % grid.cols, row = i / grid.cols, spanX = sx, spanY = sy)
                    HomeLayout.fits(probe, grid) && placed.none { HomeLayout.overlaps(it, probe) }
                }
                if (free != null) {
                    placed += item.copy(page = p, col = free % grid.cols, row = free / grid.cols, spanX = sx, spanY = sy)
                    break
                }
                p++
                start = 0
            }
        }
        return Pages.tidy(state.copy(items = placed, dock = dock, pages = maxOf(state.pageCount, p + 1)))
    }

    /** Into the dock at [index]. Null when something cannot be docked or there is not enough room. */
    fun toDock(state: HomeState, ids: Set<String>, index: Int): HomeState? {
        val picked = ordered(state, ids)
        val dock = state.dock.orEmpty().filter { it.id !in ids }
        if (picked.isEmpty() || !picked.all { HomeOps.canDock(it) } || dock.size + picked.size > state.config.dockMax) return null
        val docked = picked.map { it.copy(page = 0, col = 0, row = 0, spanX = 1, spanY = 1) }
        val next = dock.toMutableList().apply { addAll(index.coerceIn(0, size), docked) }
        return Pages.tidy(state.copy(items = state.items.filter { it.id !in ids }, dock = next))
    }

    /** All apps of the selection (and of selected folders) in one new folder, where the first of them was. */
    fun toFolder(state: HomeState, ids: Set<String>, newId: String, title: String): HomeState? {
        val picked = ordered(state, ids).filter { it.kind == ItemKind.APP || it.kind == ItemKind.FOLDER }
        val keys = picked.flatMap { if (it.kind == ItemKind.FOLDER) it.children else listOf(it.ref) }.distinct()
        if (keys.size < 2) return null
        val first = picked.first()
        val used = picked.map { it.id }.toSet()
        val items = state.items.filter { it.id !in used }
        val dock = state.dock?.filter { it.id !in used }
        var folder = HomeItem(newId, ItemKind.FOLDER, title, first.page, first.col, first.row, children = keys)
        val wasOnGrid = state.items.any { it.id == first.id }
        if (!wasOnGrid) {
            val index = state.dock.orEmpty().indexOfFirst { it.id == first.id }.coerceAtLeast(0)
            val next = dock.orEmpty().toMutableList().apply { add(index.coerceAtMost(size), folder.copy(page = 0, col = 0, row = 0)) }
            return Pages.tidy(state.copy(items = items, dock = next))
        }
        if (items.any { HomeLayout.overlaps(it, folder) }) {
            val spot = HomeLayout.findFree(items, state.config.grid, 1, 1, first.page)
            folder = folder.copy(page = spot.page, col = spot.col, row = spot.row)
        }
        return Pages.tidy(state.copy(items = items + folder, dock = dock))
    }

    /** Takes the selection off the home screen. The apps stay installed. */
    fun remove(state: HomeState, ids: Set<String>): HomeState =
        Pages.tidy(state.copy(items = state.items.filter { it.id !in ids }, dock = state.dock?.filter { it.id !in ids }))
}
