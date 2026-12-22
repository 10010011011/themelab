package app.themelab.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockDumpsTest {
    private val pkg = "com.google.android.deskclock"
    private val alarms = """
          RTC_WAKEUP #0: Alarm{1a2b type 0 origWhen 1790000000000 whenElapsed 9999999 com.google.android.deskclock}
            tag=*walarm*:com.android.deskclock.TIMER_LOOKALIKE
          ELAPSED_WAKEUP #1: Alarm{3c4d type 2 origWhen 500000 whenElapsed 500000 com.google.android.deskclock}
            tag=*walarm*:com.android.deskclock.action.TIMER_EXPIRED
            type=ELAPSED_WAKEUP origWhen=+1m30s0ms window=0
          ELAPSED_WAKEUP #2: Alarm{5e6f type 2 origWhen 450000 whenElapsed 450000 com.google.android.deskclock}
            tag=*walarm*:com.android.deskclock.action.BEDTIME
          ELAPSED_WAKEUP #3: Alarm{7a8b type 2 origWhen 420000 whenElapsed 420000 com.example.other}
            tag=*walarm*:timer
    """.trimIndent()

    @Test
    fun theEndOfARunningTimerComesFromItsAlarm() {
        assertEquals(500_000L, ClockDumps.timerEnd(alarms, pkg, 400_000L))
        assertNull(ClockDumps.timerEnd(alarms, pkg, 600_000L))
        assertNull(ClockDumps.timerEnd(alarms, "com.android.deskclock", 0L))
        assertNull(ClockDumps.timerEnd("nothing here", pkg, 0L))
    }

    @Test
    fun onlyClockRecordsAreCopiedOut() {
        val dump = """
              Notification List:
                NotificationRecord(0x0001: pkg=com.whatsapp user=UserHandle{0} id=1 tag=null importance=4 key=a)
                  extras={ android.text=secret }
                NotificationRecord(0x0002: pkg=com.google.android.deskclock user=UserHandle{0} id=2 tag=null importance=2 key=b)
                  flags=0x2
                  groupKey=0|com.google.android.deskclock|g:4
                NotificationRecord(0x0003: pkg=com.example.mail user=UserHandle{0} id=3 tag=null importance=3 key=c)
                  extras={ android.text=private }
              Other section:
        """.trimIndent()
        val out = ClockDumps.records(dump)
        assertTrue("flags=0x2" in out)
        assertFalse("secret" in out)
        assertFalse("private" in out)
        val report = ClockDumps.report(listOf("show Clock: timer"), dump)
        assertTrue(report.startsWith("ThemeLab recent decisions:\nshow Clock: timer"))
        assertTrue(ClockDumps.report(emptyList(), "").contains("none posted right now"))
    }
}
