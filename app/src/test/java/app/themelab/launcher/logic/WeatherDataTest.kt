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
    }
}
