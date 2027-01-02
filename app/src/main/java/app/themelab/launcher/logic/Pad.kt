package app.themelab.launcher.logic

import java.time.Instant
import java.time.ZoneId

/** The five-row digits of the Launchpad theme's dot display. Pure. */
object DotFont {
    private val GLYPHS = listOf(
        "111101101101111", "010110010010111", "111001111100111", "111001111001111", "101101111001001",
        "111100111001111", "111100111101111", "111001001001001", "111101111101111", "111101111001111",
    )

    /** Columns and rows of the lit dots, three columns a digit with a gap between digits, and the columns in all. */
    fun layout(text: String): Pair<List<Pair<Float, Int>>, Float> {
        val digits = text.filter { it in '0'..'9' }
        val dots = digits.flatMapIndexed { i, c ->
            GLYPHS[c - '0'].mapIndexedNotNull { j, on -> if (on == '1') (i * STEP + j % 3) to j / 3 else null }
        }
        return dots to if (digits.isEmpty()) 0f else (digits.length - 1) * STEP + 3
    }

    private const val STEP = 3.7f
}

/** What the dot display and the line above it say: the next event, else the next alarm, else the date. Pure. */
object Board {
    data class Event(val begin: Long, val title: String)

    data class Reading(val small: String, val big: String, val line: String)

    private const val MINUTE = 60_000L

    fun read(now: Long, events: List<Event>, skip: Int, alarm: Long?, zone: ZoneId, use24: Boolean): Reading {
        fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone)
        fun clock(ms: Long) = SkyMath.clock(at(ms).hour * 60 + at(ms).minute, use24)
        fun minutes(ms: Long) = ((ms - now + MINUTE - 1) / MINUTE).coerceAtLeast(0)
        // Three digits are as many as the display holds, so anything further off is counted in hours.
        fun span(m: Long) = if (m > 999) (m / 60).coerceAtMost(999) to "H" else m to "MIN"
        fun hour(ms: Long) = clock(ms).substringBefore(':').padStart(2, '0')

        val coming = events.filter { it.begin > now }.sortedBy { it.begin }
        if (coming.isNotEmpty()) {
            val i = Math.floorMod(skip, coming.size)
            val event = coming[i]
            val (count, unit) = span(minutes(event.begin))
            val then = coming.getOrNull(i + 1)?.let { " · THEN ${clock(it.begin)}" }.orEmpty()
            val title = event.title.ifBlank { "EVENT" }.uppercase()
            val short = if (title.length > 14) title.take(13).trimEnd() + "…" else title
            return Reading(hour(event.begin), count.toString(), "${clock(event.begin)} → $short · $count $unit$then")
        }
        if (alarm != null && alarm > now) {
            val (count, unit) = span(minutes(alarm))
            return Reading(hour(alarm), count.toString(), "ALARM ${clock(alarm)} · $count $unit")
        }
        val date = at(now).toLocalDate()
        return Reading(date.monthValue.toString(), date.dayOfMonth.toString(), "NOTHING SCHEDULED")
    }
}

/** The card's own reminders, one on each line of one string. Pure. */
object Reminders {
    private const val MOST = 20

    fun list(text: String): List<String> = text.split('\n').filter { it.isNotBlank() }

    /** Newest first. */
    fun add(text: String, line: String): String =
        (listOf(line.trim()) + list(text)).filter { it.isNotEmpty() }.take(MOST).joinToString("\n")

    /** Changes the reminder at [index]; an empty line removes it. */
    fun put(text: String, index: Int, line: String): String {
        val all = list(text).toMutableList()
        if (index !in all.indices) return text
        if (line.isBlank()) all.removeAt(index) else all[index] = line.trim()
        return all.joinToString("\n")
    }
}

/** The pixel face on the Launchpad card, on a grid of twelve. Pure. */
object Face {
    enum class Mood { SMILE, LOW, CHARGING }

    const val SIZE = 12

    fun mood(percent: Int, charging: Boolean): Mood = when {
        charging -> Mood.CHARGING
        percent in 1..15 -> Mood.LOW
        else -> Mood.SMILE
    }

    /** The filled cells; eyes and mouth are the holes. */
    fun cells(mood: Mood, blink: Boolean, wink: Boolean = false): List<Pair<Int, Int>> = buildList {
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            if ((x - 5.5f) * (x - 5.5f) + (y - 5.5f) * (y - 5.5f) > 36f) continue
            val shut = blink || (wink && x == 8)
            val eye = (x == 3 || x == 8) && if (shut) y == 4 else y == 3 || y == 4
            val mouth = when (mood) {
                Mood.SMILE -> y == 8 && x in 4..7
                Mood.CHARGING -> (y == 7 && x in 4..7) || (y == 8 && x in 5..6)
                Mood.LOW -> (y == 8 && x in 5..6) || (y == 9 && (x == 4 || x == 7))
            }
            if (!eye && !mouth) add(x to y)
        }
    }
}
