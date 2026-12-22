package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockFallbackTest {
    private val own = "app.themelab.launcher"
    private val now = 1_000_000L
    private val on = IslandSettings(enabled = true)
    private val clock = NotifSnapshot(
        key = "k1", pkg = "com.google.android.deskclock", appLabel = "Clock", postTimeMs = now - 1_000L, ongoing = true, importance = 2,
    )

    private fun classify(n: NotifSnapshot) = NotifClassifier.classify(n, on, own, now)
    private fun needed(n: NotifSnapshot, s: IslandSettings = on) = ClockFallback.needed(n, s, classify(n))
    private fun shown(v: Verdict) = (v as Verdict.Show).classified

    @Test
    fun aClockNotificationThatCannotBeReadStillShows() {
        // What a stopwatch looks like when its views do not read back: no text, no chronometer, no category.
        assertTrue(classify(clock) is Verdict.Skip)
        assertTrue(needed(clock))
        val a = shown(ClockFallback.show(clock, null, now)).activity
        assertEquals(IslandKind.TIMER, a.kind)
        assertEquals("Clock", a.title)
        assertNull(a.clock)
        assertEquals("n:k1", a.id)
        assertEquals(0L, a.transientMs)
        assertFalse(a.autoExpand)
    }

    @Test
    fun aTimerThatLooksLikeAnAlarmBecomesATimer() {
        val timer = clock.copy(category = "alarm", buttons = listOf(NotifButton(0, "Pause"), NotifButton(1, "Add 1 min")))
        assertEquals(IslandKind.ALARM, shown(classify(timer)).activity.kind)
        assertTrue(needed(timer))
        val c = shown(ClockFallback.show(timer, 90_000L, now))
        assertEquals(90_000L, c.activity.clock!!.valueMs(now))
        assertEquals(2, c.activity.actions.size)
        assertEquals(mapOf("btn:0" to "btn:0", "btn:1" to "btn:1"), c.routes)
        // A ringing alarm keeps its alarm card.
        val ring = clock.copy(category = "alarm", title = "Alarm", buttons = listOf(NotifButton(0, "Snooze"), NotifButton(1, "Dismiss")))
        assertFalse(needed(ring))
    }

    @Test
    fun aGroupSummaryCountsOnlyWhenItCarriesTheTime() {
        val empty = clock.copy(groupSummary = true)
        assertFalse(needed(empty))
        val running = empty.copy(chrono = true, chronoCountDown = true, whenMs = now + 5_000L)
        assertTrue(needed(running))
        assertEquals(5_000L, shown(ClockFallback.show(running, null, now)).activity.clock!!.valueMs(now))
    }

    @Test
    fun theSafetyNetKeepsOut() {
        assertFalse(needed(clock.copy(ongoing = false, category = "event", title = "Upcoming alarm")))
        assertFalse(needed(clock.copy(pkg = "com.example.app")))
        assertFalse(needed(clock, on.copy(showTimers = false)))
        assertFalse(needed(clock, on.copy(blocked = setOf(clock.pkg))))
        // A timer that was read correctly is left as it is.
        assertFalse(needed(clock.copy(chrono = true, whenMs = now + 1_000L)))
    }
}
