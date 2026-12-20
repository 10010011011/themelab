package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifIndicatorTest {
    private val own = "app.themelab.launcher"
    private val now = 1_000_000L
    private val on = IslandSettings(enabled = true)
    private val n = NotifSnapshot(
        key = "k1", pkg = "com.example.app", appLabel = "Example", postTimeMs = now,
        title = "Hello", text = "A line of text", importance = 3,
    )

    private fun counts(x: NotifSnapshot, s: IslandSettings = on) = NotifIndicator.counts(x, s, own)

    @Test
    fun anOrdinaryAudibleNotificationCounts() {
        assertTrue(counts(n))
        assertTrue(counts(n.copy(category = "msg", messaging = true)))
        assertTrue(counts(n.copy(importance = NotifSnapshot.UNKNOWN_IMPORTANCE)))
        // Silent ones and ones that Do Not Disturb silenced wait in the shade too.
        assertTrue(counts(n.copy(importance = 2)))
        assertTrue(counts(n.copy(suppressed = true)))
    }

    @Test
    fun thingsTheIslandShowsAnotherWayOrNotAtAllDoNotCount() {
        assertFalse(counts(n, on.copy(showIndicator = false)))
        assertFalse(counts(n.copy(pkg = own)))
        assertFalse(counts(n.copy(pkg = "android")))
        assertFalse(counts(n.copy(pkg = "com.android.systemui")))
        assertFalse(counts(n, on.copy(blocked = setOf("com.example.app"))))
        assertFalse(counts(n.copy(ongoing = true)))
        assertFalse(counts(n.copy(groupSummary = true)))
        assertFalse(counts(n.copy(mediaSession = true)))
        assertFalse(counts(n.copy(callType = 1)))
        assertFalse(counts(n.copy(category = "call")))
        assertFalse(counts(n.copy(category = "progress")))
        assertFalse(counts(n.copy(title = " ", text = null)))
        assertFalse(counts(n.copy(importance = 1)))
        assertFalse(counts(n.copy(importance = 0)))
    }

    @Test
    fun oneActivityStandsForAllWaitingNotificationsAndHoldsNoText() {
        assertNull(NotifIndicator.activity(emptyList()))
        val one = NotifIndicator.activity(listOf(NotifIndicator.Entry("a.pkg", "Mail", 5L)))!!
        assertEquals(NotifIndicator.ID, one.id)
        assertEquals(IslandKind.NOTIFICATION, one.kind)
        assertEquals("1 notification", one.title)
        assertEquals("1", one.compactText)
        assertEquals("Mail", one.body)
        assertEquals("a.pkg", one.pkg)
        assertEquals(0L, one.transientMs)

        val many = NotifIndicator.activity(
            listOf(
                NotifIndicator.Entry("a.pkg", "Mail", 1L), NotifIndicator.Entry("b.pkg", "Chat", 3L),
                NotifIndicator.Entry("c.pkg", "News", 2L), NotifIndicator.Entry("d.pkg", "Shop", 0L),
                NotifIndicator.Entry("b.pkg", "Chat", 4L),
            ),
        )!!
        assertEquals("5 notifications", many.title)
        assertEquals("5", many.compactText)
        // Newest app first, each app once, three names at most.
        assertEquals("Chat, News, Mail +1", many.body)
        assertEquals("b.pkg", many.pkg)
    }

    @Test
    fun theCountStopsAt99() {
        val many = (1..120).map { NotifIndicator.Entry("p$it", "App $it", it.toLong()) }
        assertEquals("99+", NotifIndicator.activity(many)!!.compactText)
        assertEquals("120 notifications", NotifIndicator.activity(many)!!.title)
    }

    @Test
    fun theMarkerFollowsItsOwnSwitchAndAppRules() {
        val marker = NotifIndicator.activity(listOf(NotifIndicator.Entry("a.pkg", "Mail", 5L)))!!
        assertTrue(IslandStack.allowed(marker, on))
        assertFalse(IslandStack.allowed(marker, on.copy(showIndicator = false)))
        assertTrue(IslandStack.allowed(marker, on.copy(showOther = false)))
        assertFalse(IslandStack.allowed(marker.copy(id = "n:other"), on))
        assertTrue(IslandStack.allowed(marker.copy(id = "n:other"), on.copy(showOther = true)))
        assertFalse(IslandStack.allowed(marker, on.copy(blocked = setOf("a.pkg"))))
    }

    @Test
    fun theMarkerShowsAsASmallPillWithTheCount() {
        val d = 2.75f
        val lay = IslandGeometry.layout(CutoutRect(505, 30, 575, 100), 1080, d, on)
        val marker = NotifIndicator.activity(listOf(NotifIndicator.Entry("a.pkg", "Mail", 5L)))!!
        val p = IslandPresenter.present(IslandUiState(listOf(marker)), on, lay, 1080 / d, true, now)
        assertEquals(PresentationKind.COLLAPSED, p.kind)
        assertEquals(NotifIndicator.ID, p.compact.left?.id)
        // A music player outranks it, and the marker takes the other side of the camera.
        val music = IslandActivity("m", IslandKind.MEDIA, Glyph.NOTE, "Song", postedAt = 9L)
        val two = IslandPresenter.present(IslandUiState(listOf(marker, music)), on, lay, 1080 / d, true, now)
        assertEquals("m", two.compact.left?.id)
        assertEquals(NotifIndicator.ID, two.compact.right?.id)
    }
}
