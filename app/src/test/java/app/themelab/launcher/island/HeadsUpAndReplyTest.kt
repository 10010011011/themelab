package app.themelab.launcher.island

import app.themelab.launcher.system.ShizukuCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadsUpAndReplyTest {
    private val now = 1_000_000_000L
    private val own = "app.themelab.launcher"

    @Test fun headsUpSuppressesOnlyWhenIslandAndListenerAreActiveOutsideFullscreen() {
        assertTrue(HeadsUpLogic.wantSuppressed(islandEnabled = true, suppressHeadsUp = true, listenerConnected = true, fullscreen = false))
        assertFalse(HeadsUpLogic.wantSuppressed(islandEnabled = false, suppressHeadsUp = true, listenerConnected = true, fullscreen = false))
        assertFalse(HeadsUpLogic.wantSuppressed(islandEnabled = true, suppressHeadsUp = false, listenerConnected = true, fullscreen = false))
        assertFalse(HeadsUpLogic.wantSuppressed(islandEnabled = true, suppressHeadsUp = true, listenerConnected = false, fullscreen = false))
        assertFalse(HeadsUpLogic.wantSuppressed(islandEnabled = true, suppressHeadsUp = true, listenerConnected = true, fullscreen = true))
    }

    @Test fun headsUpTracksOwnershipSoUserPreferencesAreRespected() {
        // User has heads-up on (1), island wants to suppress -> write 0 and mark owned.
        assertEquals(0 to true, HeadsUpLogic.nextState(currentGlobal = 1, weDisabled = false, wantSuppress = true))
        // Already off (0) and ThemeLab didn't do it -> do not claim ownership.
        assertEquals(null to false, HeadsUpLogic.nextState(currentGlobal = 0, weDisabled = false, wantSuppress = true))
        // Already off (0) and ThemeLab owns it -> no write, keep ownership.
        assertEquals(null to true, HeadsUpLogic.nextState(currentGlobal = 0, weDisabled = true, wantSuppress = true))
        // External toggle turned it back on while ThemeLab still wants suppression -> write 0 again.
        assertEquals(0 to true, HeadsUpLogic.nextState(currentGlobal = 1, weDisabled = true, wantSuppress = true))
        // Island stops / setting turned off while ThemeLab owns it -> restore 1 and clear ownership.
        assertEquals(1 to false, HeadsUpLogic.nextState(currentGlobal = 0, weDisabled = true, wantSuppress = false))
        // Island stops while user turned it off themselves -> leave it alone.
        assertEquals(null to false, HeadsUpLogic.nextState(currentGlobal = 0, weDisabled = false, wantSuppress = false))
    }

    @Test fun suppressHeadsUpPersistsAndDefaultsOnForOlderFiles() {
        val off = IslandSettings(enabled = true, suppressHeadsUp = false)
        assertEquals(off, IslandSettingsCodec.decode(IslandSettingsCodec.encode(off)))
        val old = IslandSettingsCodec.decode("themelab-island v1\nlayoutRev=2\nenabled=1\n")!!
        assertTrue(old.suppressHeadsUp)
    }

    @Test fun nonMessagingNotificationWithRemoteInputGetsInlineReply() {
        val n = NotifSnapshot(
            key = "slack-1", pkg = "com.slack", appLabel = "Slack", postTimeMs = now - 500L,
            importance = 4, title = "#design", text = "Ship it?",
            buttons = listOf(NotifButton(0, "Mark read"), NotifButton(1, "Reply", reply = true)),
        )
        val res = NotifClassifier.classify(n, IslandSettings(enabled = true, showOther = true), own, now) as Verdict.Show
        assertTrue(res.classified.activity.reply)
        assertEquals("reply:1", res.classified.routes["reply"])

        val disabled = NotifClassifier.classify(n, IslandSettings(enabled = true, showOther = true, reply = false), own, now) as Verdict.Show
        assertFalse(disabled.classified.activity.reply)
        assertNull(disabled.classified.routes["reply"])
    }

    @Test fun wearableExtenderReplyUsesWearRoute() {
        val chat = NotifSnapshot(
            key = "wa-1", pkg = "com.whatsapp", appLabel = "WhatsApp", postTimeMs = now - 500L,
            category = "msg", messaging = true, importance = 4, title = "Sam", text = "Hey",
            messages = listOf(NotifMessage("Sam", "Hey", now - 500L)),
            buttons = listOf(NotifButton(0, "Mute"), NotifButton(0, "Reply", reply = true, wear = true)),
        )
        val res = NotifClassifier.classify(chat, IslandSettings(enabled = true, popMessages = true), own, now) as Verdict.Show
        assertTrue(res.classified.activity.reply)
        assertEquals("reply:wear:0", res.classified.routes["reply"])
    }

    @Test fun shizukuHeadsUpCommandUsesFixedArguments() {
        assertEquals(listOf("settings", "put", "global", "heads_up_notifications_enabled", "0"), ShizukuCommands.setHeadsUp(false))
        assertEquals(listOf("settings", "put", "global", "heads_up_notifications_enabled", "1"), ShizukuCommands.setHeadsUp(true))
    }
}
