package app.themelab.launcher.logic

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * The Freefall theme's arrangement: icons packed close around the wallpaper's subject, tilted towards it and kept off
 * everything else that is marked, then morphing into ordinary pages as the finger swipes on. Pure; lengths are dp on
 * the whole screen.
 */
object Orbit {

    /** What to keep clear in the theme's picture: [aspect] is width over height, points are fractions of the picture. */
    data class Shapes(
        val aspect: Float,
        val focusX: Float,
        val focusY: Float,
        /** The subject, as x, y, x, y…; icons gather round it. */
        val hero: List<Float>,
        /** Anything else icons must not touch. */
        val walls: List<List<Float>> = emptyList(),
    )

    const val COLS = 48
    const val ROWS = 104

    /** Which parts of the screen are taken, on a grid of [COLS] by [ROWS]; [hero] is what icons gather round. */
    class Mask(private val blocked: BooleanArray, private val hero: BooleanArray = blocked) {

        /** [x] and [y] are fractions of the screen; anything outside it is free. */
        fun blockedAt(x: Float, y: Float): Boolean {
            if (x < 0f || x >= 1f || y < 0f || y >= 1f) return false
            return blocked[(y * ROWS).toInt() * COLS + (x * COLS).toInt()]
        }

        /** This mask with a disc of [radius] cells painted at [x], [y], or wiped when [on] is false. */
        fun paint(x: Float, y: Float, radius: Float, on: Boolean): Mask {
            val next = blocked.copyOf()
            val cx = x * COLS
            val cy = y * ROWS
            for (row in 0 until ROWS) for (col in 0 until COLS) {
                if (hypot(col + 0.5f - cx, row + 0.5f - cy) <= radius) next[row * COLS + col] = on
            }
            return Mask(next)
        }

        fun toText(): String = buildString {
            for (i in blocked.indices step 4) {
                var nibble = 0
                for (bit in 0 until 4) if (blocked[i + bit]) nibble = nibble or (1 shl bit)
                append(nibble.toString(16))
            }
        }

        /** Each cell's distance to the subject, in cells. */
        fun distances(): FloatArray {
            val d = FloatArray(COLS * ROWS) { if (hero[it]) 0f else Float.MAX_VALUE }
            fun relax(row: Int, col: Int, dr: Int, dc: Int, cost: Float) {
                val r = row + dr
                val c = col + dc
                if (r < 0 || r >= ROWS || c < 0 || c >= COLS) return
                val through = d[r * COLS + c] + cost
                if (through < d[row * COLS + col]) d[row * COLS + col] = through
            }
            for (row in 0 until ROWS) for (col in 0 until COLS) {
                relax(row, col, -1, 0, 1f); relax(row, col, 0, -1, 1f); relax(row, col, -1, -1, 1.41f); relax(row, col, -1, 1, 1.41f)
            }
            for (row in ROWS - 1 downTo 0) for (col in COLS - 1 downTo 0) {
                relax(row, col, 1, 0, 1f); relax(row, col, 0, 1, 1f); relax(row, col, 1, 1, 1.41f); relax(row, col, 1, -1, 1.41f)
            }
            return d
        }

        companion object {
            /** A painted mask back from [toText], or null when the text is not one. */
            fun fromText(text: String): Mask? {
                if (text.length != COLS * ROWS / 4) return null
                val cells = BooleanArray(COLS * ROWS)
                text.forEachIndexed { i, c ->
                    val nibble = c.digitToIntOrNull(16) ?: return null
                    for (bit in 0 until 4) cells[i * 4 + bit] = nibble and (1 shl bit) != 0
                }
                return Mask(cells)
            }

            /** The shapes as they fall on a screen of [screenAspect], the picture cropped to fill it from its middle. */
            fun of(shapes: Shapes, screenAspect: Float): Mask {
                val blocked = BooleanArray(COLS * ROWS)
                val hero = BooleanArray(COLS * ROWS)
                for (row in 0 until ROWS) for (col in 0 until COLS) {
                    val (x, y) = toPicture((col + 0.5f) / COLS, (row + 0.5f) / ROWS, shapes.aspect, screenAspect)
                    val i = row * COLS + col
                    hero[i] = inside(shapes.hero, x, y)
                    blocked[i] = hero[i] || shapes.walls.any { inside(it, x, y) }
                }
                return Mask(blocked, hero)
            }
        }
    }

