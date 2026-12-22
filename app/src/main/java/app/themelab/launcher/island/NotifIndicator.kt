package app.themelab.launcher.island

/**
 * The marker that stands for ordinary notifications. A notification's text is hard to read on the island, so the
 * marker shows only how many notifications wait and from which apps. Tapping it opens the notification shade.
 */
object NotifIndicator {
    const val ID = "indicator"
    private const val MAX_NAMES = 3
    private const val MAX_COUNT = 99

    /** Categories that are not "something arrived for you". */
    internal val QUIET_CATEGORIES = setOf("call", "alarm", "stopwatch", "progress", "transport", "service", "sys", "status", "navigation")

    data class Entry(val pkg: String, val label: String, val postedAt: Long)

    /** Whether a notification counts toward the marker: a plain one, silent or not, that the island does not show some other way. */
    fun counts(n: NotifSnapshot, s: IslandSettings, ownPkg: String): Boolean {
        if (!s.showIndicator) return false
        if (n.pkg == ownPkg || n.pkg == "android" || n.pkg == "com.android.systemui") return false
        if (n.pkg in s.blocked) return false
        if (n.ongoing || n.groupSummary || n.mediaSession || n.callType != 0) return false
        val category = n.category
        if (category != null && category in QUIET_CATEGORIES) return false
        if (n.title.isNullOrBlank() && n.text.isNullOrBlank()) return false
        // Minimised ones never show in the status bar either. Silent (low importance) and Do-Not-Disturb ones wait in the shade, so they count.
        if (n.importance in 0..1) return false
        return true
    }

    /** Whether a notification puts a dot on its app's icon. [canBadge] is what the user chose for its channel. */
    fun dot(n: NotifSnapshot, canBadge: Boolean, ownPkg: String): Boolean =
        canBadge && n.pkg != ownPkg && !n.ongoing && !n.groupSummary && !n.mediaSession && n.importance !in 0..1

    /** The one activity that stands for every waiting notification; null when none waits. It holds no notification text. */
    fun activity(entries: Collection<Entry>): IslandActivity? {
        if (entries.isEmpty()) return null
        val newest = entries.maxByOrNull { it.postedAt } ?: return null
        val names = entries.sortedByDescending { it.postedAt }.map { it.label }.filter { it.isNotBlank() }.distinct()
        val shown = names.take(MAX_NAMES)
        val more = names.size - shown.size
        val count = entries.size
        return IslandActivity(
            id = ID,
            kind = IslandKind.NOTIFICATION,
            glyph = Glyph.BELL,
            title = if (count == 1) "1 notification" else "$count notifications",
            body = shown.joinToString(", ") + if (more > 0) " +$more" else "",
            compactText = if (count > MAX_COUNT) "$MAX_COUNT+" else count.toString(),
            pkg = newest.pkg,
        )
    }
}
