package app.themelab.launcher.island

/** One message of a messaging-style notification. */
data class NotifMessage(val sender: String?, val text: String, val timeMs: Long)

/** One button of a notification. [reply] is true for a button that takes typed text. [wear] means it came from WearableExtender. */
data class NotifButton(val index: Int, val title: String, val reply: Boolean = false, val wear: Boolean = false)

/** What the notification listener copies out of a StatusBarNotification, as plain values. */
data class NotifSnapshot(
    val key: String,
    val pkg: String,
    val appLabel: String,
    val postTimeMs: Long,
    val ongoing: Boolean = false,
    val groupSummary: Boolean = false,
    val category: String? = null,
    val title: String? = null,
    val text: String? = null,
    /** Notification.when. With a chronometer it is the end of a count-down or the start of a count-up. */
    val whenMs: Long = 0L,
    val chrono: Boolean = false,
    val chronoCountDown: Boolean = false,
    val progress: Int = 0,
    val progressMax: Int = 0,
    val indeterminate: Boolean = false,
    val mediaSession: Boolean = false,
    /** Notification.CallStyle: 1 incoming, 2 ongoing, 3 screening, 0 none. */
    val callType: Int = 0,
    val messaging: Boolean = false,
    val conversationTitle: String? = null,
    val groupConversation: Boolean = false,
    val messages: List<NotifMessage> = emptyList(),
    val buttons: List<NotifButton> = emptyList(),
    val callAnswer: Boolean = false,
    val callDecline: Boolean = false,
    val callHangUp: Boolean = false,
    val promoted: Boolean = false,
    val shortText: String? = null,
    val color: Int = 0,
    /** Ranking importance (1 min, 2 low, 3 default, 4 high), or [UNKNOWN_IMPORTANCE]. */
    val importance: Int = UNKNOWN_IMPORTANCE,
    /** True when Do Not Disturb would silence it. */
    val suppressed: Boolean = false,
) {
    companion object {
        const val UNKNOWN_IMPORTANCE = -1000
    }
}

data class Classified(
    val activity: IslandActivity,
    /** Island action id to how it runs: "btn:<index>", "call:answer", "call:decline" or "call:hangup". */
    val routes: Map<String, String>,
    /** Equal for equal visible content, so an unchanged repost is not shown a second time. */
    val signature: String,
)

sealed interface Verdict {
    data class Show(val classified: Classified) : Verdict
    data class Skip(val reason: String) : Verdict
}

object IslandColors {
    const val GREEN = 0xFF30D158.toInt()
    const val ORANGE = 0xFFFF9F0A.toInt()
    const val RED = 0xFFFF453A.toInt()
    const val BLUE = 0xFF0A84FF.toInt()
    const val PURPLE = 0xFFBF5AF2.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()

    /** An app colour that can be read on black, or the fallback when it is missing or too dark. */
    fun readable(argb: Int, fallback: Int): Int {
        if (argb == 0) return fallback
        val r = (argb shr 16) and 255
        val g = (argb shr 8) and 255
        val b = argb and 255
        val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
        return if (luminance < 0.35) fallback else argb or 0xFF000000.toInt()
    }
}

internal object ButtonGlyphs {
    data class Pick(val glyph: Glyph, val style: ActionStyle)

    private val SPLIT = Regex("[^a-z0-9+]+")

    private fun words(title: String): Set<String> = title.lowercase().split(SPLIT).filter { it.isNotEmpty() }.toSet()

    fun matches(title: String, vararg keys: String): Boolean {
        val w = words(title)
        return keys.any { it in w }
    }

