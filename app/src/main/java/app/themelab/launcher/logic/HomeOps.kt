package app.themelab.launcher.logic

/** Where a dragged thing came from. */
sealed interface DragOrigin {
    data object Grid : DragOrigin
    data object Dock : DragOrigin
    data class Folder(val folderId: String) : DragOrigin

    /** From the drawer, the widget picker or a shortcut menu: it has no place on the home screen yet. */
    data object Outside : DragOrigin
}

/** What is under the finger during a drag. */
sealed interface Hover {
    data object Nowhere : Hover
    data class Cell(val page: Int, val col: Int, val row: Int) : Hover

    /** Over the middle of an app or a folder: letting go puts both together. */
    data class Folder(val targetId: String) : Hover
    data class Dock(val index: Int) : Hover

    /** A slot inside the folder that is open. */
    data class InFolder(val folderId: String, val index: Int) : Hover

    /** At the left (-1) or right (1) edge: holding there turns the page. */
    data class Edge(val direction: Int) : Hover
    data object Remove : Hover
    data object Uninstall : Hover
}

/** Folders on the home screen and in the dock. A folder never holds fewer than two apps: it turns back into an icon. */
object Folders {

    /** An id for an app icon that no other item has. The same app may sit on the home screen more than once. */
    fun freshAppId(state: HomeState, key: String): String {
        val taken = (state.items + state.dock.orEmpty()).map { it.id }.toSet()
        val base = HomeLayout.appId(key)
        if (base !in taken) return base
        return generateSequence(2) { it + 1 }.map { "$base#$it" }.first { it !in taken }
    }

    fun canJoin(mover: HomeItem, target: HomeItem): Boolean =
        mover.kind == ItemKind.APP && mover.id != target.id &&
            (target.kind == ItemKind.FOLDER || target.kind == ItemKind.APP && target.ref != mover.ref)

    /** Two apps become a folder in the place of the target; a folder takes the app in. Null when they do not go together. */
    fun join(state: HomeState, item: HomeItem, targetId: String, newId: String, title: String): HomeState? {
        val target = state.find(targetId) ?: return null
        if (!canJoin(item, target)) return null
        val merged = if (target.kind == ItemKind.FOLDER) {
            target.copy(children = (target.children + item.ref).distinct())
        } else {
            target.copy(id = newId, kind = ItemKind.FOLDER, ref = title, children = listOf(target.ref, item.ref))
        }
        return replace(state, targetId) { merged }
    }

    /** Takes one app out of a folder. */
    fun take(state: HomeState, folderId: String, key: String): HomeState = replace(state, folderId) { shrink(state, it, it.children - key) }

    fun rename(state: HomeState, folderId: String, title: String): HomeState = replace(state, folderId) { it.copy(ref = title.trim()) }

    /** Moves an app to another place in its folder. */
    fun reorder(state: HomeState, folderId: String, key: String, index: Int): HomeState = replace(state, folderId) { f ->
        if (key !in f.children) return@replace f
        val rest = (f.children - key).toMutableList()
        rest.add(index.coerceIn(0, rest.size), key)
        f.copy(children = rest)
    }

    /** Spreads the apps of a folder out over the home screen again, starting where the folder was. */
    fun ungroup(state: HomeState, folderId: String): HomeState {
        val folder = state.find(folderId) ?: return state
        var next = replace(state, folderId) { null }
        for (key in folder.children) {
            val icon = HomeItem(freshAppId(next, key), ItemKind.APP, key, 0, 0, 0)
            val spot = HomeLayout.nearestFree(next.items, next.config.grid, folder.page, 1, 1, folder.col, folder.row)
            next = if (spot != null) {
                next.copy(items = next.items + icon.copy(page = spot.page, col = spot.col, row = spot.row))
            } else {
                next.copy(items = HomeLayout.addItem(next.items, next.config.grid, icon, folder.page))
            }
        }
        return next
    }

