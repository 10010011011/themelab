package app.themelab.launcher.island

/**
 * A safety net for the clock app. It draws its timers in its own views, with no text, and those views do not read
 * back on every phone. When an ongoing clock notification cannot be understood, a timer chip is shown anyway, so a
 * running timer or stopwatch is never invisible; the time is filled in when something can tell it.
 */
object ClockFallback {
    private val TIMER_BUTTONS = arrayOf("pause", "resume", "reset", "start", "lap")

    private fun parsed(n: NotifSnapshot) = IslandFormat.parseClock("${n.title.orEmpty()} ${n.text.orEmpty()}")

    /** Whether [v], the classifier's answer for [n], is one the safety net replaces. */
    fun needed(n: NotifSnapshot, s: IslandSettings, v: Verdict): Boolean {
        if (!NotifClassifier.isClock(n.pkg) || n.pkg in s.blocked || !s.showTimers || !n.ongoing) return false
        val hasTime = n.chrono || parsed(n) != null
        if (n.groupSummary && !hasTime) return false
        return when (v) {
            is Verdict.Skip -> true
            // A timer whose views could not be read looks like an alarm; its Pause button gives it away.
            is Verdict.Show -> v.classified.activity.kind == IslandKind.ALARM && !hasTime &&
                n.buttons.any { ButtonGlyphs.matches(it.title, *TIMER_BUTTONS) }
        }
    }

    /** The timer chip. [remainingMs] is what is left of a running timer when something else knows it. */
    fun show(n: NotifSnapshot, remainingMs: Long?, nowMs: Long): Verdict {
        val frozen = parsed(n)
        val clock = when {
            n.chrono && n.whenMs > 0L -> ClockSpec(n.whenMs, n.chronoCountDown)
            remainingMs != null -> ClockSpec(nowMs + remainingMs, countDown = true)
            frozen != null -> ClockSpec(0L, countDown = false, running = false, frozenMs = frozen)
            else -> null
        }
        val actions = ArrayList<IslandAction>()
        val routes = LinkedHashMap<String, String>()
        for (b in n.buttons.take(3)) {
            val label = b.title.trim()
            if (label.isEmpty()) continue
            val pick = ButtonGlyphs.pick(label)
            val id = "btn:${b.index}"
            actions += IslandAction(id, pick.glyph, label, pick.style, text = pick.glyph == Glyph.DOT)
            routes[id] = id
        }
        val a = IslandActivity(
            id = "n:" + n.key, kind = IslandKind.TIMER, glyph = Glyph.TIMER,
            title = n.title?.trim().orEmpty().ifEmpty { n.appLabel }, subtitle = n.appLabel,
            clock = clock, actions = actions, pkg = n.pkg, accent = IslandColors.ORANGE,
        )
        return Verdict.Show(Classified(a, routes, "clock|${a.title}|${clock?.baseMs}|${n.buttons.joinToString { it.title }}"))
    }
}
