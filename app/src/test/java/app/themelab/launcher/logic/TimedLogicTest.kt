package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Hand-calculated expectations for day boundaries, midnight splits, multi-day spans, pruning, and persistence. */
class TimedLogicTest {
    private val utc = ZoneId.of("UTC")
    private val boundaryFiveAm = 300 // 05:00
    private val boundaryMidnight = 0 // 00:00

    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0): Long =
        ZonedDateTime.of(y, mo, d, h, mi, s, 0, utc).toInstant().toEpochMilli()

    @Test
    fun dayRollsOverAtFiveAm() {
        // 04:59:59 on 2026-03-06 is still inside the 2026-03-05 window (05:00 Mar 5 .. 04:59:59 Mar 6).
        assertEquals(LocalDate.of(2026, 3, 5), DayClock.dayKey(ms(2026, 3, 6, 4, 59, 59), boundaryFiveAm, utc))
        // Exactly 05:00:00 on 2026-03-06 starts the 2026-03-06 window.
        assertEquals(LocalDate.of(2026, 3, 6), DayClock.dayKey(ms(2026, 3, 6, 5, 0, 0), boundaryFiveAm, utc))
    }

    @Test
    fun sessionCrossingFiveAmBoundarySplitsExactly() {
        // Start 2026-03-06 04:30, end 2026-03-06 05:45 (total 75 min = 4,500,000 ms).
        // Hand calculation:
        //   04:30 -> 05:00 = 30 min = 30 * 60_000 = 1,800,000 ms on 2026-03-05
        //   05:00 -> 05:45 = 45 min = 45 * 60_000 = 2,700,000 ms on 2026-03-06
        val r = TimedLogic.addSpan(
            TimedTask("g", "Guitar practice"),
            ms(2026, 3, 6, 4, 30),
            ms(2026, 3, 6, 5, 45),
            boundaryFiveAm,
            utc,
        )
        assertEquals(1_800_000L, r.totals["2026-03-05"])
        assertEquals(2_700_000L, r.totals["2026-03-06"])
        assertEquals(4_500_000L, r.totals.values.sum())
    }

    @Test
    fun midnightCrossingWithFiveAmBoundaryStaysOnSameLogicalDay() {
        // Start 2026-03-05 23:20, end 2026-03-06 00:50 (total 90 min = 5,400,000 ms).
        // With boundary = 05:00, both timestamps fall inside 2026-03-05 (05:00 Mar 5 .. 05:00 Mar 6).
        // Hand calculation: 90 * 60_000 = 5,400,000 ms entirely on 2026-03-05.
        val r = TimedLogic.addSpan(
            TimedTask("g", "Guitar practice"),
            ms(2026, 3, 5, 23, 20),
            ms(2026, 3, 6, 0, 50),
            boundaryFiveAm,
            utc,
        )
        assertEquals(5_400_000L, r.totals["2026-03-05"])
        assertNull(r.totals["2026-03-06"])
    }

    @Test
    fun midnightCrossingWithMidnightBoundarySplitsIntoTwoDays() {
        // Start 2026-03-05 23:40, end 2026-03-06 00:25 (total 45 min = 2,700,000 ms).
        // With boundary = 00:00:
        //   23:40 -> 00:00 = 20 min = 1,200,000 ms on 2026-03-05
        //   00:00 -> 00:25 = 25 min = 1,500,000 ms on 2026-03-06
        val r = TimedLogic.addSpan(
            TimedTask("g", "Guitar practice"),
            ms(2026, 3, 5, 23, 40),
            ms(2026, 3, 6, 0, 25),
            boundaryMidnight,
            utc,
        )
        assertEquals(1_200_000L, r.totals["2026-03-05"])
        assertEquals(1_500_000L, r.totals["2026-03-06"])
    }

    @Test
    fun multiDaySpanSplitsAcrossThreeWindows() {
        // Start 2026-03-06 03:00 (in window 2026-03-05), end 2026-03-08 06:15 (in window 2026-03-07).
        // Hand calculation (boundary = 05:00):
        //   2026-03-05: Mar 6 03:00 -> Mar 6 05:00 =  2h 00m =  7,200,000 ms
        //   2026-03-06: Mar 6 05:00 -> Mar 7 05:00 = 24h 00m = 86,400,000 ms
        //   2026-03-07: Mar 7 05:00 -> Mar 8 05:00 = 24h 00m = 86,400,000 ms
        //   2026-03-08: Mar 8 05:00 -> Mar 8 06:15 =  1h 15m =  4,500,000 ms
        val r = TimedLogic.addSpan(
            TimedTask("g", "Guitar practice"),
            ms(2026, 3, 6, 3, 0),
            ms(2026, 3, 8, 6, 15),
            boundaryFiveAm,
            utc,
        )
        assertEquals(7_200_000L, r.totals["2026-03-05"])
        assertEquals(86_400_000L, r.totals["2026-03-06"])
        assertEquals(86_400_000L, r.totals["2026-03-07"])
        assertEquals(4_500_000L, r.totals["2026-03-08"])
    }

    @Test
    fun runningTaskSurvivesProcessDeathAndCountsAcrossBoundary() {
        val started = TimedLogic.start(TimedTask("g", "Guitar practice"), ms(2026, 3, 6, 4, 40))
        // Persist and reload as if the app was killed and restarted after 05:00.
        val encoded = TaskCodec.encodeTimed(TimedState(resetMin = boundaryFiveAm, keepDays = 30, tasks = listOf(started)))
        val reloaded = TaskCodec.decodeTimed(encoded)!!
        assertEquals(30, reloaded.keepDays)
        val live = reloaded.tasks.single()
        val now = ms(2026, 3, 6, 5, 10)
        // Hand calculation: 04:40 -> 05:00 = 20 min = 1,200,000 ms; 05:00 -> 05:10 = 10 min = 600,000 ms.
        assertEquals(1_200_000L, TimedLogic.msForDay(live, LocalDate.of(2026, 3, 5), now, boundaryFiveAm, utc))
        assertEquals(600_000L, TimedLogic.msForDay(live, LocalDate.of(2026, 3, 6), now, boundaryFiveAm, utc))
        val paused = TimedLogic.pause(live, now, boundaryFiveAm, utc)
        assertNull(paused.runningSince)
        assertEquals(1_200_000L, paused.totals["2026-03-05"])
        assertEquals(600_000L, paused.totals["2026-03-06"])
    }

    @Test
    fun pruneSupportsSevenToYearAndClearKeepsRunningTimer() {
        val today = LocalDate.of(2027, 1, 1)
        val task = TimedTask(
            "g", "Guitar",
            runningSince = ms(2027, 1, 1, 10, 0),
            totals = mapOf(
                today.minusDays(6).toString() to 10L,
                today.minusDays(7).toString() to 20L,
                today.minusDays(364).toString() to 30L,
                today.minusDays(365).toString() to 40L,
            ),
        )
        val p7 = TimedLogic.prune(task, 7, today)
        assertEquals(setOf(today.minusDays(6).toString()), p7.totals.keys)
        val p365 = TimedLogic.prune(task, 365, today)
        assertEquals(setOf(today.minusDays(6).toString(), today.minusDays(7).toString(), today.minusDays(364).toString()), p365.totals.keys)
        val cleared = TimedLogic.clearHistory(TimedState(tasks = listOf(task))).tasks.single()
        assertEquals(emptyMap<String, Long>(), cleared.totals)
        assertEquals(task.runningSince, cleared.runningSince)
    }
}
