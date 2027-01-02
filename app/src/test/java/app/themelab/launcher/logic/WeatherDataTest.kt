package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class WeatherDataTest {
    private fun at(date: LocalDate) = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private val today = LocalDate.of(2026, 12, 9)

    private fun day(date: LocalDate, high: Double, low: Double, code: String) =
        """{"date":${at(date)},"day":{"weatherCode":"$code","temperature":{"temperature":{"value":$high,"unit":"c"}}},
            "night":{"temperature":{"temperature":{"value":$low,"unit":"c"}}}}"""

    @Test fun readsTheWeatherNowTodayAndTheNextTwoDays() {
        val days = listOf(
            day(today.minusDays(1), 30.0, 20.0, "rain"), day(today, 25.2, 12.6, "clear"),
            day(today.plusDays(1), 25.0, 11.0, "partly_cloudy"), day(today.plusDays(2), 27.0, 12.0, "cloudy"),
            day(today.plusDays(3), 28.0, 13.0, "clear"),
        ).joinToString(",")
        val json = """{"current":{"weatherText":"Clear","weatherCode":"clear","temperature":{"temperature":{"value":20.6},
            "computedApparent":{"value":19.0}},"wind":{"speed":{"value":1.2,"unit":"mps"}}},"daily":[$days]}"""
        val report = WeatherData.parse(json, today, ZoneOffset.UTC)!!
        assertEquals(21, report.temp)
        assertEquals("1 M/S", report.wind)
        assertEquals(19, report.feels)
        assertEquals(25, report.today?.high)
        assertEquals(13, report.today?.low)
        assertEquals(listOf(today.plusDays(1), today.plusDays(2)), report.next.map { it.date })
    }

    @Test fun nothingUsefulIsNothing() {
        assertNull(WeatherData.parse("not json", today, ZoneOffset.UTC))
        assertNull(WeatherData.parse("{}", today, ZoneOffset.UTC))
        assertNull(WeatherData.parseOpenMeteo("{}", today))
        assertNull(WeatherData.parseGoogleWeather("not json", null, today))
        assertNull(WeatherData.parseGoogleWeather("{}", null, today))
    }

    @Test fun googleWeatherSkipsMalformedForecastDay() {
        val cur = """{"temperature":{"degrees":20.0},"weatherCondition":{"type":"CLEAR"}}"""
        val daily = """{"forecastDays":[
            {"displayDate":{"year":2026,"month":13,"day":40}},
            {"displayDate":{"year":2026,"month":12,"day":10},"maxTemperature":{"degrees":24.0},"minTemperature":{"degrees":12.0},"daytimeForecast":{"weatherCondition":{"type":"SUNNY"}}}
        ]}"""
        val r = WeatherData.parseGoogleWeather(cur, daily, today)!!
        assertEquals(listOf(today.plusDays(1)), r.next.map { it.date })
    }

    @Test fun readsOpenMeteoResponse() {
        val json = """{
            "current":{"temperature_2m":24.4,"apparent_temperature":25.1,"relative_humidity_2m":60,"surface_pressure":1012.3,"wind_speed_10m":11.6,"weather_code":2},
            "daily":{
                "time":["2026-12-09","2026-12-10","2026-12-11"],
                "temperature_2m_max":[27.2,28.1,26.0],
                "temperature_2m_min":[14.4,15.2,13.0],
                "weather_code":[2,0,61],
                "sunrise":["2026-12-09T06:42"],
                "sunset":["2026-12-09T17:18"]
            }
        }"""
        val r = WeatherData.parseOpenMeteo(json, today)!!
        assertEquals(24, r.temp)
        assertEquals(25, r.feels)
        assertEquals("partly_cloudy", r.code)
        assertEquals("Partly cloudy", r.text)
        assertEquals("12 KM/H", r.wind)
        assertEquals(60, r.humidity)
        assertEquals(1012, r.pressure)
        assertEquals("06:42", r.sunrise)
        assertEquals("17:18", r.sunset)
        assertEquals(27, r.today?.high)
        assertEquals(14, r.today?.low)
        assertEquals(listOf("clear", "rain"), r.next.map { it.code })
        assertEquals("Open-Meteo", r.source)
    }

    @Test fun readsGoogleWeatherApiResponse() {
        val cur = """{
            "temperature":{"degrees":22.6,"unit":"CELSIUS"},
            "feelsLikeTemperature":{"degrees":23.1,"unit":"CELSIUS"},
            "relativeHumidity":54,
            "airPressure":{"meanSeaLevelMillibars":1015.4},
            "wind":{"speed":{"value":9.2,"unit":"KILOMETERS_PER_HOUR"}},
            "weatherCondition":{"type":"MOSTLY_CLEAR","description":{"text":"Mostly clear"}}
        }"""
        val daily = """{
            "forecastDays":[
                {"displayDate":{"year":2026,"month":12,"day":9},"maxTemperature":{"degrees":26.0},"minTemperature":{"degrees":14.0},"daytimeForecast":{"weatherCondition":{"type":"SUNNY"}}},
                {"displayDate":{"year":2026,"month":12,"day":10},"maxTemperature":{"degrees":25.0},"minTemperature":{"degrees":13.0},"daytimeForecast":{"weatherCondition":{"type":"RAIN"}}},
                {"displayDate":{"year":2026,"month":12,"day":11},"maxTemperature":{"degrees":24.0},"minTemperature":{"degrees":12.0},"daytimeForecast":{"weatherCondition":{"type":"THUNDERSTORM"}}}
            ]
        }"""
        val r = WeatherData.parseGoogleWeather(cur, daily, today)!!
        assertEquals(23, r.temp)
        assertEquals(23, r.feels)
        assertEquals("partly_cloudy", r.code)
        assertEquals("Mostly clear", r.text)
        assertEquals("9 KM/H", r.wind)
        assertEquals(54, r.humidity)
        assertEquals(1015, r.pressure)
        assertEquals("Google Weather", r.source)
        assertEquals(26, r.today?.high)
        assertEquals(listOf("rain", "thunderstorm"), r.next.map { it.code })
    }
}