    /** A glyph for a button title; unknown titles (other languages too) stay text buttons (glyph DOT). */
    fun pick(title: String): Pick {
        val w = words(title)
        fun has(vararg k: String) = k.any { it in w }
        return when {
            has("pause") -> Pick(Glyph.PAUSE, ActionStyle.NORMAL)
            has("resume", "play", "start") -> Pick(Glyph.PLAY, ActionStyle.NORMAL)
            has("stop", "reset", "cancel", "delete", "dismiss", "end") -> Pick(Glyph.STOP, ActionStyle.NORMAL)
            has("next", "skip") -> Pick(Glyph.NEXT, ActionStyle.NORMAL)
            has("previous", "prev") -> Pick(Glyph.PREV, ActionStyle.NORMAL)
            w.any { it.startsWith("+") } -> Pick(Glyph.PLUS, ActionStyle.NORMAL)
            else -> Pick(Glyph.DOT, ActionStyle.NORMAL)
        }
    }
}

/** Decides what, if anything, a notification becomes on the island. Pure, so every rule has a unit test. */
object NotifClassifier {
    const val PEEK_RECENT_MS = 15_000L
    const val MESSAGE_PEEK_MS = 6_000L
    const val OTHER_PEEK_MS = 4_500L

    private val CLOCK_PKGS = setOf(
        "com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage",
        "com.oneplus.deskclock", "com.coloros.alarmclock", "com.oplus.alarmclock", "com.huawei.deskclock",
        "com.asus.deskclock", "com.lenovo.deskclock", "com.android.BBKClock",
    )
    private val LIVE_PKGS = setOf(
        "com.ubercab", "com.ubercab.eats", "me.lyft.android", "com.olacabs.customer", "com.rapido.passenger",
        "com.grabtaxi.passenger", "com.dd.doordash", "com.application.zomato", "in.swiggy.android",
        "com.grofers.customerapp", "com.zeptoconsumerapp", "com.cricbuzz.android", "com.july.cricinfo",
        "com.espn.score_center", "com.onefootball.android.onefootball",
    )
    /** Ongoing notifications that are not "an app is working for you": system, status, media, navigation and clock ones have their own place. */
    private val ACTIVE_QUIET = setOf("sys", "status", "transport", "navigation", "call", "alarm", "stopwatch")
    private val RECORDER = Regex("(?i)(screenrecord|soundrecorder|voicerecorder|recorder)")
    private val ETA = Regex("(\\d+(?:[.,]\\d+)?)\\s?(km|mins|min|mi|m|hrs|hr|h)\\b", RegexOption.IGNORE_CASE)

    /** A clock app: the known ones, and any package named like one. */
    fun isClock(pkg: String): Boolean {
        val p = pkg.lowercase()
        return pkg in CLOCK_PKGS || "deskclock" in p || "clockpackage" in p || p.endsWith(".clock") || p.endsWith(".alarmclock")
    }

    private fun show(activity: IslandActivity, routes: Map<String, String>, signature: String): Verdict =
        Verdict.Show(Classified(activity, routes, signature))

    private fun skip(reason: String): Verdict = Verdict.Skip(reason)

    /** Importance and Do Not Disturb: why a notification must not peek, or null when it may. */
    private fun gate(n: NotifSnapshot): String? = when {
        n.suppressed -> "silenced by Do Not Disturb"
        n.importance in 0..2 -> "low importance (a silent notification)"
        else -> null
    }

    fun shortEta(vararg parts: String): String {
        for (p in parts) {
            val m = ETA.find(p)
            if (m != null) return m.value.trim()
        }
        return ""
    }

    private fun mapButtons(buttons: List<NotifButton>, max: Int): Pair<List<IslandAction>, Map<String, String>> {
        val actions = ArrayList<IslandAction>()
        val routes = LinkedHashMap<String, String>()
        for (b in buttons) {
            if (actions.size >= max) break
            val label = b.title.trim()
            if (label.isEmpty()) continue
            val pick = ButtonGlyphs.pick(label)
            val id = "btn:${b.index}"
            actions += IslandAction(id, pick.glyph, label, pick.style, text = pick.glyph == Glyph.DOT)
            routes[id] = id
        }
        return actions to routes
    }

