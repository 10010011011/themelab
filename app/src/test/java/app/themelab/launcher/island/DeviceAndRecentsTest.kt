package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceAndRecentsTest {
    private val on = IslandSettings(enabled = true)
    private val buds = DeviceLogic.status(SystemEvents.Link.BLUETOOTH, "boAt Airdopes 141", 82, 1L)

    @Test
    fun earbudsStayWithABatteryRing() {
        assertEquals(0L, buds.transientMs)
        assertEquals(Glyph.EARBUDS, buds.glyph)
        assertEquals(ChipSpec(ring = true), IslandChips.trailing(buds, 0L))
        assertEquals(listOf(buds), IslandStack.ordered(listOf(buds)))
        assertTrue(IslandStack.allowed(buds, on))
        assertFalse(IslandStack.allowed(buds, on.copy(keepDevices = false)))
        assertEquals(IslandColors.RED, DeviceLogic.status(SystemEvents.Link.BLUETOOTH, "x", 8, 1L).accent)
        assertEquals(Glyph.HEADPHONES, DeviceLogic.status(SystemEvents.Link.HEADPHONES, "", null, 1L).glyph)
    }

    @Test
    fun chargingIsAPlainPillAndACallHidesTheMicrophone() {
        val charging = IslandActivity("battery", IslandKind.CHARGING, Glyph.BOLT, "Charging", compactText = "2%", transientMs = 3500L)
        assertTrue(IslandStyle.of(charging).slim)
        assertEquals(Trail.BATTERY, IslandStyle.of(charging).trail)
        val call = IslandActivity("c", IslandKind.CALL, Glyph.PHONE, "Sam")
        assertEquals(listOf("c"), IslandStack.ordered(listOf(call, SystemEvents.microphone())).map { it.id })
        val delivery = IslandActivity("d", IslandKind.LIVE, Glyph.DOT, "Arriving in 1 min", pkg = "com.grofers.customerapp")
        assertEquals("1 min", IslandStyle.of(delivery).value)
    }

    @Test
    fun blankAreasNeverCoverWhatIsUsed() {
        val screen = Area(0, 100, 1080, 2400)
        val used = listOf(Area(480, 180, 600, 300), Area(160, 340, 920, 2060), Area(0, 340, 130, 2060), Area(400, 2220, 690, 2290))
        val free = BlankAreas.compute(screen, used, 70, 70)
        assertTrue(free.isNotEmpty())
        for (f in free) {
            for (u in used) assertFalse(f.left < u.right && u.left < f.right && f.top < u.bottom && u.top < f.bottom)
        }
        assertTrue(free.any { it.top == 2060 && it.bottom == 2220 && it.width == 1080 })
        assertEquals(listOf(screen), BlankAreas.compute(screen, emptyList(), 70, 70))
    }
}
