package app.themelab.launcher.logic

/**
 * Custom countdown timer state backed by wall-clock timestamps so it survives app death and reboot.
 * Pure Kotlin for JVM testing.
 */
data class CountdownState(
    val durationMs: Long = 5 * 60_000L,
    /** Wall-clock epoch ms when the running countdown reaches zero, or 0 when not running. */
    val deadlineWallMs: Long = 0L,
    /** Remaining ms while paused, or 0 when idle/running. */
    val frozenMs: Long = 0L,
    val label: String = "",
) {
    val running: Boolean get() = deadlineWallMs > 0L
    val active: Boolean get() = running || frozenMs > 0L

    fun remaining(nowWallMs: Long): Long = when {
        running -> (deadlineWallMs - nowWallMs).coerceAtLeast(0L)
        frozenMs > 0L -> frozenMs
        else -> durationMs
    }

    fun finished(nowWallMs: Long): Boolean = running && nowWallMs >= deadlineWallMs
}

object CountdownLogic {
    const val MIN_MS = 10_000L
    const val MAX_MS = 24 * 60 * 60_000L - 1000L // 23:59:59
    val PRESETS_MIN = listOf(1, 5, 10, 15, 25, 30, 60)

    private const val HEADER = "themelab-countdown v1"

    fun clamp(ms: Long): Long = ms.coerceIn(MIN_MS, MAX_MS)

    fun setDuration(s: CountdownState, ms: Long): CountdownState =
        if (s.active) s else s.copy(durationMs = clamp(ms), deadlineWallMs = 0L, frozenMs = 0L)

    fun adjustMinutes(s: CountdownState, deltaMin: Int): CountdownState =
        if (s.active) s else setDuration(s, s.durationMs + deltaMin * 60_000L)

    fun startOrPause(s: CountdownState, nowWallMs: Long): CountdownState = if (s.running) {
        val left = s.remaining(nowWallMs)
        if (left <= 0L) CountdownState(durationMs = s.durationMs, label = s.label)
        else s.copy(deadlineWallMs = 0L, frozenMs = left)
    } else {
        val left = if (s.frozenMs > 0L) s.frozenMs else s.durationMs
        s.copy(deadlineWallMs = nowWallMs + left, frozenMs = 0L)
    }

    fun reset(s: CountdownState): CountdownState = CountdownState(durationMs = s.durationMs, label = s.label)

    fun format(ms: Long): String {
        val total = ms.coerceAtLeast(0L) / 1000L
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    fun encode(s: CountdownState): String = buildString {
        appendLine(HEADER)
        appendLine("duration=${s.durationMs}")
        appendLine("deadline=${s.deadlineWallMs}")
        appendLine("frozen=${s.frozenMs}")
        appendLine("label=${Esc.enc(s.label)}")
    }

    fun decode(text: String): CountdownState? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != HEADER) return null
        var duration = 5 * 60_000L
        var deadline = 0L
        var frozen = 0L
        var label = ""
        for (line in lines.drop(1)) {
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val k = line.substring(0, eq)
            val v = line.substring(eq + 1)
            when (k) {
                "duration" -> duration = v.toLongOrNull()?.let(::clamp) ?: duration
                "deadline" -> deadline = v.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                "frozen" -> frozen = v.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                "label" -> label = Esc.dec(v)
            }
        }
        return CountdownState(duration, deadline, frozen, label)
    }
}
