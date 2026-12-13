package app.themelab.launcher.logic

/** Pure grid logic for the home screen. No Android dependencies, so it is unit tested. */
object HomeLayout {

    fun appId(component: String): String = "app:$component"

    fun fits(item: HomeItem, grid: GridSpec): Boolean =
        item.page >= 0 && item.col >= 0 && item.row >= 0 &&
            item.spanX >= 1 && item.spanY >= 1 &&
            item.col + item.spanX <= grid.cols && item.row + item.spanY <= grid.rows

    fun overlaps(a: HomeItem, b: HomeItem): Boolean =
        a.page == b.page &&
            a.col < b.col + b.spanX && b.col < a.col + a.spanX &&
            a.row < b.row + b.spanY && b.row < a.row + a.spanY

    fun pageCount(items: List<HomeItem>): Int = (items.maxOfOrNull { it.page } ?: 0) + 1

    /** First free slot for a span, scanning pages, then rows, then columns. May return a page past the last one. */
    fun findFree(items: List<HomeItem>, grid: GridSpec, spanX: Int, spanY: Int): Slot {
        val sx = spanX.coerceIn(1, grid.cols)
        val sy = spanY.coerceIn(1, grid.rows)
        var page = 0
        while (true) {
            for (row in 0..grid.rows - sy) {
                for (col in 0..grid.cols - sx) {
                    val probe = HomeItem("", ItemKind.APP, "", page, col, row, sx, sy)
                    if (items.none { overlaps(it, probe) }) return Slot(page, col, row)
                }
            }
            page++
        }
    }

    /** Adds an item at the first free slot. An id that is already present is ignored. */
    fun add(
        items: List<HomeItem>,
        grid: GridSpec,
        kind: ItemKind,
        ref: String,
        id: String,
        spanX: Int = 1,
        spanY: Int = 1,
    ): List<HomeItem> {
        if (items.any { it.id == id }) return items
        val sx = spanX.coerceIn(1, grid.cols)
        val sy = spanY.coerceIn(1, grid.rows)
        val slot = findFree(items, grid, sx, sy)
        return items + HomeItem(id, kind, ref, slot.page, slot.col, slot.row, sx, sy)
    }

    /**
     * Moves an item. A free target just moves it. A single 1x1 item on the target is swapped with a 1x1 mover.
     * Anything else (out of the grid, overlapping a widget) leaves the list unchanged.
     */
    fun move(items: List<HomeItem>, grid: GridSpec, id: String, page: Int, col: Int, row: Int): List<HomeItem> {
        val item = items.firstOrNull { it.id == id } ?: return items
        val target = item.copy(page = page, col = col, row = row)
        if (!fits(target, grid)) return items
        val hit = items.filter { it.id != id && overlaps(it, target) }
        return when {
            hit.isEmpty() -> items.map { if (it.id == id) target else it }
            hit.size == 1 && item.spanX == 1 && item.spanY == 1 && hit[0].spanX == 1 && hit[0].spanY == 1 -> {
                val other = hit[0]
                items.map {
                    when (it.id) {
                        id -> target
                        other.id -> other.copy(page = item.page, col = item.col, row = item.row)
                        else -> it
                    }
                }
            }
            else -> items
        }
    }

    fun remove(items: List<HomeItem>, id: String): List<HomeItem> = items.filter { it.id != id }

    /** Renumbers pages so that none is empty. */
    fun compactPages(items: List<HomeItem>): List<HomeItem> {
        val used = items.map { it.page }.distinct().sorted()
        val remap = used.withIndex().associate { (index, page) -> page to index }
        return items.map { it.copy(page = remap.getValue(it.page)) }
    }

    /** After a grid size change: clamps spans and moves items that no longer fit to the first free slot. */
    fun fitToGrid(items: List<HomeItem>, grid: GridSpec): List<HomeItem> {
        val placed = ArrayList<HomeItem>()
        val pending = ArrayList<HomeItem>()
        for (raw in items) {
            val item = raw.copy(
                spanX = raw.spanX.coerceIn(1, grid.cols),
                spanY = raw.spanY.coerceIn(1, grid.rows),
            )
            val ok = fits(item, grid) && placed.none { overlaps(it, item) }
            if (ok) placed.add(item) else pending.add(item)
        }
        for (item in pending) {
            val slot = findFree(placed, grid, item.spanX, item.spanY)
            placed.add(item.copy(page = slot.page, col = slot.col, row = slot.row))
        }
        return compactPages(placed)
    }

    /** For the "no drawer" style: every installed app has an icon on the home pages, stale app icons are dropped. */
    fun syncApps(items: List<HomeItem>, grid: GridSpec, installed: List<String>): List<HomeItem> {
        val installedSet = installed.toSet()
        var result = items.filter { it.kind != ItemKind.APP || it.ref in installedSet }
        val present = result.filter { it.kind == ItemKind.APP }.map { it.ref }.toSet()
        for (component in installed) {
            if (component !in present) result = add(result, grid, ItemKind.APP, component, appId(component))
        }
        return result
    }
}
