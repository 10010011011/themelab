package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SkyMathTest {
    private val lucknow = SkyMath.Place(26.85, 80.95)

    @Test fun sunsetMatchesTheDesignReference() {
        // 9 December, UTC+5:30: the reference screenshot shows the sun setting at 17:13.
        val sun = SkyMath.sun(343, lucknow, 330)
        assertTrue("set ${sun.set}", abs(sun.set!! - (17 * 60 + 13)) <= 4)
        assertTrue("rise ${sun.rise}", abs(sun.rise!! - (6 * 60 + 45)) <= 5)
    }

    @Test fun beyondThePolarCircleThereMayBeNoSunrise() {
        assertTrue(SkyMath.sun(172, SkyMath.Place(80.0, 0.0), 0).alwaysDay)
        val winter = SkyMath.sun(355, SkyMath.Place(80.0, 0.0), 0)
        assertNull(winter.rise)
        assertEquals(-12f, SkyMath.daylight(720, winter), 0f)
    }

    @Test fun daylightCountsFromTheNearerEndOfTheDay() {
        val sun = SkyMath.Sun(rise = 6 * 60, set = 18 * 60)
        assertEquals(6f, SkyMath.daylight(12 * 60, sun), 0.01f)
        assertEquals(1f, SkyMath.daylight(17 * 60, sun), 0.01f)
        assertEquals(-2f, SkyMath.daylight(20 * 60, sun), 0.01f)
        // A day that runs over midnight, as with a clock far from its sun.
        assertEquals(1f, SkyMath.daylight(30, SkyMath.Sun(rise = 20 * 60, set = 90)), 0.01f)
    }

    @Test fun theMarkIsTheNearestEventWithinSixHours() {
        val sun = SkyMath.Sun(rise = 6 * 60, set = 18 * 60)
        assertEquals(SkyMath.Mark(18 * 60, -60, rising = false), SkyMath.mark(19 * 60, sun))
        assertEquals(SkyMath.Mark(6 * 60, 120, rising = true), SkyMath.mark(4 * 60, sun))
        assertNull(SkyMath.mark(60, SkyMath.Sun(rise = 12 * 60, set = 13 * 60)))
    }

    @Test fun coloursRunFromNightToDay() {
        assertEquals(0xFFA3D4FF.toInt(), SkyMath.color(6f))
        assertEquals(0xFFD06A5C.toInt(), SkyMath.color(0f))
        assertEquals(0xFF040814.toInt(), SkyMath.color(-20f))
    }

    @Test fun typedPlacesAndClockTimes() {
        assertEquals(lucknow, SkyMath.place("26.85, 80.95"))
        assertNull(SkyMath.place("91, 0"))
        assertNull(SkyMath.place("here"))
        assertEquals("17:13", SkyMath.clock(1033, use24 = true))
        assertEquals("5:13", SkyMath.clock(1033, use24 = false))
        assertEquals("12:05", SkyMath.clock(5, use24 = false))
    }
}
