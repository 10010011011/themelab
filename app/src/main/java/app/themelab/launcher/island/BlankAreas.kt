package app.themelab.launcher.island

/** A rectangle in screen pixels. */
data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/** The parts of a screen that nothing uses, as a few rectangles. Pure. */
object BlankAreas {
    private const val MAX = 12

    fun compute(screen: Area, used: List<Area>, minW: Int, minH: Int): List<Area> {
        val edges = (used.flatMap { listOf(it.top, it.bottom) } + screen.top + screen.bottom)
            .filter { it in screen.top..screen.bottom }.distinct().sorted()
        // Rectangles that may still grow downwards, by their left and right side.
        var open = LinkedHashMap<Pair<Int, Int>, Area>()
        val done = ArrayList<Area>()
        for (i in 0 until edges.size - 1) {
            val top = edges[i]
            val bottom = edges[i + 1]
            val free = ArrayList<Pair<Int, Int>>()
            var x = screen.left
            for (u in used.filter { it.top < bottom && it.bottom > top }.sortedBy { it.left }) {
                if (u.left > x) free += x to minOf(u.left, screen.right)
                x = maxOf(x, u.right)
            }
            if (x < screen.right) free += x to screen.right
            val next = LinkedHashMap<Pair<Int, Int>, Area>()
            for (f in free) {
                if (f.second <= f.first) continue
                next[f] = open.remove(f)?.copy(bottom = bottom) ?: Area(f.first, top, f.second, bottom)
            }
            done += open.values
            open = next
        }
        done += open.values
        return done.filter { it.width >= minW && it.height >= minH }.sortedByDescending { it.width.toLong() * it.height }.take(MAX)
    }
}
