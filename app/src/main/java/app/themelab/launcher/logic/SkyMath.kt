package app.themelab.launcher.logic

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** Sunrise, sunset and the colour of the sky, worked out on the phone (NOAA's short formulas). Pure. */
object SkyMath {
    /** Minutes after local midnight. Both are null where the sun stays up ([alwaysDay]) or stays down. */
    data class Sun(val rise: Int?, val set: Int?, val alwaysDay: Boolean = false)

    /** A sunrise or sunset [minutesAway] from now, negative when it has passed. */
    data class Mark(val minute: Int, val minutesAway: Int, val rising: Boolean)

    data class Place(val latitude: Double, val longitude: Double)

    fun sun(dayOfYear: Int, place: Place, offsetMinutes: Int): Sun {
        val g = 2 * PI / 365 * (dayOfYear - 1)
        val equation = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val tilt = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) -
            0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val latitude = Math.toRadians(place.latitude.coerceIn(-89.8, 89.8))
        val angle = cos(Math.toRadians(90.833)) / (cos(latitude) * cos(tilt)) - tan(latitude) * tan(tilt)
        if (angle < -1) return Sun(null, null, alwaysDay = true)
        if (angle > 1) return Sun(null, null)
        val half = Math.toDegrees(acos(angle))
        fun local(utc: Double) = Math.floorMod((utc + offsetMinutes).roundToInt(), 1440)
        return Sun(local(720 - 4 * (place.longitude + half) - equation), local(720 - 4 * (place.longitude - half) - equation))
    }

    /** Hours inside daylight from the nearer end of the day; negative by as far into the night. */
    fun daylight(minute: Int, sun: Sun): Float {
        val rise = sun.rise
        val set = sun.set
        if (rise == null || set == null) return if (sun.alwaysDay) 12f else -12f
        val length = Math.floorMod(set - rise, 1440)
        val since = Math.floorMod(minute - rise, 1440)
        return if (since <= length) minOf(since, length - since) / 60f else -minOf(since - length, 1440 - since) / 60f
    }

    private val RAMP = listOf(
        -12f to 0xFF040814.toInt(), -2f to 0xFF080C22.toInt(), -1.1f to 0xFF141A3E.toInt(), -0.45f to 0xFF4A3366.toInt(),
        0f to 0xFFD06A5C.toInt(), 0.35f to 0xFFF0AE68.toInt(), 0.9f to 0xFF86B6E2.toInt(), 3f to 0xFFA3D4FF.toInt(), 12f to 0xFFA3D4FF.toInt(),
    )

    fun color(daylight: Float): Int {
        val next = RAMP.indexOfFirst { it.first >= daylight }.let { if (it < 0) RAMP.lastIndex else it.coerceAtLeast(1) }
        val (a, from) = RAMP[next - 1]
        val (b, to) = RAMP[next]
        val f = ((daylight - a) / (b - a)).coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val x = from shr shift and 0xFF
            return (x + ((to shr shift and 0xFF) - x) * f).roundToInt() shl shift
        }
        return 0xFF000000.toInt() or channel(16) or channel(8) or channel(0)
    }

    /** Signed minutes from [now] to [minute], the short way round the clock. */
    fun away(minute: Int, now: Int): Int = Math.floorMod(minute - now + 720, 1440) - 720

    /** The sunrise or sunset nearest to now, if one is within [reach] minutes. */
    fun mark(now: Int, sun: Sun, reach: Int = 360): Mark? = listOfNotNull(
        sun.rise?.let { Mark(it, away(it, now), rising = true) },
        sun.set?.let { Mark(it, away(it, now), rising = false) },
    ).filter { kotlin.math.abs(it.minutesAway) <= reach }.minByOrNull { kotlin.math.abs(it.minutesAway) }

    /** "26.85, 80.95" as a place, or null when it is not one. */
    fun place(text: String): Place? {
        val parts = text.split(',', ' ').filter { it.isNotBlank() }
        if (parts.size != 2) return null
        val latitude = parts[0].toDoubleOrNull() ?: return null
        val longitude = parts[1].toDoubleOrNull() ?: return null
        return if (latitude in -90.0..90.0 && longitude in -180.0..180.0) Place(latitude, longitude) else null
    }

    /** A rough place from the time zone alone, for before anything better is known. */
    fun guess(offsetMinutes: Int): Place = Place(25.0, (offsetMinutes / 4.0).coerceIn(-180.0, 180.0))

    /** "17:13", or "5:13" on a 12-hour clock. */
    fun clock(minute: Int, use24: Boolean): String {
        val hour = if (use24) minute / 60 else (minute / 60 + 11) % 12 + 1
        return (if (use24) "%02d" else "%d").format(hour) + ":" + "%02d".format(minute % 60)
    }
}
