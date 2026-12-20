package app.themelab.launcher.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuStatusTest {
    @Test
    fun theStateFollowsWhatShizukuReports() {
        assertEquals(ShizukuState.NOT_INSTALLED, ShizukuStatus.of(false, false, false, false, false))
        assertEquals(ShizukuState.NOT_RUNNING, ShizukuStatus.of(true, false, false, false, false))
        assertEquals(ShizukuState.TOO_OLD, ShizukuStatus.of(true, true, true, false, false))
        assertEquals(ShizukuState.NEEDS_PERMISSION, ShizukuStatus.of(true, true, false, false, false))
        assertEquals(ShizukuState.DENIED, ShizukuStatus.of(true, true, false, false, true))
        assertEquals(ShizukuState.READY, ShizukuStatus.of(true, true, false, true, false))
        // A granted permission wins over a stale "denied".
        assertEquals(ShizukuState.READY, ShizukuStatus.of(true, true, false, true, true))
        ShizukuState.entries.forEach { assertTrue(ShizukuStatus.describe(it).isNotBlank()) }
    }

    @Test
    fun theAccessibilityListKeepsWhatIsThereAndAddsTheServiceOnce() {
        val ours = "app.themelab.launcher/app.themelab.launcher.island.IslandAccessibilityService"
        assertEquals(ours, ShizukuCommands.mergeService("null", ours))
        assertEquals(ours, ShizukuCommands.mergeService("", ours))
        assertEquals("a/.A:$ours", ShizukuCommands.mergeService("a/.A", ours))
        assertEquals("a/.A:b/.B:$ours", ShizukuCommands.mergeService("a/.A:b/.B\n", ours))
        // Already there, in either spelling: unchanged.
        assertEquals("a/.A:$ours", ShizukuCommands.mergeService("a/.A:$ours", ours))
        val short = "app.themelab.launcher/.island.IslandAccessibilityService"
        assertEquals("a/.A:$short", ShizukuCommands.mergeService("a/.A:$short", ours))
    }

    @Test
    fun commandsAreFixedArgumentLists() {
        assertEquals(listOf("settings", "get", "secure", "enabled_accessibility_services"), ShizukuCommands.getAccessibility())
        assertEquals(listOf("settings", "put", "secure", "enabled_accessibility_services", "x/.Y"), ShizukuCommands.putAccessibility("x/.Y"))
        assertEquals(listOf("settings", "put", "secure", "accessibility_enabled", "1"), ShizukuCommands.accessibilityOn())
        assertEquals(listOf("cmd", "notification", "allow_listener", "x/.Y"), ShizukuCommands.allowListener("x/.Y"))
    }
}