    fun classify(n: NotifSnapshot, s: IslandSettings, ownPkg: String, nowMs: Long, allowPeek: Boolean = true): Verdict {
        if (n.pkg == ownPkg || n.pkg == "android" || n.pkg == "com.android.systemui") return skip("system notification")
        if (n.pkg in s.blocked) return skip("app is blocked")
        if (n.groupSummary) return skip("group summary")
        if (n.mediaSession) return skip("media notification, shown from the media session")
        val title = n.title.orEmpty().trim()
        val text = n.text.orEmpty().trim()
        val id = "n:" + n.key
        val recent = allowPeek && nowMs - n.postTimeMs <= PEEK_RECENT_MS
        val priority = n.pkg in s.liveApps
        val silent = n.pkg in s.silentApps

        if (n.category == "call" || n.callType != 0) {
            if (!s.showCalls) return skip("calls are off")
            return call(n, id, title, text)
        }
        if (isClock(n.pkg)) return clockApp(n, s, id, title, text, recent)
        if (n.category == "navigation" && n.ongoing) {
            if (!s.showLive) return skip("live updates are off")
            return live(n, id, title, text, IslandKind.NAVIGATION)
        }
        if (n.ongoing && (n.promoted || priority || n.pkg in LIVE_PKGS)) {
            if (!s.showLive) return skip("live updates are off")
            return live(n, id, title, text, IslandKind.LIVE)
        }
        if (n.ongoing && ((n.chrono && n.whenMs > 0L) || n.category == "stopwatch")) {
            if (!s.showTimers) return skip("timers are off")
            return timer(n, id, title, text)
        }
        if (n.ongoing && (n.progressMax > 0 || n.indeterminate)) {
            // Work in progress (a download, an assistant at work) is a quiet chip unless the full progress card is switched on.
            if (!s.showProgress) return active(n, s, id, title, text)
            return live(n, id, title, text, IslandKind.LIVE)
        }
        if (!n.ongoing && (n.category == "msg" || n.messaging)) {
            if (!s.showMessages) return skip("messages are off")
            // A message pops up only when the user wants that (or the app has priority); otherwise it counts in the marker.
            if (!priority && !(s.popMessages && !silent)) return skip("message without a pop-up (it counts in the marker)")
            if (!recent) return skip("not a new message (older than 15 s, or there at start-up)")
            if (!priority) gate(n)?.let { return skip(it) }
            return message(n, s, id, title, text)
        }
        if (n.ongoing) return active(n, s, id, title, text)
        if (!silent && (s.showOther || priority)) {
            if (!recent) return skip("not a new notification")
            if (!priority) gate(n)?.let { return skip(it) }
            if (title.isEmpty() && text.isEmpty()) return skip("empty notification")
            val answer = n.buttons.firstOrNull { it.reply }?.takeIf { s.reply }
            val a = IslandActivity(
                id = id, kind = IslandKind.NOTIFICATION, glyph = Glyph.BELL,
                title = title.ifEmpty { n.appLabel }, subtitle = n.appLabel, body = text,
                transientMs = OTHER_PEEK_MS, pkg = n.pkg, reply = answer != null,
            )
            return show(a, answer?.let { mapOf("reply" to replyRoute(it)) }.orEmpty(), "other|${a.title}|$text")
        }
        return skip("not an island activity")
    }

    /** An app that is working in the background: a quiet chip with its icon, never a pop-up. */
    private fun active(n: NotifSnapshot, s: IslandSettings, id: String, title: String, text: String): Verdict {
        if (!s.showActive) return skip("not an island activity")
        val category = n.category
        if (category != null && category in ACTIVE_QUIET) return skip("ongoing system or media notification")
        if (n.importance in 0..1) return skip("minimised notification")
        if (title.isEmpty() && text.isEmpty()) return skip("ongoing notification without text")
        val a = IslandActivity(
            id = id, kind = IslandKind.ACTIVE, glyph = Glyph.DOT, title = title.ifEmpty { n.appLabel },
            subtitle = n.appLabel, body = text, pkg = n.pkg,
        )
        return show(a, emptyMap(), "active|${a.title}|$text")
    }

