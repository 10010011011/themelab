package app.themelab.launcher.logic

/**
 * The home pages. An empty page stays where it is until the person removes it, unless "Remove empty pages" is on.
 * Pure, so every rule has a test.
 */
object Pages {

    /**
     * To be applied after anything that takes things off a page. With automatic removal off it only makes sure the
     * number of pages covers what is on them; with it on, empty pages are closed up.
     */
    fun tidy(state: HomeState): HomeState {
        if (!state.config.autoRemovePages) return state.copy(pages = state.pageCount)
        val items = HomeLayout.compactPages(state.items)
        // The main page stays with its icons; if it was emptied, the nearest page before it takes over.
        val main = state.items.map { it.page }.distinct().count { it <= state.mainPage } - 1
        return state.copy(items = items, pages = HomeLayout.pageCount(items), mainPage = main.coerceAtLeast(0))
    }

    fun isEmpty(state: HomeState, page: Int): Boolean = state.items.none { it.page == page }

    /** A new, empty page at the end. */
    fun add(state: HomeState): HomeState = state.copy(pages = state.pageCount + 1)

    /** Takes an empty page away; the ones after it move up. Null when it has something on it or is the only page. */
    fun remove(state: HomeState, page: Int): HomeState? {
        val count = state.pageCount
        if (count <= 1 || page !in 0 until count || !isEmpty(state, page)) return null
        val main = if (state.mainPage > page) state.mainPage - 1 else state.mainPage
        return state.copy(
            items = state.items.map { if (it.page > page) it.copy(page = it.page - 1) else it },
            pages = count - 1,
            mainPage = main.coerceIn(0, count - 2),
        )
    }

    /** Puts page [from] at position [to]; the pages between move over by one. */
    fun move(state: HomeState, from: Int, to: Int): HomeState {
        val count = state.pageCount
        if (from !in 0 until count || to !in 0 until count || from == to) return state
        val order = (0 until count).toMutableList()
        order.add(to, order.removeAt(from))
        // order[new] = old
        val newIndex = IntArray(count).also { map -> order.forEachIndexed { new, old -> map[old] = new } }
        val main = newIndex[state.mainPage.coerceIn(0, count - 1)]
        return state.copy(items = state.items.map { it.copy(page = newIndex[it.page]) }, pages = count, mainPage = main)
    }
}
