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

    /** First free slot for a span, scanning pages from [fromPage], then rows, then columns. May return a page past the last one. */
    fun findFree(items: List<HomeItem>, grid: GridSpec, spanX: Int, spanY: Int, fromPage: Int = 0): Slot {
        val sx = spanX.coerceIn(1, grid.cols)
        val sy = spanY.coerceIn(1, grid.rows)
        var page = fromPage.coerceAtLeast(0)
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

    /** The free slot on [page] that is closest to ([col], [row]), or null when the span fits nowhere on that page. */
    fun nearestFree(items: List<HomeItem>, grid: GridSpec, page: Int, spanX: Int, spanY: Int, col: Int, row: Int): Slot? {
        var best: Slot? = null
        var bestCost = Int.MAX_VALUE
        for (r in 0..grid.rows - spanY) {
            for (c in 0..grid.cols - spanX) {
                val cost = (r - row) * (r - row) + (c - col) * (c - col)
                if (cost >= bestCost) continue
                val probe = HomeItem("", ItemKind.APP, "", page, c, r, spanX, spanY)
                if (items.none { overlaps(it, probe) }) {
                    best = Slot(page, c, r)
                    bestCost = cost
                }
            }
        }
        return best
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
    ): List<HomeItem> = addItem(items, grid, HomeItem(id, kind, ref, 0, 0, 0, spanX, spanY))

    /** Adds [item] at the first free slot from [fromPage] on. An id that is already present is ignored. */
    fun addItem(items: List<HomeItem>, grid: GridSpec, item: HomeItem, fromPage: Int = 0): List<HomeItem> {
        if (items.any { it.id == item.id }) return items
        val sx = item.spanX.coerceIn(1, grid.cols)
        val sy = item.spanY.coerceIn(1, grid.rows)
        val slot = findFree(items, grid, sx, sy, fromPage)
        return items + item.copy(page = slot.page, col = slot.col, row = slot.row, spanX = sx, spanY = sy)
    }

    /**
     * Puts [mover] on a target and makes room for it: whatever is in the way moves to the closest free cells of the
     * page. On a full page it goes back to the page the mover came from, into the space the mover left.
     * [mover] may be new or already in [items]. Null when there is no room, and then nothing should change.
     */
    fun place(items: List<HomeItem>, grid: GridSpec, mover: HomeItem, page: Int, col: Int, row: Int): List<HomeItem>? {
        val target = mover.copy(page = page, col = col, row = row)
        if (!fits(target, grid)) return null
        val origin = items.firstOrNull { it.id == mover.id }
        val (inTheWay, clear) = items.filter { it.id != mover.id }.partition { overlaps(it, target) }
        val settled = ArrayList(clear).apply { add(target) }
        val moved = HashMap<String, HomeItem>()
        // Big things first: they are the hardest to fit.
        for (item in inTheWay.sortedByDescending { it.spanX * it.spanY }) {
            val slot = nearestFree(settled, grid, page, item.spanX, item.spanY, item.col, item.row)
                ?: origin?.takeIf { it.page != page }
                    ?.let { nearestFree(settled, grid, it.page, item.spanX, item.spanY, it.col, it.row) }
                ?: return null
            val next = item.copy(page = slot.page, col = slot.col, row = slot.row)
            settled += next
            moved[item.id] = next
        }
        val result = items.map { if (it.id == mover.id) target else moved[it.id] ?: it }
        return if (origin == null) result + target else result
    }

    /** Gives an item a new size (and corner), pushing its neighbours aside. Null when there is no room. */
    fun resize(items: List<HomeItem>, grid: GridSpec, id: String, col: Int, row: Int, spanX: Int, spanY: Int): List<HomeItem>? {
        val item = items.firstOrNull { it.id == id } ?: return null
        return place(items, grid, item.copy(spanX = spanX, spanY = spanY), item.page, col, row)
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

    /**
     * After a grid size change: clamps spans and moves items that no longer fit to the first free slot.
     * With [compact] off, pages that end up empty keep their numbers (see [Pages.tidy]).
     */
    fun fitToGrid(items: List<HomeItem>, grid: GridSpec, compact: Boolean = true): List<HomeItem> {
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
        return if (compact) compactPages(placed) else placed
    }

    /**
     * For the "no drawer" style: every installed app has an icon on the home pages, stale app icons are dropped.
     * Apps in folders and those in [elsewhere] (the dock, hidden apps) already have a place and get no second icon.
     */
    fun syncApps(
        items: List<HomeItem>,
        grid: GridSpec,
        installed: List<String>,
        elsewhere: Set<String> = emptySet(),
    ): List<HomeItem> {
        val installedSet = installed.toSet()
        var result = items.filter { it.kind != ItemKind.APP || it.ref in installedSet }
        val present = result.flatMap { if (it.kind == ItemKind.APP) listOf(it.ref) else it.children }.toSet() + elsewhere
        for (component in installed) {
            if (component !in present) result = add(result, grid, ItemKind.APP, component, appId(component))
        }
        return result
    }
}
