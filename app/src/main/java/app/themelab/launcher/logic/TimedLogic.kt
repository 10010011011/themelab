package app.themelab.launcher.logic

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Day window maths for timed tasks and daily habits.
 * The day rolls over at [resetMin] minutes after local midnight (300 = 05:00 by default).
 * Pure Kotlin with no Android classes so every boundary and split is unit tested on the JVM.
 */
object DayClock {
    const val DEFAULT_RESET_MIN = 300 // 05:00 AM
    const val MIN_KEEP_DAYS = 7
    const val MAX_KEEP_DAYS = 365

    fun normalizeReset(minutes: Int): Int = ((minutes % 1440) + 1440) % 1440

    fun normalizeKeepDays(days: Int): Int = days.coerceIn(MIN_KEEP_DAYS, MAX_KEEP_DAYS)

    fun dayKey(ms: Long, resetMin: Int, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(ms).atZone(zone).minusMinutes(normalizeReset(resetMin).toLong()).toLocalDate()

    fun windowStart(day: LocalDate, resetMin: Int, zone: ZoneId): Long =
        day.atStartOfDay(zone).plusMinutes(normalizeReset(resetMin).toLong()).toInstant().toEpochMilli()

    fun nextBoundary(ms: Long, resetMin: Int, zone: ZoneId): Long =
        windowStart(dayKey(ms, resetMin, zone).plusDays(1), resetMin, zone)
}

/**
 * A timed task with play/pause only (no reset).
 * [runningSince] is wall-clock epoch ms of the current open span, so elapsed time survives process death.
 * [totals] maps ISO local day string ("yyyy-MM-dd") -> tracked milliseconds in that day window.
 */
data class TimedTask(
    val id: String,
    val name: String,
    val runningSince: Long? = null,
    val totals: Map<String, Long> = emptyMap(),
)

data class TimedState(
    val resetMin: Int = DayClock.DEFAULT_RESET_MIN,
    val keepDays: Int = DayClock.MIN_KEEP_DAYS,
    val tasks: List<TimedTask> = emptyList(),
)

data class PlainTask(val id: String, val text: String, val done: Boolean = false)

object TimedLogic {
    /** Adds [startMs, endMs) to [task], splitting cleanly across every day boundary it crosses. */
    fun addSpan(task: TimedTask, startMs: Long, endMs: Long, resetMin: Int, zone: ZoneId): TimedTask {
        if (endMs <= startMs) return task
        val map = task.totals.toMutableMap()
        var s = startMs
        while (s < endMs) {
            val boundary = DayClock.nextBoundary(s, resetMin, zone)
            val e = if (boundary <= s) endMs else minOf(endMs, boundary)
            val key = DayClock.dayKey(s, resetMin, zone).toString()
            map[key] = (map[key] ?: 0L) + (e - s)
            s = e
        }
        return task.copy(totals = map)
    }

    fun start(task: TimedTask, nowMs: Long): TimedTask =
        if (task.runningSince != null) task else task.copy(runningSince = nowMs)

    fun pause(task: TimedTask, nowMs: Long, resetMin: Int, zone: ZoneId): TimedTask {
        val rs = task.runningSince ?: return task
        return addSpan(task, rs, nowMs, resetMin, zone).copy(runningSince = null)
    }

    /** Total milliseconds tracked for [day], including the portion of any open span falling inside [day]'s window. */
    fun msForDay(task: TimedTask, day: LocalDate, nowMs: Long, resetMin: Int, zone: ZoneId): Long {
        var total = task.totals[day.toString()] ?: 0L
        val rs = task.runningSince
        if (rs != null && nowMs > rs) {
            val ws = DayClock.windowStart(day, resetMin, zone)
            val we = DayClock.windowStart(day.plusDays(1), resetMin, zone)
            val a = maxOf(rs, ws)
            val b = minOf(nowMs, we)
            if (b > a) total += b - a
        }
        return total
    }