    /** [folder] with only [children] left in it: an icon when one is left, nothing when none is. */
    fun shrink(state: HomeState, folder: HomeItem, children: List<String>): HomeItem? = when (children.size) {
        0 -> null
        1 -> folder.copy(
            id = freshAppId(state, children[0]), kind = ItemKind.APP, ref = children[0], children = emptyList(), spanX = 1, spanY = 1,
        )
        else -> folder.copy(children = children)
    }

    private fun replace(state: HomeState, id: String, change: (HomeItem) -> HomeItem?): HomeState {
        fun List<HomeItem>.swapped() = mapNotNull { if (it.id == id) change(it) else it }
        return state.copy(items = state.items.swapped(), dock = state.dock?.swapped())
    }

    /** A first name for a folder of two apps, from the category Android has for both. */
    fun suggestTitle(categoryA: Int, categoryB: Int): String {
        if (categoryA != categoryB) return "Folder"
        return when (categoryA) {
            0 -> "Games"
            1 -> "Music"
            2 -> "Video"
            3 -> "Photos"
            4 -> "Social"
            5 -> "News"
            6 -> "Travel"
            7 -> "Work"
            else -> "Folder"
        }
    }
}

/** What a drop does to the whole home screen. Pure, so every way of letting go has a test. */
object HomeOps {

    fun canDock(item: HomeItem): Boolean =
        item.kind == ItemKind.APP || item.kind == ItemKind.FOLDER || item.kind == ItemKind.SHORTCUT

    /** The state without the dragged thing: what the home screen looks like while it is in the air. */
    fun lift(state: HomeState, origin: DragOrigin, item: HomeItem): HomeState = when (origin) {
        DragOrigin.Grid -> state.copy(items = HomeLayout.remove(state.items, item.id))
        DragOrigin.Dock -> state.copy(dock = state.dock?.filter { it.id != item.id })
        is DragOrigin.Folder -> Folders.take(state, origin.folderId, item.ref)
        DragOrigin.Outside -> state
    }

    /** The id the thing has once it has landed. */
    fun landingId(state: HomeState, origin: DragOrigin, item: HomeItem): String = when {
        origin == DragOrigin.Grid || origin == DragOrigin.Dock -> item.id
        item.kind == ItemKind.APP -> Folders.freshAppId(lift(state, origin, item), item.ref)
        else -> item.id
    }

    /**
     * The home screen after [item] is let go over [hover], or null when it cannot land there.
     * Page numbers stay as they are; call [HomeLayout.compactPages] when the drop is final.
     */
    fun drop(state: HomeState, origin: DragOrigin, item: HomeItem, hover: Hover, newFolderId: String, title: String): HomeState? {
        val grid = state.config.grid
        val landing = item.copy(id = landingId(state, origin, item))
        return when (hover) {
            is Hover.Cell -> {
                // Within the grid the mover stays in the list, so a full page can swap with the place it left.
                val base = if (origin == DragOrigin.Grid) state else lift(state, origin, item)
                HomeLayout.place(base.items, grid, landing, hover.page, hover.col, hover.row)?.let {
                    val unremoved = if (origin == DragOrigin.Outside && item.kind == ItemKind.APP) base.removedFromHome - item.ref else base.removedFromHome
                    base.copy(items = it, removedFromHome = unremoved)
                }
            }
            is Hover.Folder -> Folders.join(lift(state, origin, item), landing, hover.targetId, newFolderId, title)?.let {
                if (origin == DragOrigin.Outside && item.kind == ItemKind.APP) it.copy(removedFromHome = it.removedFromHome - item.ref) else it
            }
            is Hover.InFolder -> when {
                origin == DragOrigin.Folder(hover.folderId) -> Folders.reorder(state, hover.folderId, item.ref, hover.index)
                else -> null
            }
            is Hover.Dock -> {
                val base = lift(state, origin, item)
                val dock = base.dock.orEmpty()
                if (!canDock(item) || dock.size >= state.config.dockMax) return null
                val docked = landing.copy(page = 0, col = 0, row = 0, spanX = 1, spanY = 1)
                val unremoved = if (origin == DragOrigin.Outside && item.kind == ItemKind.APP) base.removedFromHome - item.ref else base.removedFromHome
                base.copy(dock = dock.toMutableList().apply { add(hover.index.coerceIn(0, size), docked) }, removedFromHome = unremoved)
            }
            Hover.Remove -> {
                val lifted = lift(state, origin, item)
                val keys = if (origin == DragOrigin.Outside) emptySet() else removedKeys(item)
                if (keys.isEmpty()) lifted else lifted.copy(removedFromHome = lifted.removedFromHome + keys)
            }
            Hover.Uninstall, Hover.Nowhere, is Hover.Edge -> null
        }
    }