    private fun call(n: NotifSnapshot, id: String, title: String, text: String): Verdict {
        val incoming = n.callType == 1 ||
            (n.callType == 0 && n.buttons.any { ButtonGlyphs.matches(it.title, "answer", "accept", "pick") })
        fun routeOf(flag: Boolean, name: String, vararg words: String): String? =
            if (flag) "call:$name" else n.buttons.firstOrNull { ButtonGlyphs.matches(it.title, *words) }?.let { "btn:${it.index}" }

        val actions = ArrayList<IslandAction>()
        val routes = LinkedHashMap<String, String>()
        if (incoming) {
            routeOf(n.callDecline, "decline", "decline", "reject", "dismiss")?.let {
                actions += IslandAction("decline", Glyph.HANGUP, "Decline", ActionStyle.NEGATIVE, text = true)
                routes["decline"] = it
            }
            routeOf(n.callAnswer, "answer", "answer", "accept", "pick")?.let {
                actions += IslandAction("answer", Glyph.PHONE, "Answer", ActionStyle.POSITIVE, text = true)
                routes["answer"] = it
            }
        } else {
            routeOf(n.callHangUp, "hangup", "hang", "end", "hangup", "disconnect")?.let {
                actions += IslandAction("hangup", Glyph.HANGUP, "End", ActionStyle.NEGATIVE, text = true)
                routes["hangup"] = it
            }
        }
        val clock = if (!incoming && n.chrono && n.whenMs > 0L) ClockSpec(n.whenMs, countDown = false) else null
        val status = when {
            incoming -> "Incoming call"
            text.isNotEmpty() -> text
            else -> "Call"
        }
        val a = IslandActivity(
            id = id, kind = IslandKind.CALL, glyph = Glyph.PHONE, title = title.ifEmpty { n.appLabel },
            subtitle = status, clock = clock, actions = actions, pkg = n.pkg,
            accent = IslandColors.GREEN, autoExpand = incoming,
        )
        return show(a, routes, "call|${a.title}|$incoming")
    }

    private fun clockApp(n: NotifSnapshot, s: IslandSettings, id: String, title: String, text: String, recent: Boolean): Verdict {
        val running = n.chrono && n.whenMs > 0L
        val low = "$title $text".lowercase()
        // Some clocks draw no chronometer: they repost the notification with the new time in its text.
        val reposted = n.ongoing && IslandFormat.parseClock("$title $text") != null
        if (running || reposted || (n.ongoing && ("paused" in low || n.category == "stopwatch"))) {
            if (!s.showTimers) return skip("timers are off")
            return timer(n, id, title, text)
        }
        if (n.category == "alarm") {
            if (!s.showTimers) return skip("timers are off")
            if (title.isEmpty() && text.isEmpty() && n.buttons.isEmpty()) return skip("clock notification without text or buttons")
            val (actions, routes) = mapButtons(n.buttons, 2)
            val a = IslandActivity(
                id = id, kind = IslandKind.ALARM, glyph = Glyph.BELL, title = title.ifEmpty { n.appLabel },
                subtitle = text, actions = actions, pkg = n.pkg, accent = IslandColors.ORANGE, autoExpand = recent,
            )
            return show(a, routes, "alarm|$title|$text")
        }
        return skip("clock app notification that is not a timer")
    }

