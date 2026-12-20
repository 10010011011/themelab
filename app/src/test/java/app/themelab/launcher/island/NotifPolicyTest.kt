package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifPolicyTest {
    private val own = "app.themelab.launcher"
    private val now = 1_000_000L
    private val quiet = IslandSettings(enabled = true)
    private val base = NotifSnapshot(key = "k1", pkg = "com.example.app", appLabel = "Example", postTimeMs = now - 1_000L, importance = 3)
    private val chat = base.copy(
        pkg = "com.whatsapp", appLabel = "WhatsApp", category = "msg", messaging = true, importance = 4,
        title = "Alex", text = "Hi",
        messages = listOf(NotifMessage("Alex", "Hi", now - 1_000L)),
    )

    private fun classify(n: NotifSnapshot, s: IslandSettings = quiet) = NotifClassifier.classify(n, s, own, now)
    private fun skipped(v: Verdict) = (v as Verdict.Skip).reason
    private fun shown(v: Verdict) = (v as Verdict.Show).classified.activity

    @Test
    fun aMessageDoesNotPopUpUnlessAskedTo() {
        assertTrue(skipped(classify(chat)).startsWith("message without a pop-up"))
        assertEquals(IslandKind.MESSAGE, shown(classify(chat, quiet.copy(popMessages = true))).kind)
        // A silent app never pops up, even with the switch on.
        assertTrue(classify(chat, quiet.copy(popMessages = true, silentApps = setOf("com.whatsapp"))) is Verdict.Skip)
        // A message still counts in the marker.
        assertTrue(NotifIndicator.counts(chat, quiet, own))
        assertFalse(NotifIndicator.counts(chat, quiet.copy(silentApps = setOf("com.whatsapp"), blocked = setOf("com.whatsapp")), own))
    }

    @Test
    fun aPriorityAppPopsUpEvenWhenItsNotificationIsSilent() {
        val priority = quiet.copy(liveApps = setOf("com.whatsapp"))
        val silentChat = chat.copy(importance = 2, suppressed = true)
        assertEquals(IslandKind.MESSAGE, shown(classify(silentChat, priority)).kind)
        assertTrue(classify(silentChat, quiet.copy(popMessages = true)) is Verdict.Skip)
        val other = base.copy(title = "Sale", text = "50% off", importance = 2)
        assertEquals(IslandKind.NOTIFICATION, shown(classify(other, quiet.copy(liveApps = setOf("com.example.app")))).kind)
        assertEquals("not an island activity", skipped(classify(other, quiet)))
        assertEquals("not an island activity", skipped(classify(other, quiet.copy(showOther = true, silentApps = setOf("com.example.app")))))
    }

    @Test
    fun anAppWorkingInTheBackgroundIsAQuietChip() {
        val gemini = base.copy(
            pkg = "com.google.android.apps.bard", appLabel = "Gemini", ongoing = true, importance = 2,
            title = "Gemini", text = "Working on your request", indeterminate = true, category = "progress",
        )
        val a = shown(classify(gemini))
        assertEquals(IslandKind.ACTIVE, a.kind)
        assertEquals("Working on your request", a.body)
        assertEquals("com.google.android.apps.bard", a.pkg)
        assertEquals(0L, a.transientMs)
        assertFalse(a.autoExpand)
        assertEquals("n:k1", a.id)
        assertTrue(IslandStack.allowed(a, quiet))
        assertFalse(IslandStack.allowed(a, quiet.copy(showActive = false)))
        // A minimised service notification, a system one and one without text stay away.
        assertTrue(skipped(classify(gemini.copy(importance = 1))).startsWith("minimised"))
        assertTrue(skipped(classify(gemini.copy(category = "sys", indeterminate = false))).startsWith("ongoing system"))
        assertTrue(skipped(classify(gemini.copy(title = "", text = ""))).startsWith("ongoing notification without text"))
        // The app can be ignored.
        assertEquals("app is blocked", skipped(classify(gemini, quiet.copy(blocked = setOf(gemini.pkg)))))
        // The quiet chip ranks below the marker and the music.
        assertTrue(IslandKind.ACTIVE.priority < IslandKind.NOTIFICATION.priority)
    }

    @Test
    fun aClockThatRepostsItsTimeAsTextIsStillATimer() {
        val clock = base.copy(pkg = "com.vendor.deskclock", appLabel = "Clock", ongoing = true, title = "Timer", text = "04:32", importance = 2)
        val a = shown(classify(clock))
        assertEquals(IslandKind.TIMER, a.kind)
        assertEquals(272_000L, a.clock!!.valueMs(now))
        assertTrue(NotifClassifier.isClock("com.motorola.clock"))
        assertTrue(NotifClassifier.isClock("com.google.android.deskclock"))
        assertTrue(NotifClassifier.isClock("com.vendor.deskclock"))
        assertFalse(NotifClassifier.isClock("com.example.app"))
        assertFalse(NotifClassifier.isClock("com.example.clockwork.sync"))
    }

    @Test
    fun appRulesCycleAndKeepTheSetsApart() {
        val pkg = "com.example.app"
        var s = quiet
        assertEquals(AppRule.DEFAULT, AppRules.of(s, pkg))
        val seen = ArrayList<AppRule>()
        repeat(4) {
            s = AppRules.set(s, pkg, AppRules.next(AppRules.of(s, pkg)))
            seen += AppRules.of(s, pkg)
        }
        assertEquals(listOf(AppRule.PRIORITY, AppRule.SILENT, AppRule.IGNORED, AppRule.DEFAULT), seen)
        assertEquals(quiet, s)
        val ignored = AppRules.set(quiet.copy(liveApps = setOf(pkg), silentApps = setOf(pkg)), pkg, AppRule.IGNORED)
        assertEquals(setOf(pkg), ignored.blocked)
        assertTrue(ignored.liveApps.isEmpty() && ignored.silentApps.isEmpty())
    }

    @Test
    fun connectionsAndTheCameraHaveTheirOwnSwitches() {
        val wifi = SystemEvents.connected(SystemEvents.Link.WIFI, "")
        val bt = SystemEvents.connected(SystemEvents.Link.BLUETOOTH, " Pixel Buds ")
        assertEquals("Wi-Fi connected", wifi.title)
        assertEquals("Pixel Buds", bt.subtitle)
        assertEquals(SystemEvents.CONNECT_POPUP_MS, bt.transientMs)
        assertEquals(IslandKind.SYSTEM, bt.kind)
        assertTrue(IslandStack.allowed(wifi, quiet))
        assertFalse(IslandStack.allowed(wifi, quiet.copy(showConnections = false)))
        val camera = SystemEvents.camera()
        assertEquals(0L, camera.transientMs)
        assertTrue(IslandStack.allowed(camera, quiet))
        assertFalse(IslandStack.allowed(camera, quiet.copy(showCamera = false)))
        // Charging and the ringer are not affected by those switches.
        assertTrue(IslandStack.allowed(IslandActivity("x", IslandKind.SYSTEM, Glyph.BOLT, "Silent"), quiet.copy(showCamera = false, showConnections = false)))
    }

    @Test
    fun audioOutputsAreTheirKindOfConnection() {
        assertEquals(SystemEvents.Link.BLUETOOTH, SystemEvents.linkOfAudioType(8))
        assertEquals(SystemEvents.Link.BLUETOOTH, SystemEvents.linkOfAudioType(26))
        assertEquals(SystemEvents.Link.HEADPHONES, SystemEvents.linkOfAudioType(3))
        assertEquals(SystemEvents.Link.HEADPHONES, SystemEvents.linkOfAudioType(22))
        assertEquals(null, SystemEvents.linkOfAudioType(2))
        assertTrue(SystemEvents.shouldAnnounce(0L, 5L))
        assertFalse(SystemEvents.shouldAnnounce(1_000L, 1_000L + 19_999L))
        assertTrue(SystemEvents.shouldAnnounce(1_000L, 1_000L + 20_000L))
    }

    @Test
    fun newSettingsSurviveTheFile() {
        val s = quiet.copy(popMessages = true, showActive = false, showConnections = false, showCamera = false, silentApps = setOf("b", "a"))
        assertEquals(s, IslandSettingsCodec.decode(IslandSettingsCodec.encode(s)))
        val old = IslandSettingsCodec.decode("themelab-island v1\nlayoutRev=2\nenabled=1\n")!!
        assertTrue(old.showActive && old.showConnections && old.showCamera)
        assertFalse(old.popMessages)
    }
}
