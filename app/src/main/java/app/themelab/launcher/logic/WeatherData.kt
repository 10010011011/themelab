package app.themelab.launcher.logic

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import org.json.JSONException
import org.json.JSONObject

/** Reads the JSON that Breezy Weather shares with other apps. Pure. */
object WeatherData {
    data class Day(val date: LocalDate, val high: Int?, val low: Int?, val code: String)

    data class Report(
        val temp: Int?, val feels: Int?, val code: String, val text: String, val today: Day?, val next: List<Day>,
        /** As "3 M/S", or empty. */
        val wind: String = "",
    )

    /** A number from {"temperature": {"value": 21.4}} and the like. */
    private fun JSONObject?.value(key: String): Int? =
        this?.optJSONObject(key)?.optDouble("value")?.takeIf { !it.isNaN() }?.roundToInt()

    private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key)

    private fun wind(speed: JSONObject?): String {
        val value = speed?.optDouble("value")?.takeIf { !it.isNaN() } ?: return ""
        val unit = when (val u = speed.text("unit")) {
            "mps" -> "M/S"
            "kmh" -> "KM/H"
            else -> u.uppercase()
        }
        return "${value.roundToInt()} $unit".trim()
    }

    fun parse(json: String, today: LocalDate, zone: ZoneId): Report? {
        val root = try {
            JSONObject(json)
        } catch (e: JSONException) {
            return null
        }
        val current = root.optJSONObject("current")
        val days = root.optJSONArray("daily")
        val all = (0 until (days?.length() ?: 0)).mapNotNull { i ->
            val d = days?.optJSONObject(i) ?: return@mapNotNull null
            val day = d.optJSONObject("day")
            Day(
                Instant.ofEpochMilli(d.optLong("date")).atZone(zone).toLocalDate(),
                day?.optJSONObject("temperature").value("temperature"),
                d.optJSONObject("night")?.optJSONObject("temperature").value("temperature"),
                day?.text("weatherCode").orEmpty(),
            )
        }
        if (current == null && all.isEmpty()) return null
        val temperature = current?.optJSONObject("temperature")
        return Report(
            temp = temperature.value("temperature"),
            feels = temperature.value("sourceFeelsLike") ?: temperature.value("computedApparent"),
            code = current?.text("weatherCode").orEmpty(),
            text = current?.text("weatherText").orEmpty(),
            today = all.firstOrNull { it.date == today },
            next = all.filter { it.date > today }.sortedBy { it.date }.take(2),
            wind = wind(current?.optJSONObject("wind")?.optJSONObject("speed")),
        )
    }
}
