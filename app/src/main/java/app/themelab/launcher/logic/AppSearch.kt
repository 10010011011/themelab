package app.themelab.launcher.logic

import java.text.Normalizer

/** Pure helpers for ordering and searching the app list. No Android dependencies, so they are unit tested. */
object AppSearch {
    private val MARKS = Regex("\\p{Mn}+")

    /** Lower case without accents, so "pokemon" finds "Pokémon". */
    fun fold(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

    fun <T> sorted(items: List<T>, label: (T) -> String): List<T> =
        items.sortedWith(Comparator<T> { a, b -> String.CASE_INSENSITIVE_ORDER.compare(label(a), label(b)) })

    /**
     * Ranks matches: label starts with the query, then a word of the label starts with it,
     * then the label contains it, then the first letters of its words spell it ("gm" finds Google Maps).
     * Within a rank the incoming order is kept. A blank query returns the list unchanged.
     */
    fun <T> filter(items: List<T>, query: String, label: (T) -> String): List<T> {
        val q = fold(query.trim())
        if (q.isEmpty()) return items
        val ranks = List(4) { ArrayList<T>() }
        for (item in items) {
            val l = fold(label(item))
            val words = l.split(' ', '-', '_', '.').filter { it.isNotEmpty() }
            when {
                l.startsWith(q) -> ranks[0].add(item)
                words.any { it.startsWith(q) } -> ranks[1].add(item)
                l.contains(q) -> ranks[2].add(item)
                q.length > 1 && words.size > 1 && words.joinToString("") { it.take(1) }.startsWith(q) -> ranks[3].add(item)
            }
        }
        return ranks.flatten()
    }

    /** The letter an app is filed under: A to Z, or # for anything else. */
    fun letter(label: String): Char = fold(label.trim()).firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: '#'

    /** The letters of a sorted list with the position each one starts at, for the fast scroller. */
    fun <T> letters(items: List<T>, label: (T) -> String): List<Pair<Char, Int>> {
        val out = LinkedHashMap<Char, Int>()
        items.forEachIndexed { i, item -> out.putIfAbsent(letter(label(item)), i) }
        return out.toList()
    }
}
