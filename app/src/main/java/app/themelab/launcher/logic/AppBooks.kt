package app.themelab.launcher.logic

import java.time.Instant
import java.time.ZoneId
import kotlin.math.pow

/** Apps that are paused, each until a moment in time. Pure; saving and enforcing it is done elsewhere. */
data class PauseBook(
    val until: Map<String, Long> = emptyMap(),
    /** Packages that Android itself holds suspended for us (through Shizuku) and that must be released again. */
    val suspended: Set<String> = emptySet(),
) {
    fun isPaused(pkg: String, now: Long): Boolean = (until[pkg] ?: 0L) > now

    fun pause(pkgs: Collection<String>, untilMs: Long): PauseBook = copy(until = until + pkgs.associateWith { untilMs })

    fun resume(pkgs: Collection<String>): PauseBook = copy(until = until - pkgs.toSet())

    fun prune(now: Long): PauseBook = copy(until = until.filterValues { it > now })

    /** Packages that are still suspended in Android although their pause is over. */
    fun toRelease(now: Long): Set<String> = suspended.filterNot { isPaused(it, now) }.toSet()

    /** When the next pause runs out, or null when nothing is paused. */
    fun nextEnd(now: Long): Long? = until.values.filter { it > now }.minOrNull()

    fun encode(): String = buildString {
        appendLine(HEADER)
        until.toSortedMap().forEach { (pkg, ms) -> appendLine("pause\t$pkg\t$ms") }
        suspended.sorted().forEach { appendLine("suspended\t$it") }
    }

    companion object {
        private const val HEADER = "themelab-pause v1"

        fun decode(text: String): PauseBook {
            val lines = text.lines()
            if (lines.firstOrNull()?.trim() != HEADER) return PauseBook()
            val until = LinkedHashMap<String, Long>()
            val suspended = LinkedHashSet<String>()
            for (line in lines.drop(1)) {
                val p = line.split('\t')
                if (p.size == 3 && p[0] == "pause") p[2].toLongOrNull()?.let { until[p[1]] = it }
                if (p.size == 2 && p[0] == "suspended") suspended += p[1]
            }
            return PauseBook(until, suspended)
        }

        /** "For today" ends at the next midnight, local time. */
        fun endOfToday(nowMs: Long, zone: ZoneId): Long =
            Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
}

/** How often and how lately apps were opened from ThemeLab. It never leaves the phone and needs no permission. */
data class LaunchBook(val entries: Map<String, Entry> = emptyMap()) {
    data class Entry(val score: Double, val lastMs: Long)

    /** Each launch counts one; what was counted before halves every week, so old favourites fade. */
    fun launched(key: String, now: Long): LaunchBook {
        val old = entries[key]
        return copy(entries = entries + (key to Entry((old?.let { faded(it, now) } ?: 0.0) + 1.0, now)))
    }

    fun top(count: Int, now: Long, allowed: (String) -> Boolean): List<String> =
        entries.filterKeys(allowed).entries.sortedByDescending { faded(it.value, now) }.take(count).map { it.key }

    private fun faded(e: Entry, now: Long): Double = e.score * 0.5.pow((now - e.lastMs).coerceAtLeast(0L) / HALF_LIFE_MS)

    fun encode(): String = entries.entries.sortedByDescending { it.value.lastMs }.take(MAX)
        .joinToString("\n") { (key, e) -> "${Esc.enc(key)}\t${e.score}\t${e.lastMs}" }

    companion object {
        private const val HALF_LIFE_MS = 7 * 24 * 3_600_000.0
        private const val MAX = 200

        fun decode(text: String): LaunchBook = LaunchBook(
            text.lines().mapNotNull { line ->
                val p = line.split('\t')
                val score = p.getOrNull(1)?.toDoubleOrNull()
                val last = p.getOrNull(2)?.toLongOrNull()
                if (p.size == 3 && score != null && last != null) Esc.dec(p[0]) to Entry(score, last) else null
            }.toMap(),
        )
    }
}

/** One shortcut as the choice of what to show needs it. */
data class ShortcutRank(val id: String, val fixed: Boolean, val rank: Int)

/** Which of an app's shortcuts fit in the long-press menu. */
object ShortcutRules {
    const val MAX = 5
    private const val MIN_LIVE = 2

    /**
     * The fixed ones an app always offers (Search, New chat) come first, then the live ones (recent chats).
     * When there are too many, a few places are kept for live ones.
     */
    fun pick(all: List<ShortcutRank>, max: Int = MAX): List<String> {
        val (fixed, live) = all.distinctBy { it.id }.sortedBy { it.rank }.partition { it.fixed }
        val liveCount = minOf(live.size, maxOf(minOf(MIN_LIVE, max), max - fixed.size))
        return (fixed.take(max - liveCount) + live.take(liveCount)).map { it.id }
    }
}
