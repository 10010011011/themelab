package app.themelab.launcher.island

import app.themelab.launcher.data.AgendaEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What phase one added to the island: privacy, modes, calendar, replies, dots, and the pill at rest. */
class PhaseOneIslandTest {
    private val on = IslandSettings(enabled = true)
    private val now = 1_000_000_000L
    private val own = "app.themelab.launcher"
    private val chat = NotifSnapshot(
        key = "k", pkg = "com.chat", appLabel = "Chat", postTimeMs = now - 500L, category = "msg", messaging = true, importance = 4, title = "Sam", text = "Hi",
        messages = listOf(NotifMessage("Sam", "Hi", now - 500L)), buttons = listOf(NotifButton(0, "Mark as read"), NotifButton(1, "Reply", reply = true)),
    )

    @Test
    fun everySourceHasItsSwitch() {
        fun shown(a: IslandActivity, s: IslandSettings) = IslandStack.allowed(a, s)
        assertTrue(shown(SystemEvents.microphone(), on))
        assertFalse(shown(SystemEvents.microphone(), on.copy(showCamera = false)))
        assertFalse(shown(SystemEvents.torch(), on.copy(showTorch = false)))
        assertFalse(shown(SystemEvents.mode(SystemEvents.Mode.SILENCE, true), on.copy(showModes = false)))
        val event = AgendaLogic.activity(AgendaEvent(1, "Standup", now, now + 1, false))
        assertTrue("the calendar has its own switch and does not follow live updates", shown(event, on.copy(showLive = false)))
        assertFalse(shown(event, on.copy(showCalendar = false)))
    }

    @Test
    fun headphonesSayHowFullTheyAre() {
        assertEquals("80%", SystemEvents.connected(SystemEvents.Link.BLUETOOTH, "Buds", 80).compactText)
        assertEquals("", SystemEvents.connected(SystemEvents.Link.BLUETOOTH, "Buds").compactText)
    }

    @Test
    fun theCalendarCountsDownFromTenMinutesBefore() {
        val soon = AgendaEvent(1, "Standup", now + 9 * 60_000L, now + 30 * 60_000L, false)
        val later = AgendaEvent(2, "Lunch", now + 60 * 60_000L, now + 120 * 60_000L, false)
        val birthday = AgendaEvent(3, "Birthday", now, now + 1, true)
        assertEquals(soon, AgendaLogic.due(listOf(birthday, later, soon), now))
        assertNull(AgendaLogic.due(listOf(birthday, later), now))
        assertEquals("gone a minute after it began", null, AgendaLogic.due(listOf(soon), soon.begin + 60_000L))
        assertEquals("wakes when lunch comes within ten minutes", 50 * 60_000L, AgendaLogic.wakeIn(listOf(birthday, later), now))
        assertNull(AgendaLogic.wakeIn(emptyList(), now))
        assertEquals(9 * 60_000L, AgendaLogic.activity(soon).clock!!.valueMs(now))
    }

    @Test
    fun aMessageWithAnAnswerFieldCanBeAnswered() {
        val s = on.copy(popMessages = true)
        val c = (NotifClassifier.classify(chat, s, own, now) as Verdict.Show).classified
        assertTrue(c.activity.reply)
        assertEquals("the button with the field, not the first one", "reply:1", c.routes["reply"])
        val plain = IslandGeometry.expandedBodyDp(c.activity.copy(reply = false))
        assertEquals(plain + IslandMetrics.REPLY_H_DP, IslandGeometry.expandedBodyDp(c.activity), 0.01f)
        assertFalse((NotifClassifier.classify(chat, s.copy(reply = false), own, now) as Verdict.Show).classified.activity.reply)
        assertFalse((NotifClassifier.classify(chat.copy(buttons = emptyList()), s, own, now) as Verdict.Show).classified.activity.reply)
    }

    @Test
    fun dotsFollowWhatWaitsAndWhatTheUserAllowed() {
        assertTrue(NotifIndicator.dot(chat, true, own))
        assertFalse("badges are off for this channel", NotifIndicator.dot(chat, false, own))
        assertFalse(NotifIndicator.dot(chat.copy(ongoing = true), true, own))
        assertFalse(NotifIndicator.dot(chat.copy(groupSummary = true), true, own))
        assertFalse(NotifIndicator.dot(chat.copy(importance = 1), true, own))
        assertTrue("silent ones wait too", NotifIndicator.dot(chat.copy(importance = 2), true, own))
    }

    @Test
    fun thePillAtRestGrowsForDateAndBattery() {
        val lay = IslandGeometry.layout(CutoutRect(505, 30, 575, 100), 1080, 2.75f, on)
        fun rest(s: IslandSettings, calibrating: Boolean = false) = IslandPresenter.present(IslandUiState(), s, lay, 393f, true, now, calibrating)
        val bare = rest(on.copy(idlePill = true))
        val info = rest(on.copy(idlePill = true, idleInfo = true))
        assertEquals(PresentationKind.IDLE, info.kind)
        assertTrue(info.widthDp > bare.widthDp + 60f)
        assertEquals("the guide shows the plain pill", bare.widthDp, rest(on.copy(idlePill = true, idleInfo = true), calibrating = true).widthDp, 0.01f)
    }

    @Test
    fun theNewSettingsSurviveTheFileAndOldFilesGetTheDefaults() {
        val s = on.copy(showTorch = false, showModes = false, showCalendar = false, reply = false, hideFullscreen = false, idleInfo = true)
        assertEquals(s, IslandSettingsCodec.decode(IslandSettingsCodec.encode(s)))
        val old = IslandSettingsCodec.decode("themelab-island v1\nlayoutRev=2\nenabled=1\n")!!
        assertEquals(on, old)
    }
}