    private fun removedKeys(item: HomeItem): Set<String> = when (item.kind) {
        ItemKind.APP -> setOf(item.ref)
        ItemKind.FOLDER -> item.children.toSet()
        else -> emptySet()
    }

    /** True when a drop moves something else than the dragged item. */
    fun pushesOthers(before: HomeState, after: HomeState, landingId: String): Boolean {
        val old = before.items.associateBy { it.id }
        return after.items.any { it.id != landingId && old[it.id].let { o -> o != null && o != it } }
    }

    fun remove(state: HomeState, id: String): HomeState {
        val target = state.find(id)
        val keys = target?.let(::removedKeys).orEmpty()
        return Pages.tidy(
            state.copy(
                items = HomeLayout.remove(state.items, id),
                dock = state.dock?.filter { it.id != id },
                removedFromHome = if (keys.isEmpty()) state.removedFromHome else state.removedFromHome + keys,
            ),
        )
    }
}

/** Keeps the layout in step with the installed apps, without losing an icon to a hiccup such as an app being updated. */
object Reconcile {
    fun pkgOf(key: String): String = key.substringBefore('/')

    /** The profile part of an app key: empty for the owner, a serial number for a work profile. */
    fun userOf(key: String): String = key.substringAfterLast('@', "")

    /**
     * [installed] lists every app that can be started. [stillThere] says whether an app that is missing from it is
     * installed all the same (being updated, on storage that is not ready, in a paused work profile): its icons stay.
     * It is asked with the whole app key, because the same app may be gone for the owner and present in a profile.
     * An app that renamed its start screen keeps its icon too.
     */
    fun apps(state: HomeState, installed: List<String>, stillThere: (String) -> Boolean): HomeState {
        val known = installed.toSet()
        val byPackage = installed.groupBy { pkgOf(it) to userOf(it) }
        fun resolve(key: String): String? = when {
            key in known -> key
            else -> byPackage[pkgOf(key) to userOf(key)]?.firstOrNull() ?: key.takeIf { stillThere(key) }
        }

        fun clean(list: List<HomeItem>): List<HomeItem> = list.mapNotNull { item ->
            when (item.kind) {
                ItemKind.APP -> resolve(item.ref)?.let { if (it == item.ref) item else item.copy(id = HomeLayout.appId(it), ref = it) }
                ItemKind.FOLDER -> {
                    val left = item.children.mapNotNull { resolve(it) }.distinct()
                    if (left == item.children) item else Folders.shrink(state, item, left)
                }
                ItemKind.SHORTCUT -> item.takeIf { i ->
                    val pkg = ShortcutRef.decode(i.ref)?.pkg
                    pkg != null && (installed.any { pkgOf(it) == pkg } || stillThere(pkg))
                }
                else -> item
            }
        }.distinctBy { it.id }
        val keptRemoved = if (state.removedFromHome.isEmpty()) emptySet() else state.removedFromHome.mapNotNullTo(LinkedHashSet()) { resolve(it) }
        return state.copy(items = clean(state.items), dock = state.dock?.let { clean(it) }, removedFromHome = keptRemoved)
    }
}
