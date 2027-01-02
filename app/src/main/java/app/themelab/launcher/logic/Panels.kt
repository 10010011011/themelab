package app.themelab.launcher.logic

import kotlin.random.Random

/** What makes the Manga theme turn to another page of panels. */
enum class PanelTrigger(val id: String, val label: String) {
    RETURN("return", "Coming back"),
    TOUCH("touch", "Every touch"),
    SWIPE("swipe", "Every swipe"),
    TIMER("timer", "On a timer");

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: RETURN
    }
}

/** How the next page arrives. */
enum class PanelFlip(val id: String, val label: String) {
    PAGE("page", "Page turn"),
    FADE("fade", "Quick fade"),
    NONE("none", "None");

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: PAGE
    }
}

/** Deals page numbers like a shuffled deck: every page is seen before any comes round again, never twice running. */
class PanelDeck(private val random: Random = Random.Default) {
    private val left = ArrayDeque<Int>()
    private var size = 0
    var current = 0
        private set

    fun next(count: Int): Int {
        if (count <= 1) return 0.also { current = 0 }
        if (count != size) {
            size = count
            left.clear()
        }
        if (left.isEmpty()) {
            left.addAll((0 until count).shuffled(random))
            // A new shuffle must not open with the page already showing.
            if (left.first() == current) left.addLast(left.removeFirst())
        }
        current = left.removeFirst()
        return current
    }
}

/** True for the picture files a pack of panels may hold; hidden files and archive leftovers are not. */
fun isPanelName(path: String): Boolean {
    val name = path.substringAfterLast('/')
    if (name.startsWith(".") || path.startsWith("__MACOSX")) return false
    return name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp", "avif", "heic", "gif", "bmp")
}
