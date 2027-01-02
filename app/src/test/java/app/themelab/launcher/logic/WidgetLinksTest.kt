package app.themelab.launcher.logic

import app.themelab.launcher.island.SessionInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetLinksTest {
    private fun session(pkg: String, state: Int, lastActive: Long) = SessionInfo(
        pkg = pkg, title = pkg, artist = "a", state = state,
        positionMs = 0L, durationMs = 100_000L, speed = 1f, updatedAt = lastActive,
        actions = 0L, lastActive = lastActive,
    )

    @Test fun defaultsToSonoraAndGoogleWeatherWhenInstalled() {
        val installed = setOf(WidgetLinks.SONORA_PKG, "com.google.android.apps.weather", "com.spotify.music")
        assertEquals(WidgetLinks.SONORA_PKG, WidgetLinks.resolvePkg(WidgetTarget.MUSIC, emptyMap(), installed))
        assertEquals("com.google.android.apps.weather", WidgetLinks.resolvePkg(WidgetTarget.WEATHER, emptyMap(), installed))
        assertEquals("com.spotify.music", WidgetLinks.resolvePkg(WidgetTarget.MUSIC, mapOf("music" to "com.spotify.music"), installed))
    }

    @Test fun fallsBackGracefullyWhenUninstalled() {
        val installed = setOf("org.breezyweather")
        assertNull(WidgetLinks.resolvePkg(WidgetTarget.MUSIC, mapOf("music" to "com.missing.app"), installed))
        assertEquals("org.breezyweather", WidgetLinks.resolvePkg(WidgetTarget.WEATHER, emptyMap(), installed))
    }

    @Test fun prefersLinkedMusicSessionOverOtherActiveApps() {
        val other = session("com.google.android.youtube", state = 3, lastActive = 9_000L)
        val sonoraPaused = session(WidgetLinks.SONORA_PKG, state = 2, lastActive = 4_000L)
        val picked = WidgetLinks.pickSession(listOf(other, sonoraPaused), WidgetLinks.SONORA_PKG, 10_000L)
        assertEquals(WidgetLinks.SONORA_PKG, picked?.pkg)
        assertEquals("com.google.android.youtube", WidgetLinks.pickSession(listOf(other, sonoraPaused), null, 10_000L)?.pkg)
        assertNull(WidgetLinks.pickSession(listOf(other), WidgetLinks.SONORA_PKG, 10_000L))
    }
}
