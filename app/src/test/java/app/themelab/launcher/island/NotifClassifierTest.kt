package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifClassifierTest {
    private val own = "app.themelab.launcher"
    private val now = 1_000_000L
    private val on = IslandSettings(enabled = true, popMessages = true)
    private val base = NotifSnapshot(key = "k1", pkg = "com.example.app", appLabel = "Example", postTimeMs = now - 1_000L)
    private val clockApp = base.copy(pkg = "com.google.android.deskclock", appLabel = "Clock")

    private fun classify(n: NotifSnapshot, s: IslandSettings = on, peek: Boolean = true) =
        NotifClassifier.classify(n, s, own, now, peek)

    private fun shown(v: Verdict): Classified = (v as Verdict.Show).classified

    private fun skipped(v: Verdict): String = (v as Verdict.Skip).reason

    private fun message(vararg lines: NotifMessage) = base.copy(
        pkg = "com.whatsapp", appLabel = "WhatsApp", category = "msg", messaging = true,
        messages = lines.toList(), importance = 4,
    )

    @Test
    fun aRunningTimerInTheClockAppBecomesATimer() {
        val n = clockApp.copy(
            ongoing = true, category = "alarm", title = "Timer", chrono = true, chronoCountDown = true,
            whenMs = now + 300_000L, buttons = listOf(NotifButton(0, "Pause"), NotifButton(1, "Delete")),
        )
        val c = shown(classify(n))
        val a = c.activity
        assertEquals(IslandKind.TIMER, a.kind)
        assertEquals("n:k1", a.id)
        assertEquals(ClockSpec(now + 300_000L, true), a.clock)
        assertEquals(300_000L, a.clock!!.valueMs(now))
        assertEquals("Timer", a.title)
        assertEquals("Clock", a.subtitle)
        assertEquals(IslandColors.ORANGE, a.accent)
        assertEquals(listOf(Glyph.PAUSE, Glyph.STOP), a.actions.map { it.glyph })
        assertEquals(mapOf("btn:0" to "btn:0", "btn:1" to "btn:1"), c.routes)
        assertEquals(0L, a.transientMs)
        assertFalse(a.autoExpand)
    }

    @Test
    fun aStopwatchCountsUpAndAPausedOneKeepsItsTime() {
        val running = clockApp.copy(ongoing = true, title = "Stopwatch", chrono = true, whenMs = now - 65_000L)
        val a = shown(classify(running)).activity
        assertEquals(ClockSpec(now - 65_000L, false), a.clock)
        assertEquals("1:05", IslandFormat.clock(a.clock!!.valueMs(now)))

        val paused = clockApp.copy(ongoing = true, category = "stopwatch", title = "Stopwatch", text = "Paused 0:12")
        val p = shown(classify(paused)).activity
        assertEquals(ClockSpec(0L, false, running = false, frozenMs = 12_000L), p.clock)
        assertEquals("Paused 0:12", p.subtitle)
    }

    @Test
    fun aRingingAlarmOpensTheCard() {
        val n = clockApp.copy(
            category = "alarm", title = "Alarm", text = "7:00",
            buttons = listOf(NotifButton(0, "Snooze"), NotifButton(1, "Dismiss")),
        )
        val a = shown(classify(n)).activity
        assertEquals(IslandKind.ALARM, a.kind)
        assertTrue(a.autoExpand)
        assertEquals(listOf("Snooze", "Dismiss"), a.actions.map { it.label })
        assertEquals(listOf(true, false), a.actions.map { it.text })
        assertTrue(skipped(classify(clockApp.copy(category = "event", title = "Upcoming alarm"))).contains("not a timer"))
        assertEquals("timers are off", skipped(classify(n, on.copy(showTimers = false))))
    }

    @Test
    fun aTimerDrawnInTheAppsOwnViewsStillGetsAName() {
        // The clock app draws its timer in custom views; the listener reads the chronometer out of them.
        val countDown = clockApp.copy(
            ongoing = true, category = "alarm", chrono = true, chronoCountDown = true, whenMs = now + 90_000L,
        )
        val t = shown(classify(countDown)).activity
        assertEquals(IslandKind.TIMER, t.kind)
        assertEquals("Timer", t.title)
        assertEquals(90_000L, t.clock!!.valueMs(now))
        val up = countDown.copy(chronoCountDown = false, whenMs = now - 4_000L)
        assertEquals("Stopwatch", shown(classify(up)).activity.title)
    }

    @Test
    fun aClockThatOffersResumeIsStopped() {
        val post = now - 5_000L
        val n = clockApp.copy(
            postTimeMs = post, ongoing = true, chrono = true, chronoCountDown = true, whenMs = post + 120_000L,
            buttons = listOf(NotifButton(0, "Resume"), NotifButton(1, "Reset")),
        )
        val clock = shown(classify(n)).activity.clock!!
        assertFalse(clock.running)
        assertEquals(120_000L, clock.valueMs(now))
        val running = n.copy(buttons = listOf(NotifButton(0, "Pause")))
        assertTrue(shown(classify(running)).activity.clock!!.running)
    }

    @Test
    fun anEmptyClockNotificationIsNotAnAlarm() {
        val n = clockApp.copy(category = "alarm")
        assertTrue(skipped(classify(n)).contains("without text"))
        val ring = n.copy(title = "Alarm", buttons = listOf(NotifButton(0, "Dismiss")))
        assertTrue(shown(classify(ring)).activity.autoExpand)
        assertFalse(shown(classify(ring, peek = false)).activity.autoExpand)
    }

    @Test
    fun aNewMessageBecomesAShortPeek() {
        val n = message(NotifMessage("Alex", "Hi there", now - 2_000L))
        val c = shown(classify(n))
        assertEquals(IslandKind.MESSAGE, c.activity.kind)
        assertEquals("Alex", c.activity.title)
        assertEquals("Hi there", c.activity.body)
        assertEquals("WhatsApp", c.activity.subtitle)
        assertEquals(NotifClassifier.MESSAGE_PEEK_MS, c.activity.transientMs)
        assertEquals("msg|Alex|Hi there|${now - 2_000L}", c.signature)

        val group = n.copy(
            groupConversation = true, conversationTitle = "Family",
            messages = listOf(NotifMessage("Mom", "dinner at 7", now - 1_000L)),
        )
        val g = shown(classify(group)).activity
        assertEquals("Family", g.title)
        assertEquals("Mom: dinner at 7", g.body)

        val plain = base.copy(category = "msg", title = "Sam", text = "Call me", importance = 3)
        assertEquals("Sam", shown(classify(plain)).activity.title)
        assertEquals("Call me", shown(classify(plain)).activity.body)
    }

    @Test
    fun oldSilentOrSilencedMessagesDoNotPeek() {
        val n = message(NotifMessage("Alex", "Hi", now - 2_000L))
        assertTrue(skipped(classify(n.copy(postTimeMs = now - 60_000L))).startsWith("not a new message"))
        assertTrue(skipped(classify(n, peek = false)).startsWith("not a new message"))
        assertTrue(skipped(classify(n.copy(importance = 2))).startsWith("low importance"))
        assertTrue(skipped(classify(n.copy(importance = 1))).startsWith("low importance"))
        assertEquals("silenced by Do Not Disturb", skipped(classify(n.copy(suppressed = true))))
        assertEquals("messages are off", skipped(classify(n, on.copy(showMessages = false))))
        assertEquals("empty message", skipped(classify(base.copy(category = "msg", importance = 3))))
        assertTrue(classify(n.copy(importance = 3)) is Verdict.Show)
        assertTrue(classify(n.copy(importance = NotifSnapshot.UNKNOWN_IMPORTANCE)) is Verdict.Show)
    }

    @Test
    fun anIncomingCallOpensTheCardWithAnswerAndDecline() {
        val n = base.copy(
            pkg = "com.google.android.dialer", appLabel = "Phone", category = "call", callType = 1,
            title = "Sam", callAnswer = true, callDecline = true,
        )
        val c = shown(classify(n))
        val a = c.activity
        assertEquals(IslandKind.CALL, a.kind)
        assertTrue(a.autoExpand)
        assertEquals("Sam", a.title)
        assertEquals("Incoming call", a.subtitle)
        assertEquals(listOf("decline", "answer"), a.actions.map { it.id })
        assertEquals(listOf(ActionStyle.NEGATIVE, ActionStyle.POSITIVE), a.actions.map { it.style })
        assertEquals(mapOf("decline" to "call:decline", "answer" to "call:answer"), c.routes)
        assertEquals("calls are off", skipped(classify(n, on.copy(showCalls = false))))

        val byButtons = base.copy(category = "call", title = "Bob", buttons = listOf(NotifButton(0, "Decline"), NotifButton(1, "Answer")))
        assertEquals(mapOf("decline" to "btn:0", "answer" to "btn:1"), shown(classify(byButtons)).routes)
    }

    @Test
    fun anOngoingCallShowsItsDurationAndAnEndButton() {
        val n = base.copy(
            category = "call", callType = 2, title = "Sam", ongoing = true, chrono = true,
            whenMs = now - 30_000L, callHangUp = true,
        )
        val c = shown(classify(n))
        assertFalse(c.activity.autoExpand)
        assertEquals(30_000L, c.activity.clock!!.valueMs(now))
        assertEquals(listOf("hangup"), c.activity.actions.map { it.id })
        assertEquals(mapOf("hangup" to "call:hangup"), c.routes)
    }

    @Test
    fun navigationKeepsTheEstimateInTheCompactPill() {
        val n = base.copy(
            pkg = "com.google.android.apps.maps", appLabel = "Maps", category = "navigation", ongoing = true,
            title = "Turn left onto Elm St", text = "12 min \u00b7 5.0 km", color = 0xFF4285F4.toInt(),
        )
        val a = shown(classify(n)).activity
        assertEquals(IslandKind.NAVIGATION, a.kind)
        assertEquals("12 min", a.compactText)
        assertEquals("Turn left onto Elm St", a.title)
        assertEquals(0xFF4285F4.toInt(), a.accent)
        assertEquals("live updates are off", skipped(classify(n, on.copy(showLive = false))))
        assertEquals("250 m", NotifClassifier.shortEta("250 m to turn"))
        assertEquals("5.0 km", NotifClassifier.shortEta("no digits", "5.0 km left"))
        assertEquals("", NotifClassifier.shortEta("no numbers"))
    }

    @Test
    fun liveUpdatesFromKnownPromotedAndChosenApps() {
        val ride = base.copy(
            pkg = "com.ubercab", appLabel = "Uber", ongoing = true, title = "Arriving in 3 min", text = "Toyota Camry",
            shortText = "3 min", chrono = true, chronoCountDown = true, whenMs = now + 180_000L,
        )
        val r = shown(classify(ride)).activity
        assertEquals(IslandKind.LIVE, r.kind)
        assertEquals("3 min", r.compactText)
        assertEquals(ClockSpec(now + 180_000L, true), r.clock)
        assertEquals(IslandColors.BLUE, r.accent)

        val flight = base.copy(ongoing = true, promoted = true, title = "Flight 117", text = "Boarding", progress = 25, progressMax = 100)
        assertEquals(0.25f, shown(classify(flight)).activity.progress!!, 0.0001f)

        val parking = base.copy(ongoing = true, title = "Parking", text = "1h left")
        assertEquals("not an island activity", skipped(classify(parking, on.copy(showActive = false))))
        assertEquals(IslandKind.ACTIVE, shown(classify(parking)).activity.kind)
        assertEquals(IslandKind.LIVE, shown(classify(parking, on.copy(liveApps = setOf("com.example.app")))).activity.kind)

        assertEquals(IslandColors.BLUE, shown(classify(flight.copy(color = 0xFF101010.toInt()))).activity.accent)
        assertEquals(0xFFFF9500.toInt(), shown(classify(flight.copy(color = 0xFFFF9500.toInt()))).activity.accent)
    }

    @Test
    fun otherAppsTimersAndRecorders() {
        val workout = base.copy(ongoing = true, chrono = true, whenMs = now - 5_000L, title = "Workout")
        val a = shown(classify(workout)).activity
        assertEquals(IslandKind.TIMER, a.kind)
        assertEquals(ClockSpec(now - 5_000L, false), a.clock)
        assertEquals("Example", a.subtitle)
        assertEquals(Glyph.TIMER, a.glyph)
        assertEquals("timers are off", skipped(classify(workout, on.copy(showTimers = false))))

        val rec = shown(classify(workout.copy(pkg = "com.google.android.apps.recorder", title = ""))).activity
        assertEquals("Recording", rec.title)
        assertEquals(IslandColors.RED, rec.accent)
        assertEquals(Glyph.DOT, rec.glyph)
    }

    @Test
    fun downloadsAreAQuietChipUntilTheProgressCardIsSwitchedOn() {
        val dl = base.copy(pkg = "com.android.chrome", ongoing = true, progress = 45, progressMax = 100, title = "Download")
        // Without the progress card a download is a quiet chip, not a pop-up.
        assertEquals(IslandKind.ACTIVE, shown(classify(dl)).activity.kind)
        assertEquals("not an island activity", skipped(classify(dl, on.copy(showActive = false))))
        val a = shown(classify(dl, on.copy(showProgress = true))).activity
        assertEquals(IslandKind.LIVE, a.kind)
        assertEquals(0.45f, a.progress!!, 0.0001f)
    }

    @Test
    fun otherNotificationsPeekOnlyWhenSwitchedOn() {
        val n = base.copy(title = "Sale", text = "50% off", importance = 3)
        assertEquals("not an island activity", skipped(classify(n)))
        val a = shown(classify(n, on.copy(showOther = true))).activity
        assertEquals(IslandKind.NOTIFICATION, a.kind)
        assertEquals("Sale", a.title)
        assertEquals("50% off", a.body)
        assertEquals("Example", a.subtitle)
        assertEquals(NotifClassifier.OTHER_PEEK_MS, a.transientMs)
        assertEquals("not a new notification", skipped(classify(n.copy(postTimeMs = now - 60_000L), on.copy(showOther = true))))
    }

    @Test
    fun systemBlockedGroupedAndMediaNotificationsAreSkipped() {
        assertEquals("system notification", skipped(classify(base.copy(pkg = own))))
        assertEquals("system notification", skipped(classify(base.copy(pkg = "android"))))
        assertEquals("system notification", skipped(classify(base.copy(pkg = "com.android.systemui"))))
        assertEquals("app is blocked", skipped(classify(base, on.copy(blocked = setOf("com.example.app")))))
        assertEquals("group summary", skipped(classify(base.copy(groupSummary = true))))
        assertTrue(skipped(classify(base.copy(mediaSession = true, ongoing = true))).startsWith("media notification"))
    }

    @Test
    fun buttonTitlesPickTheirGlyphs() {
        assertEquals(Glyph.PAUSE, ButtonGlyphs.pick("Pause").glyph)
        assertEquals(Glyph.PLAY, ButtonGlyphs.pick("Resume").glyph)
        assertEquals(Glyph.STOP, ButtonGlyphs.pick("Stop").glyph)
        assertEquals(Glyph.STOP, ButtonGlyphs.pick("Reset").glyph)
        assertEquals(Glyph.NEXT, ButtonGlyphs.pick("Next").glyph)
        assertEquals(Glyph.PREV, ButtonGlyphs.pick("Previous").glyph)
        assertEquals(Glyph.PLUS, ButtonGlyphs.pick("+1:00").glyph)
        assertEquals(Glyph.DOT, ButtonGlyphs.pick("Add 1:00").glyph)
        assertEquals(Glyph.DOT, ButtonGlyphs.pick("Dauer").glyph)
        assertTrue(ButtonGlyphs.matches("Hang up", "hang"))
        assertFalse(ButtonGlyphs.matches("Answer", "decline"))
    }

    @Test
    fun appColoursMustBeReadableOnBlack() {
        assertEquals(IslandColors.BLUE, IslandColors.readable(0, IslandColors.BLUE))
        assertEquals(IslandColors.BLUE, IslandColors.readable(0xFF101010.toInt(), IslandColors.BLUE))
        assertEquals(0xFFFF9500.toInt(), IslandColors.readable(0xFFFF9500.toInt(), IslandColors.BLUE))
        assertEquals(0xFFFF9500.toInt(), IslandColors.readable(0x80FF9500.toInt(), IslandColors.BLUE))
        assertNull(null)
    }
}
