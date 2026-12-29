package app.themelab.launcher.logic

/** A deadline, not a ticking counter. Elapsed time includes sleep and ignores wall-clock adjustments. */
data class FocusSession(
    val minutes: Int = 25,
    val deadline: Long = 0,
    val frozen: Long = 0,
) {
    val length get() = minutes * 60_000L
    val running get() = deadline > 0
    val active get() = running || frozen > 0
    fun remaining(now: Long): Long = when {
        running -> (deadline - now).coerceIn(0, length)
        frozen > 0 -> frozen
        else -> length
    }

    fun toggle(now: Long): FocusSession {
        val left = remaining(now)
        return if (running) copy(deadline = 0L, frozen = left) else copy(deadline = now + left, frozen = 0)
    }

    fun reset() = FocusSession(minutes)
    fun next() = if (active) this else FocusSession(durations[(durations.indexOf(minutes) + 1) % durations.size])

    companion object {
        val durations = listOf(5, 15, 25, 45)

        fun restore(minutes: Int, deadline: Long, frozen: Long, sameBoot: Boolean, now: Long): FocusSession {
            val idle = FocusSession(minutes.takeIf { it in durations } ?: 25)
            return when {
                frozen in 1L..idle.length -> idle.copy(frozen = frozen)
                sameBoot && deadline > now && deadline - now <= idle.length -> idle.copy(deadline = deadline)
                else -> idle
            }
        }
    }
}