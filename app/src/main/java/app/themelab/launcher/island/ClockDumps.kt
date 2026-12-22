package app.themelab.launcher.island

/** Reads what Android's own dumps say about the clock app. Getting the text needs shell rights (Shizuku). Pure. */
object ClockDumps {
    // Android 12, Alarm.toString: Alarm{<hash> type <n> origWhen <ms> whenElapsed <ms> <package>}
    private val ALARM = Regex("""Alarm\{[0-9a-f]+ type (\d+) origWhen -?\d+ whenElapsed (\d+) ([\w.]+)\}""")
    private const val ELAPSED_REALTIME_WAKEUP = "2"
    private val RECORD = Regex("""NotificationRecord\(\S+ pkg=(\S+)""")

    /**
     * From `dumpsys alarm`: the elapsedRealtime at which the next running timer of [pkg] ends, or null. The clock
     * app schedules a wake-up alarm on that clock for a running timer; its tag names the timer.
     */
    fun timerEnd(dump: String, pkg: String, nowElapsed: Long): Long? {
        val lines = dump.lines()
        var best: Long? = null
        for ((i, line) in lines.withIndex()) {
            val m = ALARM.find(line) ?: continue
            val (type, at, owner) = m.destructured
            if (type != ELAPSED_REALTIME_WAKEUP || owner != pkg) continue
            val tag = lines.subList(i + 1, minOf(i + 4, lines.size)).firstOrNull { "tag=" in it } ?: continue
            if (!tag.contains("timer", ignoreCase = true)) continue
            val end = at.toLong()
            val current = best
            if (end > nowElapsed && (current == null || end < current)) best = end
        }
        return best
    }

    /** The records of clock apps out of `dumpsys notification`, and of no other app. */
    fun records(dump: String, maxLines: Int = 80): String {
        val out = ArrayList<String>()
        var indent = -1
        for (line in dump.lines()) {
            val trimmed = line.trimStart()
            val here = line.length - trimmed.length
            val record = RECORD.find(trimmed)
            if (record != null) {
                indent = if (NotifClassifier.isClock(record.groupValues[1])) here else -1
            } else if (indent >= 0 && trimmed.isNotEmpty() && here <= indent) {
                indent = -1
            }
            if (indent >= 0) out += line.take(200)
            if (out.size >= maxLines) break
        }
        return out.joinToString("\n")
    }

    /** The text that is copied to send along when something does not show. */
    fun report(log: List<String>, notificationDump: String): String {
        val records = records(notificationDump)
        return "ThemeLab recent decisions:\n" + log.joinToString("\n") +
            "\n\nClock notification records:\n" + records.ifEmpty { "none posted right now (the Clock hides it while the Clock is open)" }
    }
}