    private fun toPicture(x: Float, y: Float, picture: Float, screen: Float): Pair<Float, Float> =
        if (screen < picture) (x * screen / picture + (1 - screen / picture) / 2) to y
        else x to (y * picture / screen + (1 - picture / screen) / 2)

    /** Where a point of the picture, as fractions, falls on the screen, as fractions. */
    fun toScreen(x: Float, y: Float, picture: Float, screen: Float): Pair<Float, Float> =
        if (screen < picture) ((x - (1 - screen / picture) / 2) * picture / screen) to y
        else x to ((y - (1 - picture / screen) / 2) * screen / picture)

    private fun inside(polygon: List<Float>, x: Float, y: Float): Boolean {
        var odd = false
        val n = polygon.size / 2
        for (i in 0 until n) {
            val ax = polygon[i * 2]
            val ay = polygon[i * 2 + 1]
            val bx = polygon[(i + 1) % n * 2]
            val by = polygon[(i + 1) % n * 2 + 1]
            if ((ay > y) != (by > y) && x < ax + (y - ay) / (by - ay) * (bx - ax)) odd = !odd
        }
        return odd
    }

    /** An icon's middle, and how far it is turned so that its foot points at the subject. */
    data class Spot(val x: Float, val y: Float, val turn: Float)

    data class Layout(val size: Float, val spots: List<Spot>)

    private const val GAP = 1.3f

