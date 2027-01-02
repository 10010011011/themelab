package app.themelab.launcher.logic

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import org.json.JSONException
import org.json.JSONObject

/** Reads weather JSON from Breezy Weather, Open-Meteo, or Google Weather API. Pure Kotlin. */
object WeatherData {
    data class Day(val date: LocalDate, val high: Int?, val low: Int?, val code: String)

    data class Report(
        val temp: Int?, val feels: Int?, val code: String, val text: String, val today: Day?, val next: List<Day>,
        /** As "3 M/S", "12 KM/H", or empty. */
        val wind: String = "",
        val humidity: Int? = null,
        val pressure: Int? = null,
        val sunrise: String = "",
        val sunset: String = "",
        val source: String = "",
    )

    /** A number from {"temperature": {"value": 21.4}} and the like. */
    private fun JSONObject?.value(key: String): Int? =
        this?.optJSONObject(key)?.optDouble("value")?.takeIf { !it.isNaN() }?.roundToInt()

    private fun JSONObject?.deg(key: String): Int? =
        this?.optJSONObject(key)?.optDouble("degrees")?.takeIf { !it.isNaN() }?.roundToInt()

    private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key)

    private fun wind(speed: JSONObject?): String {
        val value = speed?.optDouble("value")?.takeIf { !it.isNaN() } ?: return ""
        val unit = when (val u = speed.text("unit")) {
            "mps" -> "M/S"
            "kmh" -> "KM/H"
            "KILOMETERS_PER_HOUR" -> "KM/H"
            "MILES_PER_HOUR" -> "MPH"
            else -> u.uppercase()
        }
        return "${value.roundToInt()} $unit".trim()
    }

    /** Parses Breezy Weather's shared JSON payload. */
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
            humidity = current?.optDouble("relativeHumidity")?.takeIf { !it.isNaN() }?.roundToInt(),
            pressure = current?.optJSONObject("pressure")?.optDouble("value")?.takeIf { !it.isNaN() }?.roundToInt(),
            source = "Breezy Weather",
        )
    }

    fun wmoCode(code: Int): Pair<String, String> = when (code) {
        0 -> "clear" to "Clear sky"
        1 -> "clear" to "Mainly clear"
        2 -> "partly_cloudy" to "Partly cloudy"
        3 -> "cloudy" to "Overcast"
        45, 48 -> "fog" to "Fog"
        in 51..57 -> "rain" to "Drizzle"
        in 61..67 -> "rain" to "Rain"
        in 71..77 -> "snow" to "Snow"
        in 80..82 -> "rain" to "Rain showers"
        85, 86 -> "snow" to "Snow showers"
        in 95..99 -> "thunderstorm" to "Thunderstorm"
        else -> "cloudy" to "Cloudy"
    }

    fun googleCondition(type: String): String {
        val t = type.uppercase()
        return when {
            "THUNDER" in t || "STORM" in t -> "thunderstorm"
            "SNOW" in t || "FLURR" in t || "ICE" in t || "SLEET" in t -> "snow"
            "RAIN" in t || "SHOWER" in t || "DRIZZLE" in t -> "rain"
            "FOG" in t || "MIST" in t || "HAZE" in t -> "fog"
            "WIND" in t -> "wind"
            "PARTLY" in t || "MOSTLY_CLEAR" in t -> "partly_cloudy"
            "CLEAR" in t || "SUNNY" in t -> "clear"
            else -> "cloudy"
        }
    }

    private fun shortTime(iso: String): String {
        val idx = iso.indexOf('T')
        return if (idx >= 0 && iso.length >= idx + 6) iso.substring(idx + 1, idx + 6) else ""
    }

    /** Parses Open-Meteo `/v1/forecast` JSON response (no API key needed). */
    fun parseOpenMeteo(json: String, today: LocalDate): Report? {
        val root = try {
            JSONObject(json)
        } catch (e: JSONException) {
            return null
        }
        val cur = root.optJSONObject("current") ?: return null
        val daily = root.optJSONObject("daily")
        val dates = daily?.optJSONArray("time")
        val highs = daily?.optJSONArray("temperature_2m_max")
        val lows = daily?.optJSONArray("temperature_2m_min")
        val codes = daily?.optJSONArray("weather_code")
        val sunrises = daily?.optJSONArray("sunrise")
        val sunsets = daily?.optJSONArray("sunset")

        val all = (0 until (dates?.length() ?: 0)).mapNotNull { i ->
            val date = runCatching { LocalDate.parse(dates!!.getString(i)) }.getOrNull() ?: return@mapNotNull null
            val hi = highs?.optDouble(i)?.takeIf { !it.isNaN() }?.roundToInt()
            val lo = lows?.optDouble(i)?.takeIf { !it.isNaN() }?.roundToInt()
            val (code, _) = wmoCode(codes?.optInt(i, 3) ?: 3)
            Day(date, hi, lo, code)
        }
        val todayIndex = (0 until (dates?.length() ?: 0)).firstOrNull { dates?.optString(it) == today.toString() }
        val (code, desc) = wmoCode(cur.optInt("weather_code", 3))
        val windSpeed = cur.optDouble("wind_speed_10m").takeIf { !it.isNaN() }?.roundToInt()
        return Report(
            temp = cur.optDouble("temperature_2m").takeIf { !it.isNaN() }?.roundToInt(),
            feels = cur.optDouble("apparent_temperature").takeIf { !it.isNaN() }?.roundToInt(),
            code = code,
            text = desc,
            today = all.firstOrNull { it.date == today } ?: all.firstOrNull(),
            next = all.filter { it.date > today }.sortedBy { it.date }.take(2),
            wind = windSpeed?.let { "$it KM/H" }.orEmpty(),
            humidity = cur.optDouble("relative_humidity_2m").takeIf { !it.isNaN() }?.roundToInt(),
            pressure = cur.optDouble("surface_pressure").takeIf { !it.isNaN() }?.roundToInt(),
            sunrise = todayIndex?.let { shortTime(sunrises?.optString(it).orEmpty()) }.orEmpty(),
            sunset = todayIndex?.let { shortTime(sunsets?.optString(it).orEmpty()) }.orEmpty(),
            source = "Open-Meteo",
        )
    }

    /** Parses Google Maps Weather API `currentConditions:lookup` and optional `forecast/days:lookup` JSON. */
    fun parseGoogleWeather(currentJson: String, dailyJson: String?, today: LocalDate): Report? {
        val cur = try {
            JSONObject(currentJson)
        } catch (e: JSONException) {
            return null
        }
        val cond = cur.optJSONObject("weatherCondition")
        val type = cond?.text("type").orEmpty()
        val desc = cond?.optJSONObject("description")?.text("text").orEmpty().ifBlank { type.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() } }
        val all = dailyJson?.let { raw ->
            runCatching {
                val arr = JSONObject(raw).optJSONArray("forecastDays") ?: return@runCatching emptyList<Day>()
                (0 until arr.length()).mapNotNull { i ->
                    val d = arr.optJSONObject(i) ?: return@mapNotNull null
                    val dd = d.optJSONObject("displayDate") ?: return@mapNotNull null
                    val date = runCatching { LocalDate.of(dd.optInt("year"), dd.optInt("month"), dd.optInt("day")) }.getOrNull()
                        ?: return@mapNotNull null
                    val dayType = d.optJSONObject("daytimeForecast")?.optJSONObject("weatherCondition")?.text("type").orEmpty()
                    Day(date, d.deg("maxTemperature"), d.deg("minTemperature"), googleCondition(dayType))
                }
            }.getOrDefault(emptyList())
        }.orEmpty()
        val temp = cur.deg("temperature")
        if (temp == null && all.isEmpty()) return null
        val windObj = cur.optJSONObject("wind")?.optJSONObject("speed")
        val windStr = windObj?.optDouble("value")?.takeIf { !it.isNaN() }?.let { v ->
            val u = when (windObj.text("unit")) {
                "MILES_PER_HOUR" -> "MPH"
                else -> "KM/H"
            }
            "${v.roundToInt()} $u"
        }.orEmpty()
        return Report(
            temp = temp,
            feels = cur.deg("feelsLikeTemperature"),
            code = googleCondition(type),
            text = desc,
            today = all.firstOrNull { it.date == today } ?: all.firstOrNull(),
            next = all.filter { it.date > today }.sortedBy { it.date }.take(2),
            wind = windStr,
            humidity = cur.optDouble("relativeHumidity").takeIf { !it.isNaN() }?.roundToInt(),
            pressure = cur.optJSONObject("airPressure")?.optDouble("meanSeaLevelMillibars")?.takeIf { !it.isNaN() }?.roundToInt(),
            source = "Google Weather",
        )
    }
}
