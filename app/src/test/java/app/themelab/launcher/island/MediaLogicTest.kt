package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaLogicTest {
    private fun session(pkg: String, state: Int, last: Long) =
        SessionInfo(pkg, "T-$pkg", "A", state, 0L, 0L, 1f, 0L, 0L, last)

    @Test
    fun playingStates() {
        for (state in listOf(3, 4, 5, 6, 9, 10, 11)) assertTrue("state $state", MediaLogic.isPlaying(state))
        for (state in listOf(0, 1, 2, 7, 8)) assertFalse("state $state", MediaLogic.isPlaying(state))
    }

    @Test
    fun choosesTheSessionThatPlayedLast() {
        val a = session("a", 3, 100L)
        val b = session("b", 3, 200L)
        val c = session("c", 2, 300L)
        assertEquals("b", MediaLogic.choose(listOf(a, b, c), 1000L)?.pkg)
        assertEquals("c", MediaLogic.choose(listOf(c, session("d", 2, 250L)), 400L)?.pkg)
        assertEquals("c", MediaLogic.choose(listOf(c), 300L + 45_000L)?.pkg)
        assertNull(MediaLogic.choose(listOf(c), 300L + 45_001L))
        assertNull(MediaLogic.choose(listOf(session("e", 1, 0L), session("f", 0, 0L)), 10L))
        assertNull(MediaLogic.choose(emptyList(), 0L))
    }

    @Test
    fun controlsFollowTheSupportedActions() {
        assertEquals(listOf("prev", "toggle", "next"), MediaLogic.controls(16L or 32L or 512L, true).map { it.id })
        assertEquals(listOf("toggle"), MediaLogic.controls(0L, true).map { it.id })
        assertEquals(Glyph.PAUSE, MediaLogic.controls(0L, true)[0].glyph)
        assertEquals(Glyph.PLAY, MediaLogic.controls(0L, false)[0].glyph)
        assertEquals(listOf("toggle", "next"), MediaLogic.controls(32L, false).map { it.id })
    }

    @Test
    fun activityFromASession() {
        val info = SessionInfo("p.q", "", "", 3, 5_000L, 200_000L, 1f, 10L, 16L, 10L, appLabel = "Spotify")
        val a = MediaLogic.activity(info, 3, 0xFF112233.toInt())
        assertEquals("media", a.id)
        assertEquals(IslandKind.MEDIA, a.kind)
        assertEquals("Spotify", a.title)
        assertEquals("Spotify", a.subtitle)
        assertEquals(MediaSpec(true, 5_000L, 200_000L, 1f, 10L), a.media)
        assertEquals(listOf("prev", "toggle"), a.actions.map { it.id })
        assertEquals(3, a.artVersion)
        assertEquals(0xFF112233.toInt(), a.accent)
        val named = MediaLogic.activity(info.copy(title = "Song", artist = "Band"), 0, 0)
        assertEquals("Song", named.title)
        assertEquals("Band", named.subtitle)
        assertEquals("Now playing", MediaLogic.activity(info.copy(appLabel = ""), 0, 0).title)
        assertTrue(MediaLogic.activity(info.copy(actions = 256L), 0, 0).media!!.seekable)
        assertFalse(a.media!!.seekable)
        assertFalse(MediaLogic.activity(info.copy(state = 2), 0, 0).media!!.playing)
    }

    @Test
    fun accentColourFromArtwork() {
        assertEquals(0xFFFF0000.toInt(), MediaLogic.accentFromPixels(IntArray(16) { 0xFFFF0000.toInt() }))
        // Dark blue (128) is lifted to full brightness (255).
        assertEquals(0xFF0000FF.toInt(), MediaLogic.accentFromPixels(IntArray(16) { 0xFF000080.toInt() }))
        // Grey and empty artwork give white.
        assertEquals(0xFFFFFFFF.toInt(), MediaLogic.accentFromPixels(IntArray(16) { 0xFF646464.toInt() }))
        assertEquals(0xFFFFFFFF.toInt(), MediaLogic.accentFromPixels(IntArray(0)))
        // A vivid colour outweighs grey.
        assertEquals(
            0xFFFF0000.toInt(),
            MediaLogic.accentFromPixels(IntArray(10) { if (it < 5) 0xFFFF0000.toInt() else 0xFF646464.toInt() }),
        )
    }
}
