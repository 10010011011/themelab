package app.themelab.launcher.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class PadTest {
    private val now = LocalDateTime.of(2026, 12, 31, 16, 48).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun inMinutes(m: Long) = now + m * 60_000
    private fun read(events: List<Board.Event>, skip: Int = 0, alarm: Long? = null) =
        Board.read(now, events, skip, alarm, ZoneOffset.UTC, use24 = true)

    @Test fun theBoardCountsDownToTheNextEventAndCanStepThroughThem() {
        val events = listOf(Board.Event(inMinutes(102), "Call home"), Board.Event(inMinutes(12), "Standup"), Board.Event(inMinutes(-5), "Gone"))
        assertEquals(Board.Reading("17", "12", "17:00 → STANDUP · 12 MIN · THEN 18:30"), read(events))
        assertEquals(Board.Reading("18", "102", "18:30 → CALL HOME · 102 MIN"), read(events, skip = 1))
        assertEquals("12", read(events, skip = 2).big)
    }

    @Test fun farOffIsCountedInHoursAndWithNothingThereTheAlarmOrDateShows() {
        assertEquals("48", read(listOf(Board.Event(inMinutes(48 * 60L), "Trip"))).big)
        assertEquals(Board.Reading("17", "12", "ALARM 17:00 · 12 MIN"), read(emptyList(), alarm = inMinutes(12)))
        assertEquals(Board.Reading("12", "31", "NOTHING SCHEDULED"), read(emptyList()))
    }

    @Test fun dotDigitsAreThreeWideWithAGap() {
        val (one, width) = DotFont.layout("1")
        assertEquals(3f, width, 0f)
        assertEquals(8, one.size)
        assertEquals(6.7f, DotFont.layout("17").second, 0.01f)
    }

    @Test fun remindersAreAddedChangedAndRemoved() {
        val two = Reminders.add(Reminders.add("", "first"), " second ")
        assertEquals(listOf("second", "first"), Reminders.list(two))
        assertEquals(listOf("second", "third"), Reminders.list(Reminders.put(two, 1, "third")))
        assertEquals(listOf("first"), Reminders.list(Reminders.put(two, 0, " ")))
        assertEquals(two, Reminders.put(two, 7, "no"))
        assertEquals(two, Reminders.add(two, "  "))
    }

    @Test fun theFaceBlinksAndFollowsTheBattery() {
        assertEquals(Face.Mood.LOW, Face.mood(9, charging = false))
        assertEquals(Face.Mood.CHARGING, Face.mood(9, charging = true))
        assertEquals(Face.Mood.SMILE, Face.mood(0, charging = false))
        val open = Face.cells(Face.Mood.SMILE, blink = false)
        assertFalse((3 to 3) in open)
        assertTrue((3 to 3) in Face.cells(Face.Mood.SMILE, blink = true))
        assertTrue((3 to 3) in Face.cells(Face.Mood.SMILE, blink = false) || (8 to 3) !in Face.cells(Face.Mood.SMILE, false, wink = false))
    }
}
