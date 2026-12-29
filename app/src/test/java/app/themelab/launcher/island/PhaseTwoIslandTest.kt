package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhaseTwoIslandTest {
    @Test fun preferencesRoundTripAndLegacyDefaultsStayUsable() {
        val old = IslandSettingsCodec.decode("themelab-island v1\nenabled=1")!!
        assertTrue(old.keepDevices && old.showRinger)
        assertFalse(old.glassyIsland)
        assertTrue(old.recentsTapHome && old.wideLive)
        val changed = old.copy(keepDevices = false, keepCharging = false, showUnlock = false, recentsTapHome = true, showRinger = false,
            islandTheme = IslandTheme.MATERIAL, islandAccent = -2245, glassyIsland = true)
        val text = IslandSettingsCodec.encode(changed)
        assertTrue(text.contains("glassyIsland=1\n") && text.contains("showRinger=0\n"))
        assertEquals(changed, IslandSettingsCodec.decode(text))
    }

    @Test fun allEnabledModesStayUntilRemovedAndRespectFilters() {
        val power = SystemEvents.charging(70)
        assertEquals(0L, power.transientMs)
        assertEquals(Trail.BATTERY, IslandStyle.of(power).trail)
        assertFalse(IslandStack.allowed(power, IslandSettings(keepCharging = false)))
        assertEquals("Charged", SystemEvents.charging(100).title)
        for (mode in SystemEvents.Mode.entries) {
            val a = SystemEvents.mode(mode, true)
            assertEquals(0L, a.transientMs + a.lifetimeMs)
            assertTrue(IslandStack.ordered(listOf(a)).contains(a))
            assertFalse(IslandStack.allowed(a, IslandSettings(showModes = false)))
        }
        assertFalse(IslandStack.allowed(DeviceLogic.unlock(), IslandSettings(showUnlock = false)))
    }

    @Test fun ringerDoesNotRepeatOrAnnounceInitialMode() {
        assertNull(SystemEvents.ringer(null, 1))
        assertNull(SystemEvents.ringer(2, 2))
        assertNull(SystemEvents.ringer(1, 10))
        val r = listOf(0, 1, 2).map { SystemEvents.ringer((it + 1) % 3, it)!! }
        assertEquals(listOf("Silent", "Vibrate", "Ring"), r.map { it.compactText })
        assertEquals(listOf(Glyph.BELL_OFF, Glyph.BELL, Glyph.VOLUME), r.map { it.glyph })
        assertEquals(listOf(IslandColors.RED, IslandColors.ORANGE, IslandColors.GREEN), r.map { it.accent })
        assertTrue(r.none { IslandStack.allowed(it, IslandSettings(showRinger = false)) })
    }

    @Test fun hardwareStrengthIsQuantizedAndNeverZero() {
        assertNull(SystemEvents.torch().progress)
        assertNull(SystemEvents.torchLevel("level:100", 1))
        assertNull(SystemEvents.torchLevel("off", 8))
        assertNull(SystemEvents.torchLevel("level:0", 8))
        assertEquals(1, SystemEvents.torchLevel("level:1", 5))
        assertEquals(3, SystemEvents.torchLevel("level:60", 5))
        assertEquals(5, SystemEvents.torchLevel("level:100", 5))
        assertEquals("60%", SystemEvents.torch(3, 5).compactText)
    }

    @Test fun backgroundArrivalsAndRemovalsPreserveTheOpenCard() {
        val a = SystemEvents.mode(SystemEvents.Mode.AIRPLANE, true)
        val b = DeviceLogic.status(SystemEvents.Link.BLUETOOTH, "Buds", null, 2)
        val old = listOf(a, b)
        val new = listOf(SystemEvents.torch(), a, b)
        assertEquals(2, IslandStack.keepFocus(old, new, 1))
        assertEquals(1, IslandStack.keepFocus(new, old, 2))
        assertEquals(0, IslandStack.keepFocus(old, emptyList(), 1))
    }

    @Test fun popUpDurationBubbleSideAndAlbumArtRoundTrip() {
        val s = IslandSettings(alertMs = 900, bubbleSide = Side.RIGHT, mediaArt = false)
        val text = IslandSettingsCodec.encode(s)
        assertEquals(1500, IslandSettingsCodec.decode(text)!!.alertMs)
        assertEquals(8000, IslandSettingsCodec.decode(IslandSettingsCodec.encode(s.copy(alertMs = 90_000)))!!.alertMs)
        val restored = IslandSettingsCodec.decode(text)!!
        assertEquals(Side.RIGHT, restored.bubbleSide)
        assertFalse(restored.mediaArt)
        assertEquals(IslandSettings(), IslandSettingsCodec.decode(IslandSettingsCodec.encode(IslandSettings())))
    }

    @Test fun aFourthIslandStyleKeepsItsOwnRadiusAndAccent() {
        assertEquals(30, IslandTheme.ONEUI.radius)
        assertEquals("One UI", IslandTheme.ONEUI.label)
        assertEquals(listOf("Default", "Material 3 Expressive", "Liquid Glass", "One UI", "Focus", "Aurora"), IslandTheme.entries.map { it.label })
    }

    @Test fun choosingASideMirrorsTheTapTargetsButProtectsAnEdgeCamera() {
        val buds = DeviceLogic.status(SystemEvents.Link.BLUETOOTH, "Buds", 79, 0L)
        val torch = SystemEvents.torch()
        val ui = IslandUiState(listOf(buds, torch))
        fun preview(side: Side, offset: Float): Presentation {
            val s = IslandSettings(enabled = true, bubbleSide = side)
            val layout = IslandGeometry.layout(null, 1080, 3f, s).copy(centerShiftDp = offset, gapDp = 28f)
            return IslandPresenter.present(ui, s, layout, 360f, true)
        }
        val left = preview(Side.LEFT, 0f)
        assertTrue(left.bubbleLeft)
        assertEquals(buds, left.compactAt(12f))
        assertEquals(torch, left.compactAt(left.widthDp - 12f))
        assertFalse(preview(Side.LEFT, -150f).bubbleLeft)
        assertTrue(preview(Side.RIGHT, 150f).bubbleLeft)
    }

    @Test fun recentsRejectsSettingsTheShadeAndOtherApps() {
        assertFalse(RecentsMatch.candidate("com.example.launcher", null))
        assertTrue(RecentsMatch.candidate("com.example.launcher", "com.example.launcher"))
        assertTrue(RecentsMatch.candidate("com.motorola.launcher3", null))
        assertTrue(RecentsMatch.matches("com.miui.home.recents.RecentsActivity", emptySet()))
        assertTrue(RecentsMatch.matches("android.view.View", setOf("overview_panel")))
        assertFalse(RecentsMatch.matches("android.widget.FrameLayout", setOf("clear_all")))
        assertFalse(RecentsMatch.matches("RecentsSettings", setOf("recents_view")))
        assertFalse(RecentsMatch.matches("OverviewDialog", setOf("snapshot")))
    }

    @Test fun runningActivitiesUseTheLongPillButEarbudsStayShort() {
        val s = IslandSettings(enabled = true)
        val screen = 1080 / 2.75f
        val layout = IslandGeometry.layout(CutoutRect(505, 30, 575, 100), 1080, 2.75f, s)
        fun width(a: IslandActivity, settings: IslandSettings = s) =
            IslandPresenter.present(IslandUiState(listOf(a)), settings, layout, screen, true).widthDp
        val timer = IslandActivity("t", IslandKind.TIMER, Glyph.TIMER, "Tea", compactText = "4:55")
        val buds = DeviceLogic.status(SystemEvents.Link.BLUETOOTH, "boAt Airdopes", 80, 1L)
        assertEquals(screen * 0.56f, width(timer), 0.5f)
        assertTrue(width(timer, s.copy(wideLive = false)) < 160f)
        assertTrue(width(buds) < 160f)
    }
}
