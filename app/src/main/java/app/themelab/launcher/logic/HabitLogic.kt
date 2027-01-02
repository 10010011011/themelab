package app.themelab.launcher.logic

import java.time.LocalDate

/** Daily habit tracker keyed by [DayClock] day windows (so late-night check-ins before 05:00 count for that day). */
data class Habit(
    val id: String,
    val name: String,
    val days: Set<String> = emptySet(),
)

object HabitLogic {
    private const val HEADER = "themelab-habits v1"

    fun isDone(habit: Habit, day: LocalDate): Boolean = day.toString() in habit.days

    fun toggle(habit: Habit, day: LocalDate): Habit {
        val k = day.toString()
        return habit.copy(days = if (k in habit.days) habit.days - k else habit.days + k)
    }

    /** Consecutive completed days ending today, or ending yesterday if today is not checked yet. */
    fun streak(habit: Habit, today: LocalDate): Int {
        var cursor = if (isDone(habit, today)) today else today.minusDays(1)
        var count = 0
        while (isDone(habit, cursor)) {
            count++
            cursor = cursor.minusDays(1)
        }
        return count
    }

    fun prune(habit: Habit, keepDays: Int, today: LocalDate): Habit {
        val cutoff = today.minusDays((DayClock.normalizeKeepDays(keepDays) - 1).toLong())
        return habit.copy(days = habit.days.filter { runCatching { !LocalDate.parse(it).isBefore(cutoff) }.getOrDefault(false) }.toSet())
    }

    fun encode(habits: List<Habit>): String = buildString {
        appendLine(HEADER)
        habits.forEach { h ->
            appendLine("h\t${Esc.enc(h.id)}\t${Esc.enc(h.name)}\t${h.days.sorted().joinToString(",")}")
        }
    }

    fun decode(text: String): List<Habit>? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != HEADER) return null
        val out = ArrayList<Habit>()
        for (line in lines.drop(1)) {
            if (!line.startsWith("h\t")) continue
            val p = line.split('\t')
            if (p.size < 3) continue
            val id = Esc.dec(p[1])
            val name = Esc.dec(p[2])
            val days = p.getOrNull(3).orEmpty().split(',').filter { it.isNotBlank() }.toSet()
            if (id.isNotEmpty() && name.isNotEmpty()) out += Habit(id, name, days)
        }
        return out
    }
}