    private fun timer(n: NotifSnapshot, id: String, title: String, text: String): Verdict {
        val recording = RECORDER.containsMatchIn(n.pkg)
        val running = n.chrono && n.whenMs > 0L
        val frozen = if (running) null else IslandFormat.parseClock("$title $text")
        // A clock app that offers Resume has stopped the clock; it shows the time as it was when it posted this.
        val stopped = running && n.buttons.any { ButtonGlyphs.matches(it.title, "resume", "start", "play") }
        val clock = when {
            stopped -> ClockSpec(
                n.whenMs, n.chronoCountDown, running = false,
                frozenMs = ClockSpec(n.whenMs, n.chronoCountDown).valueMs(n.postTimeMs),
            )
            running -> ClockSpec(n.whenMs, n.chronoCountDown)
            frozen != null -> ClockSpec(0L, n.chronoCountDown, running = false, frozenMs = frozen)
            else -> null
        }
        val fallback = if (isClock(n.pkg)) (if (n.chronoCountDown) "Timer" else "Stopwatch") else n.appLabel
        val sub = if (running && IslandFormat.parseClock(text) != null) n.appLabel else text.ifEmpty { n.appLabel }
        val (actions, routes) = mapButtons(n.buttons, 3)
        val a = IslandActivity(
            id = id, kind = IslandKind.TIMER, glyph = if (recording) Glyph.DOT else Glyph.TIMER,
            title = if (recording) title.ifEmpty { "Recording" } else title.ifEmpty { fallback },
            subtitle = sub, compactText = if (clock == null) text.take(IslandMetrics.MAX_CHARS) else "",
            clock = clock, actions = actions, pkg = n.pkg,
            accent = if (recording) IslandColors.RED else IslandColors.ORANGE,
        )
        return show(a, routes, "timer|$title|$text|${n.whenMs}|${n.chrono}")
    }

    private fun live(n: NotifSnapshot, id: String, title: String, text: String, kind: IslandKind): Verdict {
        val clock = if (n.chrono && n.whenMs > 0L) ClockSpec(n.whenMs, n.chronoCountDown) else null
        val progress = if (n.progressMax > 0) (n.progress.toFloat() / n.progressMax).coerceIn(0f, 1f) else null
        val short = n.shortText.orEmpty().trim().ifEmpty {
            if (kind == IslandKind.NAVIGATION) shortEta(title, text) else ""
        }
        val (actions, routes) = mapButtons(n.buttons, 2)
        val a = IslandActivity(
            id = id, kind = kind, glyph = if (kind == IslandKind.NAVIGATION) Glyph.NAV else Glyph.DOT,
            title = title.ifEmpty { n.appLabel }, subtitle = text.ifEmpty { n.appLabel }, compactText = short,
            progress = progress, clock = clock, actions = actions, pkg = n.pkg,
            accent = IslandColors.readable(n.color, IslandColors.BLUE),
        )
        return show(a, routes, "live|$title|$text|$progress|$short")
    }

    private fun replyRoute(b: NotifButton): String = if (b.wear) "reply:wear:${b.index}" else "reply:${b.index}"

    private fun message(n: NotifSnapshot, s: IslandSettings, id: String, title: String, text: String): Verdict {
        val last = n.messages.lastOrNull()
        val sender = last?.sender.orEmpty().trim()
        val who: String
        val body: String
        if (n.messaging && last != null) {
            who = if (n.groupConversation) (n.conversationTitle ?: title) else sender.ifEmpty { n.conversationTitle ?: title }
            body = if (n.groupConversation && sender.isNotEmpty()) "$sender: ${last.text}" else last.text
        } else {
            who = title
            body = text
        }
        if (who.isBlank() && body.isBlank()) return skip("empty message")
        val answer = n.buttons.firstOrNull { it.reply }?.takeIf { s.reply }
        val a = IslandActivity(
            id = id, kind = IslandKind.MESSAGE, glyph = Glyph.MESSAGE, title = who.ifBlank { n.appLabel },
            subtitle = n.appLabel, body = body, transientMs = MESSAGE_PEEK_MS, pkg = n.pkg,
            accent = IslandColors.GREEN, reply = answer != null,
        )
        return show(a, answer?.let { mapOf("reply" to replyRoute(it)) }.orEmpty(), "msg|${a.title}|$body|${last?.timeMs ?: n.postTimeMs}")
    }
}