    /** Drops stored days older than [keepDays] inclusive of [today]. */
    fun prune(task: TimedTask, keepDays: Int, today: LocalDate): TimedTask {
        val keep = DayClock.normalizeKeepDays(keepDays)
        val cutoff = today.minusDays((keep - 1).toLong())
        return task.copy(
            totals = task.totals.filterKeys { k ->
                runCatching { !LocalDate.parse(k).isBefore(cutoff) }.getOrDefault(false)
            },
        )
    }

    /** Clears all stored day totals while keeping running timers running. */
    fun clearHistory(state: TimedState): TimedState =
        state.copy(tasks = state.tasks.map { it.copy(totals = emptyMap()) })

    fun totalAcrossDays(task: TimedTask, days: List<LocalDate>, nowMs: Long, resetMin: Int, zone: ZoneId): Long =
        days.sumOf { msForDay(task, it, nowMs, resetMin, zone) }

    fun formatDuration(ms: Long): String {
        val total = ms.coerceAtLeast(0L) / 1000L
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return "%02d:%02d:%02d".format(h, m, s)
    }
}

/** Plain-text persistence codec for [TimedState] and [PlainTask] lists. */
object TaskCodec {
    private const val TIMED_HEADER = "themelab-timed v1"
    private const val PLAIN_HEADER = "themelab-tasks v1"

    fun encodeTimed(state: TimedState): String = buildString {
        appendLine(TIMED_HEADER)
        appendLine("resetMin=${DayClock.normalizeReset(state.resetMin)}")
        appendLine("keepDays=${DayClock.normalizeKeepDays(state.keepDays)}")
        state.tasks.forEach { t ->
            val totals = t.totals.toSortedMap().entries.joinToString(",") { "${it.key}:${it.value}" }
            appendLine("task\t${Esc.enc(t.id)}\t${Esc.enc(t.name)}\t${t.runningSince ?: ""}\t$totals")
        }
    }

    fun decodeTimed(text: String): TimedState? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != TIMED_HEADER) return null
        var resetMin = DayClock.DEFAULT_RESET_MIN
        var keepDays = DayClock.MIN_KEEP_DAYS
        val tasks = ArrayList<TimedTask>()
        for (line in lines.drop(1)) {
            if (line.isBlank()) continue
            when {
                line.startsWith("resetMin=") -> resetMin = line.substringAfter('=').toIntOrNull()?.let(DayClock::normalizeReset) ?: resetMin
                line.startsWith("keepDays=") -> keepDays = line.substringAfter('=').toIntOrNull()?.let(DayClock::normalizeKeepDays) ?: keepDays
                line.startsWith("task\t") -> {
                    val p = line.split('\t')
                    if (p.size < 4) continue
                    val id = Esc.dec(p[1])
                    val name = Esc.dec(p[2])
                    val runningSince = p[3].toLongOrNull()
                    val totals = LinkedHashMap<String, Long>()
                    p.getOrNull(4).orEmpty().split(',').forEach { entry ->
                        val idx = entry.indexOf(':')
                        if (idx > 0) {
                            val k = entry.substring(0, idx)
                            val v = entry.substring(idx + 1).toLongOrNull()
                            if (v != null && v >= 0L) totals[k] = v
                        }
                    }
                    if (id.isNotEmpty() && name.isNotEmpty()) tasks += TimedTask(id, name, runningSince, totals)
                }
            }
        }
        return TimedState(resetMin, keepDays, tasks)
    }

    fun encodePlain(items: List<PlainTask>): String = buildString {
        appendLine(PLAIN_HEADER)
        items.forEach { t ->
            appendLine("item\t${Esc.enc(t.id)}\t${Esc.enc(t.text)}\t${if (t.done) 1 else 0}")
        }
    }

    fun decodePlain(text: String): List<PlainTask>? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != PLAIN_HEADER) return null
        val out = ArrayList<PlainTask>()
        for (line in lines.drop(1)) {
            if (!line.startsWith("item\t")) continue
            val p = line.split('\t')
            if (p.size < 4) continue
            val id = Esc.dec(p[1])
            val body = Esc.dec(p[2])
            if (id.isNotEmpty() && body.isNotEmpty()) out += PlainTask(id, body, p[3] == "1")
        }
        return out
    }
}
