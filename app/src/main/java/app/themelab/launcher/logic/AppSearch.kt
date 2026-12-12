package app.themelab.launcher.logic

/** Pure helpers for ordering and searching the app list. No Android dependencies, so they are unit tested. */
object AppSearch {

    fun <T> sorted(items: List<T>, label: (T) -> String): List<T> =
        items.sortedWith(Comparator<T> { a, b -> String.CASE_INSENSITIVE_ORDER.compare(label(a), label(b)) })

    /**
     * Ranks matches: label starts with the query, then a word of the label starts with it,
     * then the label contains it. Within a rank the incoming order is kept.
     * A blank query returns the list unchanged.
     */
    fun <T> filter(items: List<T>, query: String, label: (T) -> String): List<T> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return items
        val first = ArrayList<T>()
        val second = ArrayList<T>()
        val third = ArrayList<T>()
        for (item in items) {
            val l = label(item).lowercase()
            when {
                l.startsWith(q) -> first.add(item)
                l.split(' ', '-', '_', '.').any { it.startsWith(q) } -> second.add(item)
                l.contains(q) -> third.add(item)
            }
        }
        return first + second + third
    }
}