    /**
     * Places [count] icons on a screen of [width] by [height], nothing nearer the top than [top] or the bottom than
     * [bottom]. Icons are as large as lets them all fit; the first ones sit closest to the subject.
     */
    fun arrange(
        count: Int, width: Float, height: Float, top: Float, bottom: Float, mask: Mask, focusX: Float, focusY: Float,
        largest: Int = 58, smallest: Int = 28,
    ): Layout {
        if (count <= 0 || width <= 0f || height <= 0f) return Layout(largest.toFloat(), emptyList())
        val distance = mask.distances()
        fun pack(size: Float) = pack(count, size, width, height, top, bottom, mask, distance, focusX * width, focusY * height)
        var low = smallest / 2
        var high = largest / 2
        var best: Layout? = null
        while (low <= high) {
            val mid = (low + high) / 2
            val spots = pack(mid * 2f)
            if (spots.size >= count) {
                best = Layout(mid * 2f, spots)
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return best ?: Layout(smallest.toFloat(), pack(smallest.toFloat()))
    }

    private class Candidate(val x: Float, val y: Float, val near: Float, val angle: Float)

    private fun pack(
        count: Int, size: Float, width: Float, height: Float, top: Float, bottom: Float, mask: Mask, distance: FloatArray,
        fx: Float, fy: Float,
    ): List<Spot> {
        val half = size / 2
        val step = size / 6
        fun free(x: Float, y: Float) = !mask.blockedAt(x / width, y / height)
        fun clear(x: Float, y: Float): Boolean {
            if (!free(x, y)) return false
            val r = size * 0.54f
            val d = r * 0.71f
            if (!free(x - r, y) || !free(x + r, y) || !free(x, y - r) || !free(x, y + r)) return false
            if (!free(x - d, y - d) || !free(x + d, y - d) || !free(x - d, y + d) || !free(x + d, y + d)) return false
            // The name hangs on the subject's side of the icon.
            val away = hypot(fx - x, fy - y).coerceAtLeast(1f)
            return free(x + (fx - x) / away * size * 0.8f, y + (fy - y) / away * size * 0.8f)
        }
        val candidates = ArrayList<Candidate>()
        var y = top + half
        while (y <= height - bottom - half) {
            var x = half + 2
            while (x <= width - half - 2) {
                if (clear(x, y)) {
                    val col = (x / width * COLS).toInt().coerceIn(0, COLS - 1)
                    val row = (y / height * ROWS).toInt().coerceIn(0, ROWS - 1)
                    candidates.add(Candidate(x, y, distance[row * COLS + col], atan2(y - fy, x - fx)))
                }
                x += step
            }
            y += step
        }
        candidates.sortWith(compareBy<Candidate> { it.near }.thenBy { it.angle })

        val gap = size * GAP
        val taken = HashMap<Long, MutableList<Spot>>()
        fun key(cx: Int, cy: Int) = cx.toLong() shl 32 or (cy.toLong() and 0xFFFFFFFF)
        val spots = ArrayList<Spot>(count)
        for (c in candidates) {
            if (spots.size >= count) break
            val cx = (c.x / gap).toInt()
            val cy = (c.y / gap).toInt()
            var crowded = false
            for (i in -1..1) for (j in -1..1) {
                if (taken[key(cx + i, cy + j)]?.any { hypot(it.x - c.x, it.y - c.y) < gap } == true) crowded = true
            }
            if (crowded) continue
            var turn = (atan2(fy - c.y, fx - c.x) * 180 / PI).toFloat() - 90
            if (turn < -180) turn += 360
            val spot = Spot(c.x, c.y, turn)
            spots.add(spot)
            taken.getOrPut(key(cx, cy)) { mutableListOf() }.add(spot)
        }
        return spots
    }

    /** The ordinary pages after the arrangement. */
    data class Grid(val cols: Int, val rows: Int, val cellWidth: Float, val cellHeight: Float, val top: Float, val icon: Float) {
        val perPage get() = cols * rows
        fun pages(count: Int): Int = (count + perPage - 1) / perPage

        companion object {
            fun fit(width: Float, height: Float, top: Float, bottom: Float): Grid {
                val rows = ((height - top - bottom) / 108f).toInt().coerceIn(1, 7)
                return Grid(4, rows, width / 4, (height - top - bottom) / rows, top, 54f)
            }
        }
    }

    data class Placement(val x: Float, val y: Float, val size: Float, val turn: Float)

    /**
     * Where icon [i] is when the pager stands at [scroll] and the arrangement is page [first]: off to the right on
     * the widget pages, round the subject on [first], in its grid place beyond. Null when it is not on the screen.
     */
    fun place(i: Int, scroll: Float, first: Int, layout: Layout, grid: Grid, width: Float): Placement? {
        val enter = (scroll - (first - 1)).coerceIn(0f, 1f)
        if (enter <= 0f) return null
        val t = (scroll - first).coerceIn(0f, 1f)
        val morph = t * t * (3 - 2 * t)
        val spot = layout.spots.getOrNull(i) ?: Spot(width + grid.icon, grid.top, 0f)
        val page = i / grid.perPage
        val gridX = grid.cellWidth * (i % grid.cols + 0.5f) + (first + 1 + page - maxOf(scroll, first + 1f)) * width
        val gridY = grid.top + grid.cellHeight * (i % grid.perPage / grid.cols + 0.5f)
        val x = spot.x + (1 - enter) * width * (1 + (i % 11) * 0.08f)
        val size = layout.size + (grid.icon - layout.size) * morph
        val px = x + (gridX - x) * morph
        // Past this even a tilted icon is wholly off the screen.
        if (px < -size * 0.75f || px > width + size * 0.75f) return null
        return Placement(px, spot.y + (gridY - spot.y) * morph, size, spot.turn * (1 - morph))
    }

    /** Everything that belongs in the arrangement: the dock first, then the home pages in reading order. */
    fun order(dock: List<HomeItem>, items: List<HomeItem>): List<HomeItem> =
        (dock + items.sortedWith(compareBy({ it.page }, { it.row }, { it.col })))
            .filter { it.kind == ItemKind.APP || it.kind == ItemKind.SHORTCUT || it.kind == ItemKind.FOLDER }

    /** The pages before the arrangement: one for each page with a widget, and at least one. */
    fun widgetPages(items: List<HomeItem>): Int =
        (items.filter { it.kind == ItemKind.WIDGET || it.kind == ItemKind.APPWIDGET }.maxOfOrNull { it.page } ?: 0) + 1

    /** Moves the icons off the first page, so that the theme's widgets have it to themselves. */
    fun clearFirstPage(items: List<HomeItem>): List<HomeItem> {
        fun icon(item: HomeItem) = item.kind == ItemKind.APP || item.kind == ItemKind.SHORTCUT || item.kind == ItemKind.FOLDER
        if (items.none { icon(it) && it.page == 0 }) return items
        return items.map { if (icon(it)) it.copy(page = it.page + 1) else it }
    }
}
