package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaExpiryTest {
    private fun session(state: Int, last: Long, since: Long, updated: Long = 0L) =
        SessionInfo("p", "T", "A", state, 0L, 0L, 1f, updated, 0L, last, stateSince = since)

    @Test
    fun aPassingStateThatNeverEndsLeavesTheIsland() {
        val buffering = session(6, last = 0L, since = 1_000L)
        assertEquals("p", MediaLogic.choose(listOf(buffering), 1_000L + 30_000L)?.pkg)
        assertNull(MediaLogic.choose(listOf(buffering), 1_000L + 30_001L))
        // A session that really plays is never aged out.
        val playing = session(3, last = 0L, since = 1_000L)
        assertEquals("p", MediaLogic.choose(listOf(playing), 1_000L + 3_600_000L)?.pkg)
        // An unknown start time keeps the old behaviour.
        assertEquals("p", MediaLogic.choose(listOf(session(6, 0L, 0L)), 99_999_999L)?.pkg)
    }

    @Test
    fun theNextCheckIsKnown() {
        assertNull(MediaLogic.wakeInMs(session(3, 0L, 1_000L), 5_000L))
        assertEquals(26_000L, MediaLogic.wakeInMs(session(6, 0L, 1_000L), 5_000L))
        assertEquals(0L, MediaLogic.wakeInMs(session(6, 0L, 1_000L), 100_000L))
        // Paused: the grace runs from the moment it was last active.
        assertEquals(35_000L, MediaLogic.wakeInMs(session(2, 10_000L, 0L), 20_000L))
        assertEquals(0L, MediaLogic.wakeInMs(session(2, 10_000L, 0L), 90_000L))
        assertTrue(MediaLogic.wakeInMs(session(2, 10_000L, 0L), 20_000L)!! <= MediaLogic.PAUSED_GRACE_MS)
    }

    @Test
    fun aTappedAlertStaysAsANormalActivityForAWhile() {
        val peek = IslandActivity("n:k", IslandKind.MESSAGE, Glyph.MESSAGE, "Ana", transientMs = 8_000L, autoExpand = true)
        val kept = IslandStack.promoted(peek, 20_000L)
        assertEquals(0L, kept.transientMs)
        assertEquals(20_000L, kept.lifetimeMs)
        assertEquals(false, kept.autoExpand)
        assertEquals(listOf("n:k"), IslandStack.ordered(listOf(kept)).map { it.id })
        // A normal activity is left as it is.
        val normal = IslandActivity("m", IslandKind.MEDIA, Glyph.NOTE, "Song")
        assertEquals(normal, IslandStack.promoted(normal, 20_000L))
    }

    @Test
    fun theMusicCardHasRoomForTheAlbumArt() {
        val music = IslandActivity("m", IslandKind.MEDIA, Glyph.NOTE, "Song", subtitle = "Band")
        val head = IslandGeometry.expandedBodyDp(music)
        // top + art tile + gap + bottom, with no seek bar and no controls.
        assertEquals(IslandMetrics.BODY_TOP_DP + IslandMetrics.MEDIA_ART_DP + IslandMetrics.GAP_DP + IslandMetrics.BODY_BOTTOM_DP, head, 0.01f)
    }
}
